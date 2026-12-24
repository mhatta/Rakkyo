package org.mhatta.rakkyo;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.subgraph.orchid.config.TorConfigBridgeLine;
import com.subgraph.orchid.transport.WebTunnelTransport;
import com.subgraph.orchid.transport.obfs4.Obfs4Transport;

/**
 * Parses the bridge lines the user enters in the settings, as Orchid will
 * read them ({@link TorConfigBridgeLine#parse}), one per line, with or
 * without the word "Bridge":
 *
 * <pre>
 * 192.0.2.1:443 0123456789ABCDEF0123456789ABCDEF01234567
 * [2001:db8::2]:443 0123456789ABCDEF0123456789ABCDEF01234567
 * webtunnel [2001:db8::1]:443 0123456789ABCDEF0123456789ABCDEF01234567 url=https://example.com/path ver=0.0.1
 * obfs4 192.0.2.2:443 0123456789ABCDEF0123456789ABCDEF01234567 cert=... iat-mode=0
 * </pre>
 *
 * Plain bridges (over IPv6 too, since Orchid 3.4.0), WebTunnel bridges
 * and, since Orchid 3.3.0, obfs4 bridges can be used.  Lines of other pluggable transports
 * (snowflake, meek) are recognized, so that the user is told why they
 * cannot be used rather than that the line is malformed; so are WebTunnel
 * and obfs4 lines that Orchid would leave out (an empty url=, as
 * bridges.torproject.org sometimes hands out; a cut-off cert=).  Blank
 * lines and lines starting with '#' are ignored.
 *
 * <p>Pure Java so that it can be tested on the JVM.
 */
final class BridgeLines {
    /** Why a line was refused. */
    enum Problem {
        /** Not a bridge line. */
        MALFORMED,
        /** A pluggable transport other than WebTunnel and obfs4. */
        TRANSPORT,
        /** A WebTunnel line without a usable https url= (or with a malformed addr=, cert= ...). */
        WEBTUNNEL,
        /** An obfs4 line whose cert= or iat-mode= is missing or cannot be read. */
        OBFS4
    }

    static final class Bridge {
        /** The line as Orchid is given it, without "Bridge". */
        final String line;
        /** "webtunnel", "obfs4", or null for a plain bridge. */
        final String transport;
        /** 40 upper-case hex digits, or null. */
        final String fingerprint;
        /**
         * Where the app connects: the bridge's address for a plain or obfs4
         * bridge, the server's name or address for WebTunnel (from addr=,
         * else url=).
         */
        final String host;
        /** The host is on this device or a local network, not on the internet. */
        final boolean local;

        Bridge(String line, String transport, String fingerprint, String host, boolean local) {
            this.line = line;
            this.transport = transport;
            this.fingerprint = fingerprint;
            this.host = host;
            this.local = local;
        }

        boolean isWebTunnel() {
            return WebTunnelTransport.NAME.equals(transport);
        }

        boolean isObfs4() {
            return Obfs4Transport.NAME.equals(transport);
        }

        @Override
        public String toString() {
            return line;
        }
    }

    static final class Result {
        final List<Bridge> bridges;
        /** The first bad line (1-based), or 0 if every line is good. */
        final int badLine;
        final Problem problem;

        Result(List<Bridge> bridges, int badLine, Problem problem) {
            this.bridges = Collections.unmodifiableList(bridges);
            this.badLine = badLine;
            this.problem = problem;
        }

        boolean isValid() {
            return badLine == 0;
        }

        /**
         * How many bridges have no fingerprint: anyone on the path to them
         * can impersonate them.  obfs4 bridges are not counted: their cert=
         * holds the bridge's node ID and public key, and only the bridge can
         * complete the handshake with them (audit E6).
         */
        int withoutFingerprint() {
            int n = 0;
            for (Bridge b : bridges) {
                if (b.fingerprint == null && !b.isObfs4()) {
                    n++;
                }
            }
            return n;
        }

        /**
         * The plain and obfs4 bridges whose address is on this device or the
         * local network (audit E1).  WebTunnel servers are shown on their
         * own ({@link #webTunnelServers()}).
         */
        List<Bridge> localBridges() {
            final List<Bridge> local = new ArrayList<Bridge>();
            for (Bridge b : bridges) {
                if (b.local && !b.isWebTunnel()) {
                    local.add(b);
                }
            }
            return local;
        }

        /** The hosts the WebTunnel bridges connect to, each once, in order. */
        List<Bridge> webTunnelServers() {
            final List<Bridge> servers = new ArrayList<Bridge>();
            final List<String> seen = new ArrayList<String>();
            for (Bridge b : bridges) {
                if (b.isWebTunnel() && !seen.contains(b.host.toLowerCase(Locale.ROOT))) {
                    seen.add(b.host.toLowerCase(Locale.ROOT));
                    servers.add(b);
                }
            }
            return servers;
        }
    }

    private static final String[] OTHER_TRANSPORTS = {
        "obfs2", "obfs3", "scramblesuit", "fte", "meek", "meek_lite", "snowflake", "conjure", "dnstt",
    };
    /* Checks a WebTunnel line's arguments as Orchid will; it keeps no state. */
    private static final WebTunnelTransport WEBTUNNEL = new WebTunnelTransport();
    /* Checks an obfs4 line's cert= and iat-mode= as Orchid will; it keeps no state. */
    private static final Obfs4Transport OBFS4 = new Obfs4Transport();

    private BridgeLines() {
    }

    static Result parse(String text) {
        final List<Bridge> bridges = new ArrayList<Bridge>();
        if (text == null) {
            return new Result(bridges, 0, null);
        }
        final String[] lines = text.split("\r?\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.regionMatches(true, 0, "Bridge ", 0, 7)) {
                line = line.substring(7).trim();
            }
            final String first = line.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
            for (String transport : OTHER_TRANSPORTS) {
                if (first.equals(transport)) {
                    return new Result(bridges, i + 1, Problem.TRANSPORT);
                }
            }
            final boolean webTunnel = first.equals(WebTunnelTransport.NAME);
            final boolean obfs4 = first.equals(Obfs4Transport.NAME);
            if (first.indexOf(':') < 0 && !webTunnel && !obfs4) {
                return new Result(bridges, i + 1, Problem.MALFORMED);
            }
            final TorConfigBridgeLine parsed;
            try {
                parsed = TorConfigBridgeLine.parse(line);
            } catch (IllegalArgumentException e) {
                return new Result(bridges, i + 1, Problem.MALFORMED);
            }
            final String fingerprint = parsed.getFingerprint() == null ? null
                    : parsed.getFingerprint().toString().toUpperCase(Locale.ROOT);
            if (obfs4) {
                try {
                    OBFS4.checkArguments(parsed.getArguments());
                } catch (IllegalArgumentException e) {
                    return new Result(bridges, i + 1, Problem.OBFS4);
                }
                final InetAddress address = parsed.getTransportAddress();
                bridges.add(new Bridge(line, Obfs4Transport.NAME, fingerprint, address.getHostAddress(),
                        isLocalAddress(address)));
                continue;
            }
            if (!webTunnel) {
                // The line's own address: for an IPv6 bridge (Orchid 3.4.0),
                // getAddress() is a made-up IPv4 key.
                final InetAddress address = parsed.getTransportAddress();
                bridges.add(new Bridge(line, null, fingerprint, address.getHostAddress(), isLocalAddress(address)));
                continue;
            }
            final String host;
            try {
                WEBTUNNEL.checkArguments(parsed.getArguments());
                host = webTunnelHost(parsed.getArguments());
            } catch (IllegalArgumentException e) {
                return new Result(bridges, i + 1, Problem.WEBTUNNEL);
            }
            bridges.add(new Bridge(line, WebTunnelTransport.NAME, fingerprint, host, isLocalHost(host)));
        }
        return new Result(bridges, 0, null);
    }

    /**
     * The bridge lines of a scanned QR code.  bridges.torproject.org puts
     * them in its QR codes as a Python list, <code>['line', 'line']</code>;
     * anything else is taken as lines of text.
     */
    static String fromScan(String scanned) {
        if (scanned == null) {
            return "";
        }
        String s = scanned.trim();
        if (s.startsWith("[") && s.endsWith("]") && s.length() >= 2) {
            final String inner = s.substring(1, s.length() - 1).trim();
            if (inner.isEmpty() || inner.startsWith("'") || inner.startsWith("\"")) {
                final StringBuilder sb = new StringBuilder();
                for (String item : inner.split("['\"]\\s*,\\s*['\"]")) {
                    String line = item.trim();
                    if (line.startsWith("'") || line.startsWith("\"")) {
                        line = line.substring(1);
                    }
                    if (line.endsWith("'") || line.endsWith("\"")) {
                        line = line.substring(0, line.length() - 1);
                    }
                    if (!line.trim().isEmpty()) {
                        sb.append(line.trim()).append('\n');
                    }
                }
                s = sb.toString().trim();
            }
        }
        return s.replace("\r\n", "\n").replace('\r', '\n');
    }

    /*
     * Where a WebTunnel line connects, as WebTunnelTransport decides: the
     * host of addr= if there is one, else that of url=.  The arguments
     * have been checked already.
     */
    static String webTunnelHost(Map<String, String> arguments) {
        final String addr = arguments.get("addr");
        if (addr != null && !addr.isEmpty()) {
            return stripBrackets(addr.substring(0, addr.lastIndexOf(':')));
        }
        try {
            return stripBrackets(new URI(arguments.get("url")).getHost());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("malformed url=");
        }
    }

    private static String stripBrackets(String host) {
        return host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
    }

    /*
     * A name or literal address that is not on the internet: this device,
     * the local network, link-local, carrier-grade NAT, or a name that only
     * a local resolver knows.  A bridge line from someone else should not
     * point there (Orchid would open a TLS connection to it).  Names are
     * not looked up.
     *
     * A resolver ignores a final dot ("localhost.", "router.local."), and
     * reads a name of numbers as an address in the forms inet_aton()
     * accepts ("127.1", "2130706433", "0x7f.0.0.1", "0177.0.0.1"): so is
     * the host read here.
     */
    static boolean isLocalHost(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        while (h.endsWith(".")) {
            h = h.substring(0, h.length() - 1);
        }
        if (h.isEmpty() || h.equals("localhost") || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".lan")
                || h.endsWith(".internal") || h.endsWith(".home.arpa") || h.indexOf('.') < 0 && h.indexOf(':') < 0
                        && numericIPv4(h) == null) {
            return true;
        }
        final Inet4Address numeric = numericIPv4(h);
        if (numeric != null) {
            return isLocalAddress(numeric);
        }
        if (!h.matches("[0-9a-f:.]*:[0-9a-f:.]*")) {
            return false;
        }
        try {
            // A literal (IPv4 or IPv6): no lookup is made.
            return isLocalAddress(InetAddress.getByName(h));
        } catch (UnknownHostException e) {
            return false;
        }
    }

    /*
     * A name of 1 to 4 numbers separated by dots, read as inet_aton() does
     * (each number decimal, octal with a leading 0, or hex with 0x; the
     * last fills the remaining bytes), or null if it is not one.
     */
    static Inet4Address numericIPv4(String s) {
        final String[] parts = s.split("\\.", -1);
        if (parts.length > 4) {
            return null;
        }
        final long[] v = new long[parts.length];
        for (int i = 0; i < parts.length; i++) {
            final String p = parts[i];
            try {
                if (p.matches("0[xX][0-9a-fA-F]+")) {
                    v[i] = Long.parseLong(p.substring(2), 16);
                } else if (p.matches("0[0-7]*")) {
                    v[i] = p.length() == 1 ? 0 : Long.parseLong(p.substring(1), 8);
                } else if (p.matches("[1-9][0-9]*")) {
                    v[i] = Long.parseLong(p);
                } else {
                    return null;
                }
            } catch (NumberFormatException e) {
                return null;   // longer than a long: not an address
            }
        }
        long value = 0;
        for (int i = 0; i < v.length - 1; i++) {
            if (v[i] > 0xff) {
                return null;
            }
            value |= v[i] << (8 * (3 - i));
        }
        final long last = v[v.length - 1];
        if (last >= (1L << (8 * (4 - (v.length - 1))))) {
            return null;
        }
        value |= last;
        final byte[] b = { (byte) (value >> 24), (byte) (value >> 16), (byte) (value >> 8), (byte) value };
        try {
            return (Inet4Address) InetAddress.getByAddress(b);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    static boolean isLocalAddress(InetAddress a) {
        if (a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress()) {
            return true;
        }
        final byte[] b = a.getAddress();
        if (a instanceof Inet4Address) {
            // 0.0.0.0/8, 100.64.0.0/10 (carrier-grade NAT), 192.0.0.0/24, 255.255.255.255
            return (b[0] & 0xff) == 0 || ((b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64)
                    || ((b[0] & 0xff) == 192 && b[1] == 0 && b[2] == 0) || (b[0] & b[1] & b[2] & b[3]) == -1;
        }
        // fc00::/7 (unique local)
        return a instanceof Inet6Address && (b[0] & 0xfe) == 0xfc;
    }
}
