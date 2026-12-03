package org.mhatta.rakkyo;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class DnsOverHttpsTest {
    private static final String NAME = "bridge.example.com";

    /* An answer to the question: a CNAME to cdn.example.net (by pointer), then the records given. */
    private static byte[] answer(byte[] question, int rcode, int type, byte[]... addresses) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        // The question section ends 4 bytes after the name's terminating 0
        int end = 12;
        while (question[end] != 0) {
            end += 1 + question[end];
        }
        end += 5;
        out.write(new byte[] { 0, 0, (byte) 0x81, (byte) (0x80 | rcode), 0, 1, 0, (byte) (1 + addresses.length), 0, 0, 0, 0 });
        out.write(question, 12, end - 12);
        // CNAME: name by pointer to offset 12
        out.write(new byte[] { (byte) 0xc0, 12, 0, 5, 0, 1, 0, 0, 0, 60, 0, 17 });
        final int cnameAt = out.size();
        out.write(new byte[] { 3, 'c', 'd', 'n', 7, 'e', 'x', 'a', 'm', 'p', 'l', 'e', 3, 'n', 'e', 't', 0 });
        for (byte[] a : addresses) {
            out.write(new byte[] { (byte) 0xc0, (byte) cnameAt, 0, (byte) type, 0, 1, 0, 0, 0, 60, 0, (byte) a.length });
            out.write(a);
        }
        return out.toByteArray();
    }

    private static final class Fake implements DnsOverHttps.Exchange {
        final List<String> asked = new ArrayList<String>();
        IOException failFirst;
        int rcode;

        public byte[] post(String url, byte[] question) throws IOException {
            asked.add(url);
            if (failFirst != null && asked.size() == 1) {
                throw failFirst;
            }
            final int type = question[question.length - 1 - lastOptLength(question) - 11 - 2];
            if (type == DnsOverHttps.TYPE_A) {
                return answer(question, rcode, type, new byte[] { (byte) 192, 0, 2, 10 }, new byte[] { (byte) 192, 0, 2, 11 });
            }
            final byte[] v6 = new byte[16];
            v6[0] = 0x20;
            v6[1] = 0x01;
            v6[2] = 0x0d;
            v6[3] = (byte) 0xb8;
            v6[15] = 1;
            return answer(question, rcode, type, v6);
        }

        /* The OPT record's data length: the last record of the question */
        private static int lastOptLength(byte[] q) {
            int end = 12;
            while (q[end] != 0) {
                end += 1 + q[end];
            }
            final int optStart = end + 5;
            return ((q[optStart + 9] & 0xff) << 8) | (q[optStart + 10] & 0xff);
        }
    }

    @Test
    public void questionIsPaddedAndHasIdZero() throws IOException {
        for (String name : new String[] { "a.example", NAME, "a-much-longer-name-for-the-bridge.cdn.example.org" }) {
            final byte[] q = DnsOverHttps.question(name, DnsOverHttps.TYPE_AAAA);
            assertEquals(0, q.length % 128);
            assertEquals(0, q[0]);
            assertEquals(0, q[1]);
            assertEquals(1, q[2]);
            assertEquals(1, q[5]);
            assertEquals(1, q[11]);
        }
        try {
            DnsOverHttps.question("a..b", DnsOverHttps.TYPE_A);
            fail();
        } catch (UnknownHostException e) {
            assertFalse(e.getMessage().contains("a..b"));
        }
    }

    @Test
    public void resolvesThroughACname() throws IOException {
        final Fake fake = new Fake();
        final InetAddress[] a = new DnsOverHttps(new String[] { "https://192.0.2.53/dns-query" }, fake).resolve(NAME);
        assertEquals(3, a.length);
        assertArrayEquals(new byte[] { (byte) 192, 0, 2, 10 }, a[0].getAddress());
        assertArrayEquals(new byte[] { (byte) 192, 0, 2, 11 }, a[1].getAddress());
        assertEquals(InetAddress.getByName("2001:db8::1"), a[2]);
        assertEquals(2, fake.asked.size());
    }

    @Test
    public void triesTheResolversOtherAddress() throws IOException {
        final Fake fake = new Fake();
        fake.failFirst = new IOException("connection refused");
        final InetAddress[] a = new DnsOverHttps(new String[] { "https://one/", "https://two/" }, fake).resolve(NAME);
        assertEquals(3, a.length);
        assertEquals("https://two/", fake.asked.get(1));
    }

    @Test
    public void noSuchName() throws IOException {
        final Fake fake = new Fake();
        fake.rcode = 3;
        try {
            new DnsOverHttps(new String[] { "https://one/" }, fake).resolve(NAME);
            fail();
        } catch (UnknownHostException e) {
            assertFalse(e.getMessage().contains("example"));
        }
        fake.rcode = 2;
        try {
            new DnsOverHttps(new String[] { "https://one/" }, fake).resolve(NAME);
            fail();
        } catch (UnknownHostException e) {
            fail();
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("error 2"));
        }
    }

    @Test
    public void literalsAreNotLookedUp() throws IOException {
        final Fake fake = new Fake();
        final DnsOverHttps doh = new DnsOverHttps(new String[] { "https://one/" }, fake);
        assertEquals(InetAddress.getByName("203.0.113.5"), doh.resolve("203.0.113.5")[0]);
        assertEquals(InetAddress.getByName("2001:db8::5"), doh.resolve("2001:db8::5")[0]);
        assertTrue(fake.asked.isEmpty());
    }

    @Test
    public void malformedAnswers() throws IOException {
        final byte[] q = DnsOverHttps.question(NAME, DnsOverHttps.TYPE_A);
        final byte[] good = answer(q, 0, DnsOverHttps.TYPE_A, new byte[] { 1, 2, 3, 4 });
        assertEquals(1, DnsOverHttps.answers(good, DnsOverHttps.TYPE_A).size());
        for (int cut = 0; cut < good.length; cut++) {
            final byte[] shorter = java.util.Arrays.copyOf(good, cut);
            try {
                DnsOverHttps.answers(shorter, DnsOverHttps.TYPE_A);
                // Cut after a complete record: fewer answers, never a wrong one
                assertTrue(cut >= 12);
            } catch (IOException e) {
                // expected
            }
        }
        final byte[] query = good.clone();
        query[2] = 0;
        try {
            DnsOverHttps.answers(query, DnsOverHttps.TYPE_A);
            fail();
        } catch (IOException e) {
            // not a response
        }
        final byte[] otherId = good.clone();
        otherId[1] = 7;
        try {
            DnsOverHttps.answers(otherId, DnsOverHttps.TYPE_A);
            fail();
        } catch (IOException e) {
            // not ours
        }
        // An AAAA record is not taken for an A question
        assertTrue(DnsOverHttps.answers(answer(q, 0, DnsOverHttps.TYPE_AAAA, new byte[16]), DnsOverHttps.TYPE_A).isEmpty());
    }

    @Test
    public void readAtMost() throws IOException {
        assertEquals(3, DnsOverHttps.readAtMost(new java.io.ByteArrayInputStream(new byte[3]), 3).length);
        try {
            DnsOverHttps.readAtMost(new java.io.ByteArrayInputStream(new byte[5000]), 4096);
            fail();
        } catch (IOException e) {
            // too long
        }
    }

    @Test
    public void providers() {
        assertEquals(DnsOverHttps.Provider.QUAD9, DnsOverHttps.Provider.of("QUAD9"));
        assertEquals(null, DnsOverHttps.Provider.of("SYSTEM"));
        assertEquals(null, DnsOverHttps.Provider.of(null));
        for (DnsOverHttps.Provider p : DnsOverHttps.Provider.values()) {
            for (String url : p.urls) {
                // Reached by address: no lookup before the lookup
                assertTrue(url, url.matches("https://\\d+\\.\\d+\\.\\d+\\.\\d+/dns-query"));
            }
        }
    }
}
