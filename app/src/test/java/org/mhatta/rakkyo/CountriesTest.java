package org.mhatta.rakkyo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.junit.Test;

public class CountriesTest {
    @Test
    public void parseNormalizes() {
        assertEquals(Arrays.asList("de", "nl"), Countries.parse(" NL,de,,nl, x ,deu,1a"));
        assertEquals(Collections.emptyList(), Countries.parse(null));
        assertEquals(Collections.emptyList(), Countries.parse(""));
    }

    @Test
    public void formatIsStable() {
        assertEquals("de,nl", Countries.format(Arrays.asList("NL", "de", "nl")));
        assertEquals("", Countries.format(Collections.<String>emptyList()));
        assertEquals(Countries.parse("ch,de"), Countries.parse(Countries.format(Arrays.asList("DE", "CH"))));
    }

    @Test
    public void nodeFiltersAndShortList() {
        final List<String> codes = Countries.parse("nl,de");
        assertEquals(Arrays.asList("{de}", "{nl}"), Countries.nodeFilters(codes));
        assertEquals("DE, NL", Countries.shortList(codes));
    }

    @Test
    public void byNameCoversEveryCountry() {
        final List<String> codes = Countries.byName(Locale.ENGLISH);
        assertEquals(Locale.getISOCountries().length, codes.size());
        assertTrue(codes.indexOf("de") < codes.indexOf("nl"));   // Germany before Netherlands
        assertEquals("Germany (DE)", Countries.label("de", Locale.ENGLISH));
    }

    /* After an update of the database: every code in it can be chosen, or counts as unknown. */
    @Test
    public void placesEveryCodeOfTheDatabase() throws Exception {
        final java.util.Set<String> known = new java.util.HashSet<String>(Countries.byName(java.util.Locale.ENGLISH));
        known.addAll(Countries.UNKNOWN);
        final java.util.Set<String> odd = new java.util.TreeSet<String>();
        final java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(
                Countries.class.getResourceAsStream("/com/subgraph/orchid/geoip/geoip"), "US-ASCII"));
        try {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                if (!line.isEmpty() && !line.startsWith("#")) {
                    final String code = line.substring(line.lastIndexOf(',') + 1).toLowerCase(java.util.Locale.ROOT);
                    if (!known.contains(code)) {
                        odd.add(code);
                    }
                }
            }
        } finally {
            in.close();
        }
        assertEquals(java.util.Collections.emptySet(), odd);
    }
}
