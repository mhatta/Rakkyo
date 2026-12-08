package org.mhatta.rakkyo;

import java.util.Map;

import com.subgraph.orchid.BridgeConnectionFailure;

/**
 * Why connecting through bridges does not get on, from Orchid's count of
 * failed connections by reason (TorClient#getBridgeConnectionFailures(),
 * which names no bridge or address): what Home tells the user while it
 * connects.  Nothing is said at first, since a bridge or two failing is
 * normal; only when connecting has gone on a while and failed more than
 * once.
 */
final class BridgeTrouble {
    /** Connecting this long before anything is said. */
    static final long QUIET_MS = 20 * 1000;
    /** Failures before anything is said. */
    static final int MIN_FAILURES = 2;

    /*
     * When two reasons are as common, the one whose advice helps more
     * comes first: the name lookup has a setting to change; a timeout or
     * a refused connection mean other bridges.
     */
    private static final BridgeConnectionFailure[] ORDER = {
        BridgeConnectionFailure.NAME_LOOKUP, BridgeConnectionFailure.TIMEOUT, BridgeConnectionFailure.CONNECT,
        BridgeConnectionFailure.TRANSPORT, BridgeConnectionFailure.LINK,
    };

    private BridgeTrouble() {
    }

    /**
     * The reason to tell the user about, or null for none (yet).
     *
     * @param connectingMs how long the client has been connecting
     */
    static BridgeConnectionFailure reason(Map<BridgeConnectionFailure, Integer> failures, long connectingMs) {
        if (failures == null || connectingMs < QUIET_MS) {
            return null;
        }
        int total = 0;
        BridgeConnectionFailure most = null;
        int mostCount = 0;
        for (BridgeConnectionFailure f : ORDER) {
            final Integer n = failures.get(f);
            if (n == null) {
                continue;
            }
            total += n;
            if (n > mostCount) {
                most = f;
                mostCount = n;
            }
        }
        return total >= MIN_FAILURES ? most : null;
    }

    /** The advice for a reason, as a string resource. */
    static int message(BridgeConnectionFailure reason, boolean dnsOverHttps) {
        switch (reason) {
        case NAME_LOOKUP:
            return dnsOverHttps ? R.string.bridge_trouble_name_lookup_doh : R.string.bridge_trouble_name_lookup;
        case TIMEOUT:
            return R.string.bridge_trouble_timeout;
        case CONNECT:
            return R.string.bridge_trouble_connect;
        case TRANSPORT:
            return R.string.bridge_trouble_transport;
        default:
            return R.string.bridge_trouble_link;
        }
    }
}
