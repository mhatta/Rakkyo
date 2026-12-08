package org.mhatta.rakkyo;

import java.util.ArrayList;
import java.util.List;

import com.subgraph.orchid.StreamInfo;

/**
 * Which of a circuit's streams the Circuits tab lists, and what it says of
 * each (Orchid 3.2's StreamInfo).  Where a stream goes is the apps'
 * business: by default only its kind, port and age are shown, and the
 * host only while the user has asked for it on the screen.
 */
final class Streams {
    /** Streams listed per circuit at most; the rest are counted in the circuit's detail. */
    static final int MAX_SHOWN = 6;

    private Streams() {
    }

    /** The apps' streams: to exits, to onion services, name lookups; not Orchid's directory requests. */
    static List<StreamInfo> shown(List<StreamInfo> all) {
        final List<StreamInfo> out = new ArrayList<StreamInfo>();
        for (StreamInfo s : all) {
            if (s.getKind() != StreamInfo.Kind.DIRECTORY && out.size() < MAX_SHOWN) {
                out.add(s);
            }
        }
        return out;
    }

    /**
     * The host (with the port, if any) when hosts are to be shown and the
     * stream has one; null otherwise, and the port alone is shown.
     */
    static String host(StreamInfo s, boolean showHosts) {
        if (!showHosts || s.getHost() == null) {
            return null;
        }
        final String h = s.getHost().indexOf(':') >= 0 ? "[" + s.getHost() + "]" : s.getHost();
        return s.getPort() > 0 ? h + ":" + s.getPort() : h;
    }
}
