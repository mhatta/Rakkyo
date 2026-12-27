package org.mhatta.rakkyo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BridgeLinesTest {
    @Test
    public void plainBridges() {
        final BridgeLines.Result r = BridgeLines.parse(
                "# comment\n\n192.0.2.1:443 0123456789abcdef0123456789ABCDEF01234567\r\nBridge 198.51.100.7:9001\n");
        assertTrue(r.isValid());
        assertEquals(2, r.bridges.size());
        assertEquals("192.0.2.1", r.bridges.get(0).host);
        assertEquals("198.51.100.7:9001", r.bridges.get(1).line);
        assertFalse(r.bridges.get(0).isWebTunnel());
        assertEquals("0123456789ABCDEF0123456789ABCDEF01234567", r.bridges.get(0).fingerprint);
        assertNull(r.bridges.get(1).fingerprint);
    }

    @Test
    public void spacedFingerprint() {
        final BridgeLines.Result r = BridgeLines.parse("192.0.2.1:443 0123 4567 89AB CDEF 0123 4567 89AB CDEF 0123 4567");
        assertTrue(r.isValid());
        assertEquals("0123456789ABCDEF0123456789ABCDEF01234567", r.bridges.get(0).fingerprint);
    }

    @Test
    public void transportsAreNamed() {
        final BridgeLines.Result r = BridgeLines.parse("192.0.2.1:443\nsnowflake 192.0.2.2:80 ABCD url=https://x");
        assertEquals(2, r.badLine);
        assertEquals(BridgeLines.Problem.TRANSPORT, r.problem);
        assertEquals(BridgeLines.Problem.TRANSPORT, BridgeLines.parse("Bridge obfs3 192.0.2.3:80").problem);
        assertEquals(BridgeLines.Problem.TRANSPORT, BridgeLines.parse("meek_lite 192.0.2.3:80 url=https://x").problem);
    }

    private static final String FP = "0123456789ABCDEF0123456789ABCDEF01234567";
    /* 52 bytes (node ID and public key) in base64 without "==", as BridgeDB gives them */
    private static final String CERT = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8gISIjJCUmJygpKissLS4vMDEyMw";

    @Test
    public void obfs4() {
        final BridgeLines.Result r = BridgeLines.parse(
                "obfs4 192.0.2.5:443 " + FP + " cert=" + CERT + " iat-mode=0\n"
                + "Bridge obfs4 198.51.100.8:9001 cert=" + CERT + " iat-mode=2\n"
                + "obfs4 [2001:db8::5]:443 " + FP + " cert=" + CERT + " iat-mode=1");
        assertTrue(r.isValid());
        assertEquals(3, r.bridges.size());
        final BridgeLines.Bridge b = r.bridges.get(0);
        assertTrue(b.isObfs4());
        assertFalse(b.isWebTunnel());
        assertEquals("obfs4 192.0.2.5:443 " + FP + " cert=" + CERT + " iat-mode=0", b.line);
        assertEquals("192.0.2.5", b.host);
        assertEquals(FP, b.fingerprint);
        assertFalse(b.local);
        assertNull(r.bridges.get(1).fingerprint);
        // Its cert= authenticates it: not counted as impersonable (audit E6).
        assertEquals(0, r.withoutFingerprint());
        assertTrue(r.bridges.get(2).isObfs4());
        // obfs4 bridges are not WebTunnel servers: no name is looked up for them.
        assertTrue(r.webTunnelServers().isEmpty());
    }

    @Test
    public void localPlainAndObfs4Bridges() {
        // Audit E1: the confirmation screen lists these, not only WebTunnel servers.
        final BridgeLines.Result r = BridgeLines.parse(
                "obfs4 192.168.1.1:443 " + FP + " cert=" + CERT + " iat-mode=0\n"
                + "127.0.0.1:443 " + FP + "\n"
                + "192.0.2.1:443 " + FP + "\n"
                + "obfs4 198.51.100.8:9001 " + FP + " cert=" + CERT + " iat-mode=0\n"
                + "webtunnel [2001:db8::1]:443 " + FP + " url=https://localhost/x");
        assertTrue(r.isValid());
        assertEquals(2, r.localBridges().size());
        assertEquals("192.168.1.1", r.localBridges().get(0).host);
        assertEquals("127.0.0.1", r.localBridges().get(1).host);
        // The local WebTunnel server is shown among the servers instead.
        assertEquals(1, r.webTunnelServers().size());
        assertTrue(r.webTunnelServers().get(0).local);
    }

    @Test
    public void plainWithoutFingerprintIsCounted() {
        assertEquals(1, BridgeLines.parse("192.0.2.1:443").withoutFingerprint());
    }

    @Test
    public void obfs4LinesOrchidWouldLeaveOut() {
        final String start = "obfs4 192.0.2.5:443 " + FP;
        assertEquals(BridgeLines.Problem.OBFS4, BridgeLines.parse(start + " iat-mode=0").problem);
        assertEquals(BridgeLines.Problem.OBFS4, BridgeLines.parse(start + " cert=" + CERT).problem);
        // Cut short when copied.
        assertEquals(BridgeLines.Problem.OBFS4,
                BridgeLines.parse(start + " cert=" + CERT.substring(0, 40) + " iat-mode=0").problem);
        assertEquals(BridgeLines.Problem.OBFS4, BridgeLines.parse(start + " cert=" + CERT + " iat-mode=3").problem);
        final BridgeLines.Result second = BridgeLines.parse("192.0.2.1:443\n" + start + " cert=x iat-mode=0");
        assertEquals(2, second.badLine);
        assertEquals(1, second.bridges.size());
    }

    @Test
    public void obfs4OnTheLocalNetwork() {
        final BridgeLines.Result r = BridgeLines.parse("obfs4 192.168.1.10:443 cert=" + CERT + " iat-mode=0");
        assertTrue(r.isValid());
        assertTrue(r.bridges.get(0).local);
    }

    @Test
    public void webTunnel() {
        final BridgeLines.Result r = BridgeLines.parse(
                "Bridge webtunnel [2001:db8::1]:443 " + FP + " url=https://Example.com/secret/path ver=0.0.1\n"
                + "webtunnel 192.0.2.4:443 " + FP + " url=https://cdn.example.net/p addr=203.0.113.9:8443\n"
                + "webtunnel [2001:db8::2]:443 url=https://example.com/other");
        assertTrue(r.isValid());
        assertEquals(3, r.bridges.size());
        final BridgeLines.Bridge b = r.bridges.get(0);
        assertTrue(b.isWebTunnel());
        assertEquals("webtunnel [2001:db8::1]:443 " + FP + " url=https://Example.com/secret/path ver=0.0.1", b.line);
        assertEquals("Example.com", b.host);
        assertEquals(FP, b.fingerprint);
        assertFalse(b.local);
        assertEquals("203.0.113.9", r.bridges.get(1).host);
        assertNull(r.bridges.get(2).fingerprint);
        assertEquals(1, r.withoutFingerprint());
        // Each server once, whatever the case of its name.
        assertEquals(2, r.webTunnelServers().size());
    }

    @Test
    public void unusableWebTunnelLines() {
        // An empty url=, as bridges.torproject.org sometimes hands out
        assertEquals(BridgeLines.Problem.WEBTUNNEL, BridgeLines.parse("webtunnel [2001:db8::1]:443 " + FP + " url= ver=0.0.1").problem);
        assertEquals(BridgeLines.Problem.WEBTUNNEL, BridgeLines.parse("webtunnel [2001:db8::1]:443 " + FP + " ver=0.0.1").problem);
        // The path would be sent in the clear
        assertEquals(BridgeLines.Problem.WEBTUNNEL, BridgeLines.parse("webtunnel 192.0.2.1:443 url=http://example.com/p").problem);
        assertEquals(BridgeLines.Problem.WEBTUNNEL, BridgeLines.parse("webtunnel 192.0.2.1:443 url=https://example.com/p addr=x").problem);
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("webtunnel 192.0.2.1:443 ABCD url=https://example.com/p").problem);
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("webtunnel").problem);
    }

    @Test
    public void localHosts() {
        assertTrue(BridgeLines.parse("webtunnel 192.0.2.1:443 url=https://example.com/p addr=192.168.1.1:80").bridges.get(0).local);
        assertTrue(BridgeLines.parse("webtunnel 192.0.2.1:443 url=https://[::1]/p").bridges.get(0).local);
        assertTrue(BridgeLines.parse("webtunnel 192.0.2.1:443 url=https://router.local/p").bridges.get(0).local);
        assertTrue(BridgeLines.parse("webtunnel 192.0.2.1:443 url=https://intranet/p").bridges.get(0).local);
        assertTrue(BridgeLines.parse("10.0.0.1:443").bridges.get(0).local);
        assertTrue(BridgeLines.isLocalHost("100.64.1.1"));
        assertTrue(BridgeLines.isLocalHost("fd00::1"));
        assertTrue(BridgeLines.isLocalHost("127.0.0.1"));
        // An IPv4 address in an IPv6 one, and 240.0.0.0/4 (audit G3)
        assertTrue(BridgeLines.isLocalHost("::127.0.0.1"));
        assertTrue(BridgeLines.isLocalHost("::192.168.1.1"));
        assertTrue(BridgeLines.isLocalHost("::ffff:192.168.1.1"));
        assertTrue(BridgeLines.isLocalHost("240.0.0.1"));
        assertTrue(BridgeLines.isLocalHost("192.0.0.8"));
        assertFalse(BridgeLines.isLocalHost("::192.0.2.1"));
        assertFalse(BridgeLines.isLocalHost("192.0.2.1"));
        assertFalse(BridgeLines.isLocalHost("2001:db8::1"));
        assertFalse(BridgeLines.isLocalHost("example.com"));
        // Not looked up: a name of digits is a name
        assertFalse(BridgeLines.isLocalHost("10.0.0.1.example.com"));
    }

    @Test
    public void localHostsAsAResolverReadsThem() {
        // A final dot, which resolvers ignore
        assertTrue(BridgeLines.isLocalHost("localhost."));
        assertTrue(BridgeLines.isLocalHost("router.local."));
        assertTrue(BridgeLines.isLocalHost("127.0.0.1."));
        assertTrue(BridgeLines.isLocalHost("."));
        // Numbers that inet_aton() reads as addresses
        assertTrue(BridgeLines.isLocalHost("127.1"));
        assertTrue(BridgeLines.isLocalHost("2130706433"));
        assertTrue(BridgeLines.isLocalHost("0x7f.0.0.1"));
        assertTrue(BridgeLines.isLocalHost("0177.0.0.1"));
        assertTrue(BridgeLines.isLocalHost("10.1"));
        assertTrue(BridgeLines.isLocalHost("192.168.257"));
        assertTrue(BridgeLines.isLocalHost("0"));
        // A line with such a host is refused (by Orchid's check) or marked local
        for (String host : new String[] { "127.1", "localhost.", "router.local.", "2130706433" }) {
            final BridgeLines.Result r = BridgeLines.parse("webtunnel 192.0.2.1:443 url=https://" + host + "/p");
            assertTrue(host, r.problem != null || r.bridges.get(0).local);
            final BridgeLines.Result viaAddr = BridgeLines.parse(
                    "webtunnel 192.0.2.1:443 url=https://example.com/p addr=" + host + ":443");
            assertTrue(host, viaAddr.problem != null || viaAddr.bridges.get(0).local);
        }
        // Public, in any form
        assertFalse(BridgeLines.isLocalHost("3232235777.example.com"));
        assertFalse(BridgeLines.isLocalHost("0xc0.0.2.1"));          // 192.0.2.1
        assertFalse(BridgeLines.isLocalHost("example.com."));
        // Out of range: not an address, and a single label stays local
        assertTrue(BridgeLines.isLocalHost("4294967296"));
        assertEquals("192.168.1.1", BridgeLines.numericIPv4("3232235777").getHostAddress());
        assertEquals("1.2.0.3", BridgeLines.numericIPv4("1.2.3").getHostAddress());
        assertEquals(null, BridgeLines.numericIPv4("1.2.3.256"));
        assertEquals(null, BridgeLines.numericIPv4("08.0.0.1"));
        assertEquals(null, BridgeLines.numericIPv4("1..2"));
    }

    @Test
    public void unknownWordsAreMalformed() {
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("hello 192.0.2.1:443").problem);
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("192.0.2.1:443 url=https://x").problem);
    }

    @Test
    public void plainIPv6() {
        // Orchid 3.4.0 reaches a plain bridge over IPv6: the line's own address is shown, not Orchid's IPv4 key.
        final BridgeLines.Result r = BridgeLines.parse("[2001:db8::1]:443 " + FP);
        assertTrue(r.isValid());
        assertEquals(1, r.bridges.size());
        assertNull(r.bridges.get(0).transport);
        assertEquals("2001:db8:0:0:0:0:0:1", r.bridges.get(0).host);
        assertFalse(r.bridges.get(0).local);
        assertTrue(BridgeLines.parse("[::1]:443 " + FP).bridges.get(0).local);
        assertTrue(BridgeLines.parse("[fd00::1]:443 " + FP).bridges.get(0).local);
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("[2001:db8::1]").problem);
    }

    @Test
    public void plainIPv4HostIsTheAddress() {
        assertEquals("192.0.2.1", BridgeLines.parse("192.0.2.1:443 " + FP).bridges.get(0).host);
    }

    @Test
    public void malformed() {
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("256.0.0.1:443").problem);
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("192.0.2.1:0").problem);
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("192.0.2.1:65536").problem);
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("192.0.2.1").problem);
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("192.0.2.1:443 ABCD").problem);
        assertEquals(BridgeLines.Problem.MALFORMED, BridgeLines.parse("example.org:443").problem);
    }

    @Test
    public void scannedFromBridgeDb() {
        final String a = "webtunnel [2001:db8::1]:443 " + FP + " url=https://example.com/a ver=0.0.1";
        final String b = "192.0.2.1:443 " + FP;
        assertEquals(a + "\n" + b, BridgeLines.fromScan("['" + a + "', '" + b + "']"));
        assertEquals(a, BridgeLines.fromScan("[\"" + a + "\"]\n"));
        assertEquals(a + "\n" + b, BridgeLines.fromScan(a + "\r\n" + b));
        assertEquals("", BridgeLines.fromScan("[]"));
        assertEquals("", BridgeLines.fromScan(null));
        assertTrue(BridgeLines.parse(BridgeLines.fromScan("['" + a + "', '" + b + "']")).isValid());
    }

    @Test
    public void empty() {
        assertTrue(BridgeLines.parse(null).isValid());
        assertTrue(BridgeLines.parse("").bridges.isEmpty());
    }
}
