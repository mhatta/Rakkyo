package org.mhatta.rakkyo;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The user's settings.  Orchid is started with a {@link Snapshot} of them.
 *
 * The shared preferences live in the app's private storage and are kept out
 * of backups and device transfers (res/xml/data_extraction_rules.xml).
 */
final class Prefs {
    static final int DEFAULT_SOCKS_PORT = 9150;
    static final int DEFAULT_HTTP_PORT = 8118;
    /** Ports below 1024 cannot be bound by apps. */
    static final int MIN_PORT = 1024;
    static final int MAX_PORT = 65535;

    private static final String FILE = "settings";
    private static final String SOCKS_PORT = "socks_port";
    private static final String HTTP_ENABLED = "http_enabled";
    private static final String HTTP_PORT = "http_port";
    /** 1.0's single password; moved to a profile by {@link #migrate}. */
    private static final String PASSWORD = "password";
    private static final String PROFILES = "profiles";
    /** Absent up to 1.6.0, where turning the password off deleted the profiles. */
    private static final String PASSWORD_REQUIRED = "password_required";
    private static final String ISOLATE_DEST = "isolate_dest";
    private static final String SAFE_SOCKS = "safe_socks";
    private static final String IPV6_TRAFFIC = "ipv6_traffic";
    private static final String USE_BRIDGES = "use_bridges";
    private static final String BRIDGES = "bridges";
    private static final String START_ON_BOOT = "start_on_boot";
    private static final String WANTS_RUNNING = "wants_running";
    private static final String ASKED_NOTIFICATIONS = "asked_notifications";
    private static final String ONBOARDED = "onboarded";
    private static final String KEEP_PORTS = "keep_ports";
    private static final String WANTS_PAUSED = "wants_paused";
    private static final String SUGGESTED_PASSWORD = "suggested_password";
    private static final String WEBTUNNEL_DNS = "webtunnel_dns";
    private static final String EXIT_COUNTRIES = "exit_countries";
    private static final String EXCLUDE_COUNTRIES = "exclude_countries";
    /** The version of the stored settings: absent in 1.0, 2 from 1.1. */
    private static final String SCHEMA = "schema";
    private static final int CURRENT_SCHEMA = 2;
    private static final Object MIGRATION = new Object();

    private final SharedPreferences sp;

    Prefs(Context context) {
        sp = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
        if (sp.getInt(SCHEMA, 0) < CURRENT_SCHEMA) {
            migrate(context.getApplicationContext());
        }
    }

    private Prefs(SharedPreferences sp) {
        this.sp = sp;
    }

    /** For tests: settings that need no migration. */
    static Prefs of(SharedPreferences sp) {
        return new Prefs(sp);
    }

    /*
     * 1.1 changed the defaults: a password is required (one profile is
     * made for a new install) and the HTTP CONNECT port is off, so that
     * other apps on the device can neither use the proxy nor tell from it
     * that Tor is in use.  Settings of 1.0 are kept as they were, so that
     * an update does not cut off the apps already set up: its single
     * password becomes a profile, and the HTTP port stays on unless it was
     * turned off.  The first-run choice is only for new installs.
     */
    private void migrate(Context context) {
        synchronized (MIGRATION) {
            if (sp.getInt(SCHEMA, 0) >= CURRENT_SCHEMA) {
                return;
            }
            final String name = context.getString(R.string.profile_default_name);
            final SharedPreferences.Editor e = sp.edit();
            if (isFrom10()) {
                if (!sp.contains(HTTP_ENABLED)) {
                    e.putBoolean(HTTP_ENABLED, true);
                }
                final String old = sp.getString(PASSWORD, null);
                if (Passwords.isPlausible(old)) {
                    e.putString(PROFILES, Profiles.format(Profiles.add(
                            Collections.<Profiles.Profile>emptyList(), name, old)));
                }
                e.putBoolean(ONBOARDED, true);
            } else {
                e.putBoolean(HTTP_ENABLED, false);
                e.putString(PROFILES, Profiles.format(Profiles.add(
                        Collections.<Profiles.Profile>emptyList(), name, Passwords.generate())));
            }
            e.remove(PASSWORD);
            e.putInt(SCHEMA, CURRENT_SCHEMA);
            e.commit();
        }
    }

    /* 1.0 wrote a setting only when it was changed, or the proxy started. */
    private boolean isFrom10() {
        for (String key : new String[] { SOCKS_PORT, HTTP_ENABLED, HTTP_PORT, PASSWORD, ISOLATE_DEST,
                USE_BRIDGES, BRIDGES, START_ON_BOOT, WANTS_RUNNING, ASKED_NOTIFICATIONS }) {
            if (sp.contains(key)) {
                return true;
            }
        }
        return false;
    }

    /** What Orchid is started with: one consistent copy of the settings. */
    static final class Snapshot {
        final int socksPort;
        /** 0 when the HTTP CONNECT port is off. */
        final int httpPort;
        /** Profile name to password, in order; empty when no password is required. */
        final Map<String, String> passwords;
        final boolean isolateDest;
        /** Refuse requests that give only an IP address (Tor's SafeSocks). */
        final boolean safeSocks;
        /** Let exits connect over IPv6 (Tor's IPv6Traffic, Orchid 3.2). */
        final boolean ipv6Traffic;
        final boolean useBridges;
        final String bridges;
        /** How WebTunnel servers are looked up: a DnsOverHttps.Provider, or null for the system's resolver. */
        final DnsOverHttps.Provider webTunnelDns;
        /** The countries exits must be in (Tor's ExitNodes), as Countries codes; empty for any. */
        final List<String> exitCountries;
        /** The countries no relay of a circuit may be in (Tor's ExcludeNodes); empty for none. */
        final List<String> excludeCountries;

        Snapshot(int socksPort, int httpPort, Map<String, String> passwords, boolean isolateDest, boolean safeSocks,
                boolean ipv6Traffic, boolean useBridges, String bridges, DnsOverHttps.Provider webTunnelDns,
                List<String> exitCountries, List<String> excludeCountries) {
            this.socksPort = socksPort;
            this.httpPort = httpPort;
            this.passwords = passwords;
            this.isolateDest = isolateDest;
            this.safeSocks = safeSocks;
            this.ipv6Traffic = ipv6Traffic;
            this.useBridges = useBridges;
            this.bridges = bridges;
            this.webTunnelDns = webTunnelDns;
            this.exitCountries = exitCountries;
            this.excludeCountries = excludeCountries;
        }

        boolean isPasswordRequired() {
            return !passwords.isEmpty();
        }
    }

    Snapshot snapshot() {
        final List<Profiles.Profile> accepted = isPasswordRequired() ? getProfiles()
                : Collections.<Profiles.Profile>emptyList();
        return new Snapshot(getSocksPort(), isHttpEnabled() ? getHttpPort() : 0, Profiles.passwords(accepted),
                isIsolateDest(), isSafeSocks(), isIpv6Traffic(), isUseBridges(), getBridges(), getWebTunnelDns(),
                getExitCountries(), getExcludeCountries());
    }

    static boolean isValidPort(int port) {
        return port >= MIN_PORT && port <= MAX_PORT;
    }

    int getSocksPort() {
        return sp.getInt(SOCKS_PORT, DEFAULT_SOCKS_PORT);
    }

    void setSocksPort(int port) {
        sp.edit().putInt(SOCKS_PORT, port).apply();
    }

    boolean isHttpEnabled() {
        return sp.getBoolean(HTTP_ENABLED, false);
    }

    void setHttpEnabled(boolean enabled) {
        sp.edit().putBoolean(HTTP_ENABLED, enabled).apply();
    }

    int getHttpPort() {
        return sp.getInt(HTTP_PORT, DEFAULT_HTTP_PORT);
    }

    void setHttpPort(int port) {
        sp.edit().putInt(HTTP_PORT, port).apply();
    }

    /** The profiles, also while no password is required: see {@link #isPasswordRequired}. */
    List<Profiles.Profile> getProfiles() {
        return Profiles.parse(sp.getString(PROFILES, ""));
    }

    private void setProfiles(List<Profiles.Profile> profiles) {
        sp.edit().putString(PROFILES, Profiles.format(profiles)).apply();
    }

    /**
     * Whether the proxy takes only the passwords of the profiles.  It never
     * does without a profile, which is also how 1.1 to 1.6.0 stored "off".
     */
    boolean isPasswordRequired() {
        return sp.getBoolean(PASSWORD_REQUIRED, true) && !getProfiles().isEmpty();
    }

    /** A new profile with a random password; the name must pass Profiles#checkName. */
    Profiles.Profile addProfile(String name) {
        final List<Profiles.Profile> list = Profiles.add(getProfiles(), name, Passwords.generate());
        setProfiles(list);
        return list.get(list.size() - 1);
    }

    /** A new random password for a profile: the app given the old one can no longer connect. */
    void renewPassword(String name) {
        setProfiles(Profiles.renew(getProfiles(), name, Passwords.generate()));
    }

    void removeProfile(String name) {
        setProfiles(Profiles.remove(getProfiles(), name));
    }

    /** Off: the profiles are kept, for when it is on again.  On: one profile, if there is none. */
    void setPasswordRequired(boolean required, String defaultName) {
        sp.edit().putBoolean(PASSWORD_REQUIRED, required).apply();
        if (required && getProfiles().isEmpty()) {
            addProfile(defaultName);
        }
    }

    /** IsolateDestAddr; on by default, as in the mock-up. */
    boolean isIsolateDest() {
        return sp.getBoolean(ISOLATE_DEST, true);
    }

    void setIsolateDest(boolean value) {
        sp.edit().putBoolean(ISOLATE_DEST, value).apply();
    }

    /** Off by default: some apps connect to IP addresses on purpose. */
    boolean isSafeSocks() {
        return sp.getBoolean(SAFE_SOCKS, false);
    }

    void setSafeSocks(boolean value) {
        sp.edit().putBoolean(SAFE_SOCKS, value).apply();
    }

    /*
     * On by default, as in Tor (IPv6Traffic) and Orchid 3.2: sites with
     * only an IPv6 address, and apps that give one, can be reached.  Off,
     * exits connect over IPv4 only and IPv6 addresses are refused, as up
     * to 1.4.
     */
    boolean isIpv6Traffic() {
        return sp.getBoolean(IPV6_TRAFFIC, true);
    }

    void setIpv6Traffic(boolean value) {
        sp.edit().putBoolean(IPV6_TRAFFIC, value).apply();
    }

    boolean isUseBridges() {
        return sp.getBoolean(USE_BRIDGES, false);
    }

    void setUseBridges(boolean value) {
        sp.edit().putBoolean(USE_BRIDGES, value).apply();
    }

    String getBridges() {
        return sp.getString(BRIDGES, "");
    }

    void setBridges(String lines) {
        sp.edit().putString(BRIDGES, lines).apply();
    }

    /** The system's resolver (null) by default: DNS over HTTPS is a choice the user makes. */
    DnsOverHttps.Provider getWebTunnelDns() {
        return DnsOverHttps.Provider.of(sp.getString(WEBTUNNEL_DNS, null));
    }

    void setWebTunnelDns(DnsOverHttps.Provider provider) {
        sp.edit().putString(WEBTUNNEL_DNS, provider == null ? null : provider.name()).apply();
    }

    /** None (any exit) by default: choosing countries leaves fewer exits to blend in with. */
    List<String> getExitCountries() {
        return Countries.parse(sp.getString(EXIT_COUNTRIES, ""));
    }

    void setExitCountries(java.util.Collection<String> codes) {
        sp.edit().putString(EXIT_COUNTRIES, Countries.format(codes)).apply();
    }

    /** None by default. */
    List<String> getExcludeCountries() {
        return Countries.parse(sp.getString(EXCLUDE_COUNTRIES, ""));
    }

    void setExcludeCountries(java.util.Collection<String> codes) {
        sp.edit().putString(EXCLUDE_COUNTRIES, Countries.format(codes)).apply();
    }

    boolean isStartOnBoot() {
        return sp.getBoolean(START_ON_BOOT, false);
    }

    void setStartOnBoot(boolean value) {
        sp.edit().putBoolean(START_ON_BOOT, value).apply();
    }

    /**
     * Whether the user last asked for the proxy to run: used when Android
     * restarts the service after killing the process.
     */
    boolean wantsRunning() {
        return sp.getBoolean(WANTS_RUNNING, false);
    }

    void setWantsRunning(boolean value) {
        sp.edit().putBoolean(WANTS_RUNNING, value).apply();
    }

    /** Whether disconnecting pauses (keeps the ports, refusing connections) rather than stops; on by default. */
    boolean isKeepPorts() {
        return sp.getBoolean(KEEP_PORTS, true);
    }

    void setKeepPorts(boolean value) {
        sp.edit().putBoolean(KEEP_PORTS, value).apply();
    }

    /** Whether the user last left the proxy paused: kept after a process restart or a reboot. */
    boolean wantsPaused() {
        return sp.getBoolean(WANTS_PAUSED, false);
    }

    void setWantsPaused(boolean value) {
        sp.edit().putBoolean(WANTS_PAUSED, value).apply();
    }

    boolean hasAskedForNotifications() {
        return sp.getBoolean(ASKED_NOTIFICATIONS, false);
    }

    void setAskedForNotifications() {
        sp.edit().putBoolean(ASKED_NOTIFICATIONS, true).apply();
    }

    /** Whether the user was asked, once, to turn on the password (see MainActivity#suggestPassword). */
    boolean hasSuggestedPassword() {
        return sp.getBoolean(SUGGESTED_PASSWORD, false);
    }

    void setSuggestedPassword() {
        sp.edit().putBoolean(SUGGESTED_PASSWORD, true).apply();
    }

    /** Whether the first-run choice (which apps will use the proxy) was made. */
    boolean isOnboarded() {
        return sp.getBoolean(ONBOARDED, false);
    }

    void setOnboarded() {
        sp.edit().putBoolean(ONBOARDED, true).apply();
    }
}
