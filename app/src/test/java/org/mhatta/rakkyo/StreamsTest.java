package org.mhatta.rakkyo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import com.subgraph.orchid.StreamInfo;

public class StreamsTest {

    private static StreamInfo stream(StreamInfo.Kind kind, String host, int port) {
        return new StreamInfo(kind, host, port, 5000, 100, 2000);
    }

    @Test
    public void hostsOnlyWhenAskedFor() {
        final StreamInfo s = stream(StreamInfo.Kind.EXIT, "www.example.com", 443);
        assertNull(Streams.host(s, false));
        assertEquals("www.example.com:443", Streams.host(s, true));
        assertEquals("[2001:db8::1]:443", Streams.host(stream(StreamInfo.Kind.EXIT, "2001:db8::1", 443), true));
        assertEquals("example.org", Streams.host(stream(StreamInfo.Kind.RESOLVE, "example.org", 0), true));
        assertNull(Streams.host(stream(StreamInfo.Kind.ONION_SERVICE, null, 80), true));
    }

    @Test
    public void directoryStreamsAreNotListed() {
        final List<StreamInfo> all = new ArrayList<StreamInfo>(Arrays.asList(
                stream(StreamInfo.Kind.DIRECTORY, null, 0), stream(StreamInfo.Kind.EXIT, "a.example", 443)));
        for (int i = 0; i < 10; i++) {
            all.add(stream(StreamInfo.Kind.EXIT, "b.example", 80));
        }
        final List<StreamInfo> shown = Streams.shown(all);
        assertEquals(Streams.MAX_SHOWN, shown.size());
        assertEquals("a.example", shown.get(0).getHost());
    }
}
