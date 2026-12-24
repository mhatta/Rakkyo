package org.mhatta.rakkyo;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

import com.subgraph.orchid.transport.HostResolver;

/**
 * Looks up the name of a WebTunnel server with another resolver, and keeps
 * only the addresses on the internet (audit E2).
 *
 * <p>The check before bridge lines are saved marks a server whose name or
 * literal address is on this device or the local network.  A name can
 * still resolve there: whoever gave the line can point their domain at
 * 192.168.1.1 (DNS rebinding), and a censor's resolver can answer with a
 * local address.  Rakkyo would then send a TLS ClientHello into the local
 * network.  Such answers are dropped here, as Orchid drops internal
 * addresses in answers of exits; a name with nothing else fails as if it
 * did not resolve.  A literal address is passed on as it is: the user saw
 * it marked before saving it, and may run a bridge at home on purpose.
 *
 * <p>Like the resolvers it wraps, it puts no name into exceptions: a
 * bridge's address is meant to stay unpublished.  Pure Java so that it can
 * be tested on the JVM.
 */
final class PublicAddresses implements HostResolver {
    private final HostResolver resolver;

    PublicAddresses(HostResolver resolver) {
        this.resolver = resolver;
    }

    public InetAddress[] resolve(String host) throws IOException {
        final InetAddress[] all = resolver.resolve(host);
        if (isLiteral(host)) {
            return all;
        }
        final List<InetAddress> kept = new ArrayList<InetAddress>();
        for (InetAddress a : all) {
            if (!BridgeLines.isLocalAddress(a)) {
                kept.add(a);
            }
        }
        if (kept.isEmpty()) {
            throw new UnknownHostException("The server's name resolves only to local addresses");
        }
        return kept.toArray(new InetAddress[0]);
    }

    /* An address written out (IPv4, or IPv6 with or without brackets), which no resolver looks up. */
    static boolean isLiteral(String host) {
        String h = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        if (h.endsWith(".")) {
            h = h.substring(0, h.length() - 1);
        }
        return DnsOverHttps.isLiteral(h);
    }
}
