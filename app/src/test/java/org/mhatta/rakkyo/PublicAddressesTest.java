package org.mhatta.rakkyo;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.junit.Test;

import com.subgraph.orchid.transport.HostResolver;

public class PublicAddressesTest {
    private static InetAddress a(String literal) throws UnknownHostException {
        return InetAddress.getByName(literal);   // literals: no lookup
    }

    private static HostResolver answering(final InetAddress... answer) {
        return host -> answer;
    }

    @Test
    public void keepsPublicAddressesInOrder() throws Exception {
        final HostResolver r = new PublicAddresses(answering(a("192.0.2.1"), a("192.168.1.1"), a("2001:db8::1"),
                a("::1"), a("fe80::1"), a("100.64.0.1")));
        assertArrayEquals(new InetAddress[] { a("192.0.2.1"), a("2001:db8::1") }, r.resolve("bridge.example"));
    }

    @Test
    public void onlyLocalAddressesFailAsUnresolved() throws Exception {
        final HostResolver r = new PublicAddresses(answering(a("192.168.1.1"), a("127.0.0.1")));
        try {
            r.resolve("rebinding.example");
            fail();
        } catch (UnknownHostException e) {
            // No name in the message: a bridge's address stays unpublished.
            assertFalse(e.getMessage().contains("rebinding"));
        }
    }

    @Test
    public void literalsArePassedOn() throws Exception {
        final HostResolver r = new PublicAddresses(answering(a("192.168.1.1")));
        assertArrayEquals(new InetAddress[] { a("192.168.1.1") }, r.resolve("192.168.1.1"));
        final HostResolver v6 = new PublicAddresses(answering(a("fd00::1")));
        assertArrayEquals(new InetAddress[] { a("fd00::1") }, v6.resolve("[fd00::1]"));
    }

    @Test
    public void literal() {
        assertTrue(PublicAddresses.isLiteral("192.0.2.1"));
        assertTrue(PublicAddresses.isLiteral("[2001:db8::1]"));
        assertTrue(PublicAddresses.isLiteral("2001:db8::1"));
        assertFalse(PublicAddresses.isLiteral("example.com"));
        assertFalse(PublicAddresses.isLiteral("127.1"));
    }
}
