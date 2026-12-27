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
}
