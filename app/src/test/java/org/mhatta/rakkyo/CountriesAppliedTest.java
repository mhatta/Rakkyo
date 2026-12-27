package org.mhatta.rakkyo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.subgraph.orchid.Directory;
import com.subgraph.orchid.Router;
import com.subgraph.orchid.RouterDescriptor;
import com.subgraph.orchid.TorClient;
import com.subgraph.orchid.circuits.path.CircuitPathChooser;
import com.subgraph.orchid.data.IPv4Address;
import com.subgraph.orchid.data.exitpolicy.ExitTarget;

import org.junit.After;
import org.junit.Test;

/**
 * The countries chosen in Settings decide which relays a real TorClient
 * chooses.  With Orchid 3.5.0 they were passed on and had no effect, which
 * no test of the settings alone could tell (audit G1).
 */
public class CountriesAppliedTest {
    private static final int TRIES = 300;
    private static final List<String> NONE = Collections.emptyList();

    private final List<Router> relays = Arrays.asList(relay("DE", 1, true), relay("US", 2, true), relay("FR", 3, true),
            relay("NL", 4, true), relay("US", 5, true), relay("JP", 6, false));
    private final TorClient client = new TorClient();

    @After
    public void tearDown() {
        client.close();
    }

    @Test
    public void onlyExitsInTheExitCountries() throws Exception {
        final CircuitPathChooser chooser = chooser();
        assertEquals(countries("DE", "FR", "NL", "US"), exits(chooser));
        Countries.apply(client.getConfig(), Countries.parse("de,nl"), NONE);
        assertEquals(countries("DE", "NL"), exits(chooser));
        Countries.apply(client.getConfig(), NONE, NONE);
        assertEquals(countries("DE", "FR", "NL", "US"), exits(chooser));
    }

    @Test
    public void noRelayInTheCountriesToAvoid() throws Exception {
        final CircuitPathChooser chooser = chooser();
        Countries.apply(client.getConfig(), NONE, Countries.parse("us"));
        assertEquals(countries("DE", "FR", "NL"), exits(chooser));
        final Method middle = CircuitPathChooser.class.getDeclaredMethod("chooseMiddleNode", Set.class);
        middle.setAccessible(true);
        final Set<String> middles = new TreeSet<String>();
        for (int i = 0; i < TRIES; i++) {
            middles.add(((Router) middle.invoke(chooser, Collections.<Router>emptySet())).getCountryCode());
        }
        assertEquals(countries("DE", "FR", "JP", "NL"), middles);
    }

    /*
     * A port that no exit in the exit countries serves (here 25, which only
     * US exits do) must not leave the other ports without an exit: Orchid
     * looks for an exit for all of them at once, whichever app asked, and
     * remembers a port for an hour.  It did up to Orchid 3.6.0.
     */
    @Test
    public void aPortOnlyOtherCountriesServeHoldsUpNoOther() throws Exception {
        final CircuitPathChooser chooser = chooser();
        Countries.apply(client.getConfig(), Countries.parse("de,nl"), NONE);
        for (int i = 0; i < TRIES; i++) {
            final Router exit = chooser.chooseExitNodeForTargets(Arrays.asList(port(80), port(443), port(25)));
            assertTrue(String.valueOf(exit), exit != null && countries("DE", "NL").contains(exit.getCountryCode()));
        }
    }

    private static ExitTarget port(final int port) {
        return proxy(ExitTarget.class, new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method m, Object[] args) {
                return m.getName().equals("getPort") ? (Object) port : none(m);
            }
        });
    }

    /* A relay that the database cannot place could be in a country to avoid. */
    @Test
    public void noRelayOfUnknownCountryWithCountriesToAvoid() throws Exception {
        final List<Router> more = new ArrayList<Router>(relays);
        more.add(relay("??", 7, true));
        more.add(relay("EU", 8, true));
        final CircuitPathChooser chooser = chooser(more);
        assertEquals(countries("??", "DE", "EU", "FR", "NL", "US"), exits(chooser));
        Countries.apply(client.getConfig(), NONE, Countries.parse("us"));
        assertEquals(countries("DE", "FR", "NL"), exits(chooser));
        assertTrue(Countries.noExitFits(more, NONE, Countries.parse("de,us,fr,nl")));
    }

    @Test
    public void saysWhenNoExitFits() {
        assertFalse(Countries.noExitFits(relays, NONE, NONE));
        assertFalse(Countries.noExitFits(relays, Countries.parse("de"), NONE));
        // Relays there, but none is an exit
        assertTrue(Countries.noExitFits(relays, Countries.parse("jp"), NONE));
        assertTrue(Countries.noExitFits(relays, Countries.parse("de"), Countries.parse("de")));
        assertTrue(Countries.noExitFits(relays, NONE, Countries.parse("de,us,fr,nl")));
        // Not known yet
        assertFalse(Countries.noExitFits(Collections.<Router>emptyList(), Countries.parse("jp"), NONE));
    }

    /* The path chooser of the client, given these relays. */
    private CircuitPathChooser chooser() throws Exception {
        return chooser(relays);
    }

    private CircuitPathChooser chooser(final List<Router> relays) throws Exception {
        final Object paths = field(field(client, "circuitManager").get(client), "pathChooser")
                .get(field(client, "circuitManager").get(client));
        final Object nodes = field(paths, "nodeChooser").get(paths);
        field(nodes, "directory").set(nodes, proxy(Directory.class, new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method m, Object[] args) {
                return m.getName().equals("getAllRouters") ? relays : none(m);
            }
        }));
        return (CircuitPathChooser) paths;
    }

    private static Field field(Object o, String name) throws Exception {
        final Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static Set<String> exits(CircuitPathChooser chooser) {
        final Set<String> seen = new TreeSet<String>();
        for (int i = 0; i < TRIES; i++) {
            seen.add(chooser.chooseExitNodeForTargets(Collections.<ExitTarget>emptyList()).getCountryCode());
        }
        return seen;
    }

    private static Set<String> countries(String... codes) {
        return new TreeSet<String>(Arrays.asList(codes));
    }

    /* A usable relay with every flag but the bad ones, and Exit if it is one. */
    private static Router relay(final String country, final int network, final boolean exit) {
        final RouterDescriptor descriptor = proxy(RouterDescriptor.class, new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method m, Object[] args) {
                return none(m);
            }
        });
        return proxy(Router.class, new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method m, Object[] args) {
                switch (m.getName()) {
                case "equals": return proxy == args[0];
                case "hashCode": return network;
                case "toString": case "getNickname": return country + network;
                case "getCountryCode": return country;
                case "getAddress": return IPv4Address.createFromString("20." + network + ".0.1");
                case "getEstimatedBandwidth": return 1000;
                case "getCurrentDescriptor": return descriptor;
                case "isExit": return exit;
                case "exitPolicyAccepts": return exit && (country.equals("US") || !args[args.length - 1].equals(25));
                case "isBadExit": case "isHibernating": case "isMiddleOnly": case "isDirectoryAuthority": return false;
                default: return m.getReturnType() == boolean.class ? Boolean.TRUE : none(m);
                }
            }
        });
    }

    private static Object none(Method m) {
        final Class<?> t = m.getReturnType();
        if (t == boolean.class) {
            return false;
        } else if (t == int.class) {
            return 0;
        } else if (t == long.class) {
            return 0L;
        } else if (t == Set.class) {
            return Collections.emptySet();
        }
        return null;
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(CountriesAppliedTest.class.getClassLoader(), new Class<?>[] { type }, handler));
    }
}
