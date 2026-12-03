package org.mhatta.rakkyo;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LimitsTest {
    private static final long MIB = 1L << 20;

    @Test
    public void aQuarterOfTheHeap() {
        assertEquals(8 * MIB, Limits.maxUnreadBytes(32));
        assertEquals(48 * MIB, Limits.maxUnreadBytes(192));
    }

    @Test
    public void boundedBothWays() {
        assertEquals(64 * MIB, Limits.maxUnreadBytes(512));
        assertEquals(64 * MIB, Limits.maxUnreadBytes(256));
        assertEquals(4 * MIB, Limits.maxUnreadBytes(8));
    }

    @Test
    public void unknownIsOrchidsDefault() {
        assertEquals(com.subgraph.orchid.TorConfig.DEFAULT_MAX_UNREAD_BYTES, Limits.maxUnreadBytes(0));
        assertEquals(Limits.MAX_UNREAD, com.subgraph.orchid.TorConfig.DEFAULT_MAX_UNREAD_BYTES);
    }
}
