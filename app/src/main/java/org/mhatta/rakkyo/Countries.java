package org.mhatta.rakkyo;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Countries the user chooses for the exits of circuits (Tor's ExitNodes)
 * or to keep out of circuits altogether (ExcludeNodes), as two-letter
 * codes.  Orchid matches them against the country of each relay's address
 * in the bundled GeoIP database: the address the relay publishes, which
 * can differ from the one a site sees.
 *
 * <p>Stored as lower-case codes separated by commas, sorted, each once, so
 * that two choices of the same countries compare equal.  Pure Java so that
 * it can be tested on the JVM.
 */
final class Countries {
    private Countries() {
    }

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
