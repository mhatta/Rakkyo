package org.mhatta.rakkyo;

import java.io.IOException;
import java.util.Random;

import org.junit.Test;

/**
 * Input from outside, damaged at random: bridge lines (pasted or from a QR
 * code) and answers of DNS over HTTPS.  Nothing but the documented result
 * or exception may come out.  The seeds are fixed, so that a failure can be
 * repeated.
 */
public class RandomInputTest {
    private static final int ROUNDS = 20000;

    private static final String[] LINES = {
        "192.0.2.1:443 0123456789ABCDEF0123456789ABCDEF01234567",
        "[2001:db8::1]:443 0123456789ABCDEF0123456789ABCDEF01234567",
        "webtunnel [2001:db8::1]:443 0123456789ABCDEF0123456789ABCDEF01234567 url=https://example.com/a?b=c#d ver=0.0.1",
        "obfs4 192.0.2.1:443 0123456789ABCDEF0123456789ABCDEF01234567 cert="
                + "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA iat-mode=0",
        "['Bridge 192.0.2.1:443', \"192.0.2.2:80\"]",
    };
    private static final String CHARS = " \t\n\r:[]'\",=/%#?@.-_0aF:9xX\u0000\u00e9\u3042\uD83D\uDE00\uD800";

    @Test
    public void bridgeLines() {
        final Random random = new Random(170);
        for (int i = 0; i < ROUNDS; i++) {
            final StringBuilder sb = new StringBuilder(LINES[random.nextInt(LINES.length)]);
            for (int n = random.nextInt(6); n >= 0 && sb.length() > 0; n--) {
                final int at = random.nextInt(sb.length());
                final char c = CHARS.charAt(random.nextInt(CHARS.length()));
                switch (random.nextInt(4)) {
                case 0: sb.setCharAt(at, c); break;
                case 1: sb.insert(at, c); break;
                case 2: sb.deleteCharAt(at); break;
                default: sb.setLength(at); break;
                }
            }
            final String text = sb.toString();
            try {
                BridgeLines.parse(BridgeLines.fromScan(text)).isValid();
            } catch (RuntimeException e) {
                throw new AssertionError("Round " + i + ": " + text, e);
            }
        }
    }

    @Test
    public void dnsAnswers() throws Exception {
        // example.com A 192.0.2.1, with a compressed name
        final byte[] good = { 0, 0, (byte) 0x81, (byte) 0x80, 0, 1, 0, 1, 0, 0, 0, 0,
            7, 'e', 'x', 'a', 'm', 'p', 'l', 'e', 3, 'c', 'o', 'm', 0, 0, 1, 0, 1,
            (byte) 0xc0, 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, (byte) 192, 0, 2, 1 };
        org.junit.Assert.assertEquals(1, DnsOverHttps.answers(good, 1).size());
        final Random random = new Random(171);
        for (int i = 0; i < ROUNDS; i++) {
            final byte[] m = java.util.Arrays.copyOf(good, random.nextInt(4) == 0 ? random.nextInt(good.length + 1) : good.length);
            for (int n = random.nextInt(5); n > 0 && m.length > 0; n--) {
                m[random.nextInt(m.length)] = (byte) random.nextInt(256);
            }
            try {
                DnsOverHttps.answers(m, random.nextBoolean() ? 1 : 28);
            } catch (IOException e) {
                // what it says for an answer it cannot use
            } catch (RuntimeException e) {
                throw new AssertionError("Round " + i + ": " + java.util.Arrays.toString(m), e);
            }
        }
    }
}
