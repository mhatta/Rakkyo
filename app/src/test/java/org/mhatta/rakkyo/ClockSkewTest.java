package org.mhatta.rakkyo;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ClockSkewTest {
    @Test
    public void withinTheLimitOrUnknown() {
        assertEquals(0, ClockSkew.hours(null));
        assertEquals(0, ClockSkew.hours(0L));
        assertEquals(0, ClockSkew.hours(3599L));
        assertEquals(0, ClockSkew.hours(-3599L));
    }

    @Test
    public void hoursAheadAndBehind() {
        assertEquals(1, ClockSkew.hours(3600L));
        assertEquals(-1, ClockSkew.hours(-3600L));
        assertEquals(2, ClockSkew.hours(2 * 3600L + 1799));
        assertEquals(3, ClockSkew.hours(2 * 3600L + 1800));
        assertEquals(-24, ClockSkew.hours(-86400L));
        assertEquals(Integer.MAX_VALUE, ClockSkew.hours(Long.MAX_VALUE));
    }
}
