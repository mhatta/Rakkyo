package org.mhatta.rakkyo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URL;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.subgraph.orchid.transport.HostResolver;

/**
 * Looks up the name of a WebTunnel server with DNS over HTTPS (RFC 8484),
 * for {@link com.subgraph.orchid.transport.WebTunnelTransport}.
 *
 * <p>The system's resolver asks the network's DNS server in the clear,
 * where a censor can most cheaply block the name or answer with a wrong
 * address.  Here the question goes over HTTPS to a public resolver,
 * reached at an IP address that its certificate names, so that no lookup
 * is needed first.  The censor still sees the name in the TLS connection
 * to the WebTunnel server, and the resolver sees the name and the device's
 * address; the choice is the user's (Settings).
 *
 * <p>The connection never goes through a proxy: with the Wi-Fi proxy
 * setting pointed at Rakkyo, it would come back to Rakkyo itself.  The
 * questions are padded (RFC 8467) to 128 bytes, so that their length does
 * not tell the name.  Names do not go into exceptions: a bridge's address
 * is meant to stay unpublished.
 *
 * <p>Pure Java (apart from the platform's HTTPS) so that it can be tested
 * on the JVM.
 */
final class DnsOverHttps implements HostResolver {
    /** The resolvers the user can choose, by the name stored in the settings. */
    enum Provider {
        CLOUDFLARE("https://1.1.1.1/dns-query", "https://1.0.0.1/dns-query"),
        QUAD9("https://9.9.9.9/dns-query", "https://149.112.112.112/dns-query");

        final String[] urls;

        Provider(String... urls) {
            this.urls = urls;
        }

        /** The provider stored under this name, or null (the system's resolver). */
        static Provider of(String name) {
            for (Provider p : values()) {
                if (p.name().equals(name)) {
                    return p;
                }
            }
            return null;
        }
    }

    /** One HTTPS exchange: POST the question, return the answer.  Replaced in tests. */
    interface Exchange {
        byte[] post(String url, byte[] question) throws IOException;
    }

    static final int TYPE_A = 1;
    static final int TYPE_AAAA = 28;
    private static final int TIMEOUT_MS = 10000;
    private static final int MAX_ANSWER = 65535;
    private static final int PADDING_BLOCK = 128;
    private static final String MEDIA_TYPE = "application/dns-message";

    private final String[] urls;
    private final Exchange exchange;

    DnsOverHttps(Provider provider) {
        this(provider.urls, HTTPS);
    }

    DnsOverHttps(String[] urls, Exchange exchange) {
        this.urls = urls.clone();
        this.exchange = exchange;
    }

    /** IPv4 addresses first, then IPv6, as the server gives them. */
    public InetAddress[] resolve(String host) throws IOException {
        final String name = host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
        if (isLiteral(name)) {
            // An address: nothing to look up (getByName does not look up literals).
            return new InetAddress[] { InetAddress.getByName(name) };
        }
        final List<InetAddress> all = new ArrayList<InetAddress>();
        IOException failure = null;
        for (int type : new int[] { TYPE_A, TYPE_AAAA }) {
            try {
                all.addAll(lookup(name, type));
            } catch (UnknownHostException e) {
                throw e;
            } catch (IOException e) {
                failure = e;
            }
        }
        if (all.isEmpty()) {
            throw failure != null ? failure : new UnknownHostException("DNS over HTTPS: no address");
        }
        return all.toArray(new InetAddress[0]);
    }

    private List<InetAddress> lookup(String name, int type) throws IOException {
        final byte[] question = question(name, type);
        IOException failure = null;
        for (String url : urls) {
            try {
                return answers(exchange.post(url, question), type);
            } catch (UnknownHostException e) {
                throw e;
            } catch (IOException e) {
                // The other address of the same resolver
                failure = e;
            }
        }
        throw failure;
    }

    static boolean isLiteral(String name) {
        return name.matches("\\d{1,3}(\\.\\d{1,3}){3}") || (name.indexOf(':') >= 0 && name.matches("[0-9A-Fa-f:.]+"));
    }

    /** A DNS question for the name, recursion desired, ID 0 (RFC 8484 4.1), padded to 128 bytes. */
    static byte[] question(String name, int type) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        // ID 0, RD, one question, one additional record (OPT)
        out.write(new byte[] { 0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 0, 1 });
        final String ascii;
        try {
            ascii = java.net.IDN.toASCII(name).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            throw new UnknownHostException("DNS over HTTPS: bad name");
        }
        if (ascii.isEmpty() || ascii.length() > 253) {
            throw new UnknownHostException("DNS over HTTPS: bad name");
        }
        for (String label : ascii.split("\\.", -1)) {
            if (label.isEmpty() || label.length() > 63) {
                throw new UnknownHostException("DNS over HTTPS: bad name");
            }
            out.write(label.length());
            out.write(label.getBytes("US-ASCII"));
        }
        out.write(0);
        out.write(new byte[] { 0, (byte) type, 0, 1 });
        // OPT: root name, type 41, UDP size 4096, no extended flags, then the padding option (12)
        final int head = out.size() + 11 + 4;
        final int pad = (PADDING_BLOCK - head % PADDING_BLOCK) % PADDING_BLOCK;
        out.write(new byte[] { 0, 0, 41, 0x10, 0, 0, 0, 0, 0 });
        out.write((4 + pad) >> 8);
        out.write(4 + pad);
        out.write(new byte[] { 0, 12, (byte) (pad >> 8), (byte) pad });
        out.write(new byte[pad]);
        return out.toByteArray();
    }

    /**
     * The addresses of this type in the answer section.  The answer must be
     * a response to a query with ID 0; NXDOMAIN is an UnknownHostException,
     * any other error an IOException.  A CNAME chain is followed as the
     * server gives it, in the same answer.
     */
    static List<InetAddress> answers(byte[] m, int type) throws IOException {
        if (m.length < 12 || u16(m, 0) != 0 || (m[2] & 0x80) == 0) {
            throw new IOException("DNS over HTTPS: not an answer");
        }
        final int rcode = m[3] & 0x0f;
        if (rcode == 3) {
            throw new UnknownHostException("DNS over HTTPS: no such name");
        }
        if (rcode != 0) {
            throw new IOException("DNS over HTTPS: error " + rcode);
        }
        final int questions = u16(m, 4);
        final int answers = u16(m, 6);
        int p = 12;
        for (int i = 0; i < questions; i++) {
            p = skipName(m, p) + 4;
        }
        final List<InetAddress> result = new ArrayList<InetAddress>();
        for (int i = 0; i < answers; i++) {
            p = skipName(m, p);
            need(m, p, 10);
            final int rrType = u16(m, p);
            final int rrClass = u16(m, p + 2);
            final int length = u16(m, p + 8);
            p += 10;
            need(m, p, length);
            final int size = type == TYPE_A ? 4 : 16;
            if (rrType == type && rrClass == 1 && length == size) {
                final byte[] address = new byte[size];
                System.arraycopy(m, p, address, 0, size);
                result.add(InetAddress.getByAddress(address));
            }
            p += length;
        }
        return result;
    }

    private static int skipName(byte[] m, int p) throws IOException {
        for (int labels = 0; labels < 128; labels++) {
            need(m, p, 1);
            final int len = m[p] & 0xff;
            if (len == 0) {
                return p + 1;
            }
            if ((len & 0xc0) == 0xc0) {
                need(m, p, 2);
                return p + 2;
            }
            if ((len & 0xc0) != 0) {
                throw new IOException("DNS over HTTPS: malformed answer");
            }
            p += 1 + len;
        }
        throw new IOException("DNS over HTTPS: malformed answer");
    }

    private static void need(byte[] m, int p, int n) throws IOException {
        if (p < 0 || n < 0 || p + n > m.length) {
            throw new IOException("DNS over HTTPS: truncated answer");
        }
    }

    private static int u16(byte[] m, int p) {
        return ((m[p] & 0xff) << 8) | (m[p + 1] & 0xff);
    }

    /* HTTPS straight to the resolver, never through a proxy; no cache, no redirect, no cookie. */
    static final Exchange HTTPS = new Exchange() {
        public byte[] post(String url, byte[] question) throws IOException {
            final HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(Proxy.NO_PROXY);
            try {
                c.setConnectTimeout(TIMEOUT_MS);
                c.setReadTimeout(TIMEOUT_MS);
                c.setUseCaches(false);
                c.setInstanceFollowRedirects(false);
                c.setDoOutput(true);
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", MEDIA_TYPE);
                c.setRequestProperty("Accept", MEDIA_TYPE);
                c.setFixedLengthStreamingMode(question.length);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(question);
                }
                if (c.getResponseCode() != 200) {
                    throw new IOException("DNS over HTTPS: HTTP " + c.getResponseCode());
                }
                final String type = c.getContentType();
                if (type == null || !type.toLowerCase(Locale.ROOT).startsWith(MEDIA_TYPE)) {
                    throw new IOException("DNS over HTTPS: not a DNS message");
                }
                try (InputStream in = c.getInputStream()) {
                    return readAtMost(in, MAX_ANSWER);
                }
            } finally {
                c.disconnect();
            }
        }
    };

    static byte[] readAtMost(InputStream in, int max) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > max) {
                throw new IOException("DNS over HTTPS: answer too long");
            }
        }
        return out.toByteArray();
    }
}
