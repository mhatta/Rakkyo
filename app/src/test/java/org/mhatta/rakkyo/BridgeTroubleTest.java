package org.mhatta.rakkyo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.EnumMap;
import java.util.Map;

import org.junit.Test;

import com.subgraph.orchid.BridgeConnectionFailure;

public class BridgeTroubleTest {

    private static Map<BridgeConnectionFailure, Integer> failures(Object... reasonsAndCounts) {
        final Map<BridgeConnectionFailure, Integer> m = new EnumMap<BridgeConnectionFailure, Integer>(BridgeConnectionFailure.class);
        for (int i = 0; i < reasonsAndCounts.length; i += 2) {
            m.put((BridgeConnectionFailure) reasonsAndCounts[i], (Integer) reasonsAndCounts[i + 1]);
        }
        return m;
    }

    @Test
    public void nothingIsSaidAtFirst() {
        final Map<BridgeConnectionFailure, Integer> f = failures(BridgeConnectionFailure.CONNECT, 5);
        assertNull(BridgeTrouble.reason(f, BridgeTrouble.QUIET_MS - 1));
        assertNull(BridgeTrouble.reason(failures(BridgeConnectionFailure.CONNECT, 1), 60000));
        assertNull(BridgeTrouble.reason(failures(), 60000));
        assertNull(BridgeTrouble.reason(null, 60000));
        assertEquals(BridgeConnectionFailure.CONNECT, BridgeTrouble.reason(f, BridgeTrouble.QUIET_MS));
    }

    @Test
    public void theMostCommonReasonIsTold() {
        assertEquals(BridgeConnectionFailure.TRANSPORT, BridgeTrouble.reason(failures(
                BridgeConnectionFailure.TIMEOUT, 1, BridgeConnectionFailure.TRANSPORT, 3), 60000));
        // A tie: the name lookup first, which has a setting to change
        assertEquals(BridgeConnectionFailure.NAME_LOOKUP, BridgeTrouble.reason(failures(
                BridgeConnectionFailure.CONNECT, 2, BridgeConnectionFailure.NAME_LOOKUP, 2), 60000));
    }

    @Test
    public void theAdviceFollowsTheDnsSetting() {
        assertEquals(R.string.bridge_trouble_name_lookup, BridgeTrouble.message(BridgeConnectionFailure.NAME_LOOKUP, false));
        assertEquals(R.string.bridge_trouble_name_lookup_doh, BridgeTrouble.message(BridgeConnectionFailure.NAME_LOOKUP, true));
        assertEquals(R.string.bridge_trouble_link, BridgeTrouble.message(BridgeConnectionFailure.LINK, false));
    }
}
