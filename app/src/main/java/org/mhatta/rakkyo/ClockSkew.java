package org.mhatta.rakkyo;

/**
 * Whether the device's clock is far enough from the relays' to tell the
 * user (Orchid 3.4.0, TorClient#getClockSkew).  Tor needs the clock right
 * to within about an hour: further out, the consensus looks expired or not
 * yet valid, and obfs4 bridges refuse the handshake.  Pure Java so that it
 * can be tested on the JVM.
 */
final class ClockSkew {
    /** Tor's limit, which Orchid warns at too. */
    static final long LIMIT_SECONDS = 60 * 60;

    private ClockSkew() {
    }

    /**
     * The skew to show, in whole hours: positive if the clock is ahead,
     * negative if it is behind, at least 1 either way; 0 when it is within
     * the limit or not known yet (null).
     */
    static int hours(Long skewSeconds) {
        if (skewSeconds == null || Math.abs(skewSeconds) < LIMIT_SECONDS) {
            return 0;
        }
        final long hours = Math.max(1, Math.round(Math.abs(skewSeconds) / 3600.0));
        final int h = (int) Math.min(Integer.MAX_VALUE, hours);
        return skewSeconds > 0 ? h : -h;
    }
}
