package org.mhatta.rakkyo;

/** Limits that depend on the device.  Pure Java so that it can be tested on the JVM. */
final class Limits {
    private static final long MIB = 1L << 20;
    /** Orchid's default (TorConfig.DEFAULT_MAX_UNREAD_BYTES), the most Rakkyo ever asks for. */
    static final long MAX_UNREAD = 64 * MIB;
    /** Even the smallest heap leaves room for this much. */
    static final long MIN_UNREAD = 4 * MIB;

    private Limits() {
    }

    /**
     * The most data that apps may leave unread in Orchid's streams, for a
     * heap of this many MiB (ActivityManager#getMemoryClass()): a quarter
     * of it, between 4 and 64 MiB.  Orchid's default of 64 MiB is more
     * than the whole heap of the oldest devices (minSdk 24 allows 32 MiB
     * and up, and the app does not ask for largeHeap), so an exit that
     * ignores XOFF could make the app run out of memory before Orchid
     * closes its circuit.  0 (unknown) gives the default.
     */
    static long maxUnreadBytes(int memoryClassMib) {
        if (memoryClassMib <= 0) {
            return MAX_UNREAD;
        }
        return Math.max(MIN_UNREAD, Math.min(MAX_UNREAD, memoryClassMib * MIB / 4));
    }
}
