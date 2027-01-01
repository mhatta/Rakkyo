package org.mhatta.rakkyo;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import com.subgraph.orchid.Router;
import com.subgraph.orchid.TorConfig;

/**
 * Countries the user chooses for the exits of circuits (Tor's ExitNodes)
 * or whose relays Orchid is not to choose (ExcludeNodes), as two-letter
 * codes.  Relays that others choose can still be in the latter: an onion
 * service's introduction points and directories, the bridges, and the
 * directories of the first start.  Orchid matches them against the country
 * of each relay's address in the bundled GeoIP database: the address the
 * relay publishes, which can differ from the one a site sees.
 *
 * <p>Stored as lower-case codes separated by commas, sorted, each once, so
 * that two choices of the same countries compare equal.  Pure Java so that
 * it can be tested on the JVM.
 */
final class Countries {
    private Countries() {
    }

    /**
     * What the database says of addresses it knows no country for ("??",
     * "ZZ"), or only a region ("EU", "AP"), and codes in it that are no
     * country's now.  None can be chosen, so with countries to avoid, relays
     * there are left out too: they could be in one of them.  Tor does the
     * same for "??" (GeoIPExcludeUnknown auto).  CountriesTest finds new
     * ones after an update of the database.
     */
    static final List<String> UNKNOWN = Collections.unmodifiableList(
            Arrays.asList("??", "zz", "eu", "ap", "uk", "cs", "an", "nt"));

    /** The codes in a stored value: two ASCII letters each, lower case, sorted, each once. */
    static List<String> parse(String stored) {
        final TreeSet<String> codes = new TreeSet<String>();
        if (stored != null) {
            for (String s : stored.split(",")) {
                final String c = s.trim().toLowerCase(Locale.ROOT);
                if (c.matches("[a-z]{2}")) {
                    codes.add(c);
                }
            }
        }
        return Collections.unmodifiableList(new ArrayList<String>(codes));
    }

    /** The value to store for these codes (anything else is left out). */
    static String format(Collection<String> codes) {
        final StringBuilder sb = new StringBuilder();
        for (String c : parse(join(codes, ","))) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /** As Orchid's node filters take them: "{de}". */
    static List<String> nodeFilters(List<String> codes) {
        final List<String> filters = new ArrayList<String>();
        for (String c : codes) {
            filters.add("{" + c + "}");
        }
        return filters;
    }

    /**
     * Give Orchid the countries: exits only in the first (any, if empty),
     * and no relay that Orchid chooses in the second.  Before 3.6.0 this
     * had no effect (audit G1); CountriesAppliedTest checks the relays
     * chosen.
     */
    static void apply(TorConfig config, List<String> exits, List<String> excluded) {
        config.setExitNodes(nodeFilters(exits));
        config.setExcludeNodes(nodeFilters(withUnknown(excluded)));
    }

    /* Avoid none, or these and the relays that might be there. */
    private static List<String> withUnknown(List<String> excluded) {
        if (excluded.isEmpty()) {
            return excluded;
        }
        final List<String> all = new ArrayList<String>(excluded);
        all.addAll(UNKNOWN);
        return all;
    }

    /**
     * Whether no relay can be an exit with these countries.  Sites cannot
     * be reached then, and connecting may never finish.  False while the
     * relays are not known yet: Orchid needs a relay's descriptor to use it.
     */
    static boolean noExitFits(Collection<Router> relays, List<String> exits, List<String> excluded) {
        final List<String> avoided = withUnknown(excluded);
        boolean known = false;
        for (Router r : relays) {
            if (!r.isExit() || r.isBadExit() || !r.isRunning() || !r.isValid()) {
                continue;
            }
            known |= r.getCurrentDescriptor() != null;
            final String country = String.valueOf(r.getCountryCode()).toLowerCase(Locale.ROOT);
            if ((exits.isEmpty() || exits.contains(country)) && !avoided.contains(country)) {
                return false;
            }
        }
        return known;
    }

    /** For a settings row: "DE, NL". */
    static String shortList(List<String> codes) {
        return join(codes, ", ").toUpperCase(Locale.ROOT);
    }

    /** Every country code Java knows, in lower case, sorted by its name in this locale. */
    static List<String> byName(final Locale locale) {
        final List<String> codes = new ArrayList<String>();
        for (String c : Locale.getISOCountries()) {
            codes.add(c.toLowerCase(Locale.ROOT));
        }
        final Collator collator = Collator.getInstance(locale);
        Collections.sort(codes, new Comparator<String>() {
            public int compare(String a, String b) {
                return collator.compare(name(a, locale), name(b, locale));
            }
        });
        return codes;
    }

    /** "Germany (DE)" in English. */
    static String label(String code, Locale locale) {
        return name(code, locale) + " (" + code.toUpperCase(Locale.ROOT) + ")";
    }

    static String name(String code, Locale locale) {
        return new Locale("", code.toUpperCase(Locale.ROOT)).getDisplayCountry(locale);
    }

    private static String join(Collection<String> parts, String separator) {
        final StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0) {
                sb.append(separator);
            }
            sb.append(p);
        }
        return sb.toString();
    }
}
