package org.mhatta.rakkyo;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.subgraph.orchid.CircuitInfo;
import com.subgraph.orchid.DormantListener;
import com.subgraph.orchid.GuardInfo;
import com.subgraph.orchid.ProxyStatistics;
import com.subgraph.orchid.TorClient;
import com.subgraph.orchid.TorConfig;
import com.subgraph.orchid.TorInitializationListener;
import com.subgraph.orchid.TrafficInfo;
import com.subgraph.orchid.logging.LogHandler;
import com.subgraph.orchid.logging.Logger;
import com.subgraph.orchid.logging.SysLog;
import com.subgraph.orchid.transport.HostResolver;
import com.subgraph.orchid.transport.WebTunnelTransport;

/**
 * The one Orchid client of the process: starts and stops it, and tells the
 * UI and the foreground service how it is doing.
 *
 * <p>A TorClient cannot be restarted, so each connection gets a new one,
 * and the old one's threads are waited for before it (see {@link #retire}).
 * Starting and stopping run on a thread of their own; queries that may be
 * slow ({@link TorClient#getCircuits()}, which loads the GeoIP database on
 * first use) run on another, so that they never wait behind a stop.
 * Listeners are called on the main thread.
 */
final class TorController {
    private static final String TAG = "Rakkyo";
    /** The proxies listen on the loopback address only. */
    static final String LISTEN_ADDRESS = "127.0.0.1";
    /** How long a stopped client's threads are waited for (as TorClient#close()). */
    private static final long RETIRE_WAIT_SECONDS = 10;

    /**
     * PAUSED: no client, but the proxy ports stay bound and every
     * connection to them is closed at once.  Apps that are set to use the
     * proxy then fail, instead of reaching another app that took the port
     * (see {@link #pause}).  A PAUSED status with a {@link Status#failure}
     * is a failed start that holds the ports ("Keep the ports" on).
     */
    enum State { STOPPED, STARTING, RUNNING, STOPPING, FAILED, PAUSED }

    enum Failure {
        /** A port is taken by another app; {@link Status#failedPort} says which. */
        PORT_IN_USE,
        /** Bridges are on but the lines are not usable. */
        BAD_BRIDGES,
        OTHER
    }

    private static final java.util.concurrent.atomic.AtomicLong SEQUENCE = new java.util.concurrent.atomic.AtomicLong();

    /** What the UI shows.  Immutable. */
    static final class Status {
        /** Grows with each new status, so that a listener can tell an old one from a new one. */
        final long seq = SEQUENCE.incrementAndGet();
        final State state;
        final int percent;
        final boolean dormant;
        final Failure failure;
        final int failedPort;
        /** The settings the running client was started with, or null. */
        final Prefs.Snapshot settings;

        Status(State state, int percent, boolean dormant, Failure failure, int failedPort, Prefs.Snapshot settings) {
            this.state = state;
            this.percent = percent;
            this.dormant = dormant;
            this.failure = failure;
            this.failedPort = failedPort;
            this.settings = settings;
        }

        boolean isActive() {
            return state == State.STARTING || state == State.RUNNING;
        }
    }

    interface Listener {
        void onStatusChanged(Status status);
    }

    interface Callback<T> {
        void onResult(T result);
    }

    private static TorController instance;

    private final Context context;
    private final Prefs prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService control = Executors.newSingleThreadExecutor();
    private final ExecutorService query = Executors.newSingleThreadExecutor();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<Listener>();

    /** Touched on the control thread only, except for reads of the volatile fields. */
    private volatile TorClient client;
    private volatile Status status = new Status(State.STOPPED, 0, false, null, 0, null);
    /** Bumped for each client, so that callbacks of an old one are ignored. */
    private volatile int generation;
    private ConnectivityManager.NetworkCallback networkCallback;
    /*
     * The proxy ports, bound by Rakkyo and kept while the client restarts
     * (Orchid's own ports would be closed by stop() and bound again by the
     * next client, and in between any app could bind them, and receive
     * the connections, host names and passwords meant for Tor).  Closed
     * when the proxy stops or fails.  Control thread only.
     */
    private ServerSocket socksSocket;
    private ServerSocket httpSocket;
    /** Accepting and closing connections on the ports while PAUSED. */
    private final List<Refuser> refusers = new java.util.ArrayList<Refuser>();
    /** The puzzle solver for onion services, kept from one client to the next. */
    private final PuzzleSolver powSolver = new PuzzleSolver();

    static synchronized TorController get(Context context) {
        if (instance == null) {
            instance = new TorController(context.getApplicationContext());
        }
        return instance;
    }

    private TorController(Context context) {
        this.context = context;
        this.prefs = new Prefs(context);
        installLogHandler((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0);
    }

    /*
     * Orchid's log goes to logcat in debug builds only.  Orchid leaves out
     * the destinations of streams and the addresses of guards and bridges
     * (SafeLogging is on by default), but even its warnings say what the
     * client does and when, and logcat can be read with adb, in bug reports
     * and by device makers' log collection.  Release builds forward
     * nothing; why the proxy could not start is shown in the app.
     */
    private static void installLogHandler(final boolean debuggable) {
        Logger.setHandler(new LogHandler() {
            public void log(SysLog level, String name, String message, Throwable throwable) {
                if (!debuggable) {
                    return;
                }
                final String text = name + ": " + message;
                if (level.isGreaterOrEqual(SysLog.ERROR)) {
                    Log.e(TAG, text, throwable);
                } else if (level.isGreaterOrEqual(SysLog.WARNING)) {
                    Log.w(TAG, text, throwable);
                } else if (level.isGreaterOrEqual(SysLog.INFORMATIONAL)) {
                    Log.i(TAG, text, throwable);
                }
            }
        });
    }

    Status status() {
        return status;
    }

    /** Add a listener; it is told the current status at once. */
    void addListener(Listener l) {
        listeners.add(l);
        l.onStatusChanged(status);
    }

    void removeListener(Listener l) {
        listeners.remove(l);
    }

    /** Start Orchid unless it is starting or running.  Call {@link TorService#start} instead from the UI. */
    void start() {
        control.execute(new Runnable() {
            public void run() {
                if (client == null) {
                    startOnControlThread();
                }
            }
        });
    }

    void stop() {
        control.execute(new Runnable() {
            public void run() {
                stopOnControlThread(State.STOPPED, null, 0);
            }
        });
    }

    /**
     * Stop the client but keep the ports, refusing every connection: while
     * Rakkyo holds them, no other app can bind them and receive what is
     * meant for Tor (host names, passwords, traffic) from the apps set up
     * to use the proxy.  The ports are bound if they are not held yet (after
     * a failure, or when Android restarted the process).
     */
    void pause() {
        control.execute(new Runnable() {
            public void run() {
                pauseOnControlThread();
            }
        });
    }

    /** Stop and start again, so that changed settings take effect. */
    void restart() {
        control.execute(new Runnable() {
            public void run() {
                // No STOPPED in between: the service would take it for the end.
                stopOnControlThread(State.STOPPING, null, 0);
                startOnControlThread();
            }
        });
    }

    private void pauseOnControlThread() {
        // A client stops with its ports kept (as for a restart).
        stopOnControlThread(State.STOPPING, null, 0);
        final Prefs.Snapshot settings = prefs.snapshot();
        if (holdPorts(settings)) {
            setStatus(new Status(State.PAUSED, 0, false, null, 0, settings));
        }
    }

    /*
     * Bind the ports if they are not held yet and refuse every connection
     * on them.  False, with the status FAILED (PORT_IN_USE) and nothing
     * held, if another app has one.
     */
    private boolean holdPorts(Prefs.Snapshot settings) {
        stopRefusing();
        int port = settings.socksPort;
        try {
            socksSocket = keepOrBind(socksSocket, settings.socksPort);
            port = settings.httpPort;
            if (settings.httpPort != 0) {
                httpSocket = keepOrBind(httpSocket, settings.httpPort);
            } else {
                closeQuietly(httpSocket);
                httpSocket = null;
            }
        } catch (IOException e) {
            Log.w(TAG, "Cannot listen on port " + port + ": " + e.getMessage());
            closePorts();
            setStatus(new Status(State.FAILED, 0, false, Failure.PORT_IN_USE, port, null));
            return false;
        }
        refuse(socksSocket);
        refuse(httpSocket);
        return true;
    }

    /*
     * The client could not start (unusable bridge lines, or Orchid refused
     * to start).  With "Keep the ports" on, the ports are held as in a
     * pause, so that no other app can take them and receive what the apps
     * set up for the proxy send (audit E5): the status is PAUSED with the
     * failure, and the service stays in the foreground.  Otherwise, and
     * when the ports cannot be bound, they are closed and the status is
     * FAILED.
     */
    private void failOnControlThread(Failure failure) {
        if (prefs.isKeepPorts()) {
            final Prefs.Snapshot settings = prefs.snapshot();
            if (holdPorts(settings)) {
                setStatus(new Status(State.PAUSED, 0, false, failure, 0, settings));
            }
            return;
        }
        closePorts();
        setStatus(new Status(State.FAILED, 0, false, failure, 0, null));
    }

    private void startOnControlThread() {
        // Paused: Orchid takes over the ports from the refusers.
        stopRefusing();
        final Prefs.Snapshot settings = prefs.snapshot();
        final int gen = ++generation;
        setStatus(new Status(State.STARTING, 0, false, null, 0, settings));

        final BridgeLines.Result bridges = BridgeLines.parse(settings.bridges);
        if (settings.useBridges && (!bridges.isValid() || bridges.bridges.isEmpty())) {
            failOnControlThread(Failure.BAD_BRIDGES);
            return;
        }

        // The ports first: a port that another app holds is found before
        // Orchid starts, and one that Rakkyo already holds is kept.
        int port = settings.socksPort;
        try {
            socksSocket = keepOrBind(socksSocket, settings.socksPort);
            port = settings.httpPort;
            if (settings.httpPort != 0) {
                httpSocket = keepOrBind(httpSocket, settings.httpPort);
            } else {
                closeQuietly(httpSocket);
                httpSocket = null;
            }
        } catch (IOException e) {
            Log.w(TAG, "Cannot listen on port " + port + ": " + e.getMessage());
            closePorts();
            setStatus(new Status(State.FAILED, 0, false, Failure.PORT_IN_USE, port, null));
            return;
        }

        final TorClient c = new TorClient();
        final TorConfig config = c.getConfig();
        config.setDataDirectory(new File(context.getNoBackupFilesDir(), "orchid"));
        config.setSocksListenAddress(LISTEN_ADDRESS);
        // One password per profile, or none: see Profiles.
        config.setSocksPasswords(settings.passwords);
        config.setIsolateDestAddr(settings.isolateDest);
        config.setSafeSocks(settings.safeSocks);
        config.setIPv6Traffic(settings.ipv6Traffic);
        // An hour without use and Orchid rests; the next connection wakes it.
        config.setDormantClientTimeout(1, TimeUnit.HOURS);
        // What apps have not read yet, within this app's heap.
        config.setMaxUnreadBytes(Limits.maxUnreadBytes(memoryClass()));
        // Onion services that ask for proof of work (Orchid 3.5.0, orchid-pow).
        // Given here rather than found by ServiceLoader, so that R8 and the
        // service file have nothing to agree on.
        config.setOnionServicePowSolver(powSolver);
        config.setOnionServicePowMaxEffort(PuzzleSolver.MAX_EFFORT);
        // Orchid reads these whenever it chooses a relay, but circuits
        // already built stay as they are, so a change needs a reconnect
        // (needsRestart).  A stream for which no exit fits fails.
        Countries.apply(config, settings.exitCountries, settings.excludeCountries);
        if (settings.useBridges) {
            config.setUseBridges(true);
            // The platform's certificate authorities, and the server's name
            // looked up with DNS over HTTPS or the system's resolver, keeping
            // only addresses on the internet (audit E2).
            config.registerTransport(new WebTunnelTransport(null, new PublicAddresses(settings.webTunnelDns != null
                    ? new DnsOverHttps(settings.webTunnelDns) : HostResolver.SYSTEM)));
            // Plain, WebTunnel and obfs4 lines, as BridgeLines checked them
            // (Orchid 3.3.0 has obfs4 built in).
            for (BridgeLines.Bridge b : bridges.bridges) {
                config.addBridge(b.line);
            }
        }

        c.addInitializationListener(new TorInitializationListener() {
            public void initializationProgress(String message, int percent) {
                if (gen == generation && status.state == State.STARTING) {
                    setStatus(new Status(State.STARTING, percent, false, null, 0, settings));
                }
            }

            public void initializationCompleted() {
                if (gen == generation) {
                    setStatus(new Status(State.RUNNING, 100, c.isDormant(), null, 0, settings));
                }
            }
        });
        c.addDormantListener(new DormantListener() {
            public void dormantStateChanged(boolean dormant) {
                final Status s = status;
                if (gen == generation && s.state == State.RUNNING) {
                    setStatus(new Status(State.RUNNING, 100, dormant, null, 0, s.settings));
                }
            }
        });

        try {
            c.start();
        } catch (RuntimeException e) {
            Log.e(TAG, "Orchid failed to start", e);
            generation++;
            retire(c);
            failOnControlThread(Failure.OTHER);
            return;
        }

        // Accepting only after start(): stop() stops a started client only.
        try {
            c.enableSocksListener(socksSocket);
            if (httpSocket != null) {
                c.enableHttpTunnelListener(httpSocket);
            }
        } catch (RuntimeException e) {
            // TorException, or IllegalStateException if the client stopped meanwhile
            Log.w(TAG, "Cannot accept on the proxy ports: " + e.getMessage());
            generation++;
            retire(c);
            failOnControlThread(Failure.OTHER);
            return;
        }
        client = c;
        watchNetwork();
    }

    /* The heap this app may use, in MiB (no largeHeap), or 0 if unknown. */
    private int memoryClass() {
        final ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        return am == null ? 0 : am.getMemoryClass();
    }

    /*
     * The server socket for a port: the one already held if it is for that
     * port, else a new one on the loopback address (the old one closed).
     */
    private static ServerSocket keepOrBind(ServerSocket held, int port) throws IOException {
        if (held != null && !held.isClosed() && held.getLocalPort() == port) {
            return held;
        }
        closeQuietly(held);
        return new ServerSocket(port, 50, InetAddress.getByName(LISTEN_ADDRESS));
    }

    private void refuse(ServerSocket socket) {
        if (socket != null) {
            final Refuser r = new Refuser(socket);
            refusers.add(r);
            r.start();
        }
    }

    private void stopRefusing() {
        for (Refuser r : refusers) {
            r.finish();
        }
        refusers.clear();
    }

    /*
     * Accepts on a held port and closes each connection at once: the app
     * on the other end sees the proxy refuse, and learns nothing else.  The
     * accept times out now and then, so that finish() can stop the thread
     * without closing the socket, which the next client takes over.
     */
    static final class Refuser extends Thread {
        private static final int POLL_MS = 200;
        private final ServerSocket socket;
        private volatile boolean running = true;

        Refuser(ServerSocket socket) {
            super("Rakkyo refuser :" + socket.getLocalPort());
            this.socket = socket;
            setDaemon(true);
        }

        @Override
        public void run() {
            try {
                socket.setSoTimeout(POLL_MS);
                while (running) {
                    try {
                        final Socket s = socket.accept();
                        try {
                            s.setSoLinger(true, 0);
                        } catch (IOException e) {
                            // closed anyway
                        }
                        s.close();
                    } catch (SocketTimeoutException e) {
                        // check running
                    }
                }
            } catch (IOException e) {
                // The port was closed: nothing to refuse any more.
            }
        }

        void finish() {
            running = false;
            try {
                join(2 * POLL_MS + 1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            try {
                if (!socket.isClosed()) {
                    socket.setSoTimeout(0);
                }
            } catch (IOException e) {
                // closed meanwhile
            }
        }
    }

    private void closePorts() {
        stopRefusing();
        closeQuietly(socksSocket);
        closeQuietly(httpSocket);
        socksSocket = null;
        httpSocket = null;
    }

    private static void closeQuietly(ServerSocket s) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException e) {
                // closing anyway
            }
        }
    }

    /*
     * With next STOPPING (a restart, or a pause), the ports stay open for
     * the next client or the refusers, which take them over; Orchid's
     * stop() returns once the old client no longer accepts on them.
     * Otherwise they are closed.
     */
    private void stopOnControlThread(State next, Failure failure, int failedPort) {
        final TorClient c = client;
        if (c == null) {
            if (next != State.STOPPING) {
                closePorts();
            }
            if (status.state != next || failure != null) {
                setStatus(new Status(next, 0, false, failure, failedPort, null));
            }
            return;
        }
        generation++;
        client = null;
        unwatchNetwork();
        setStatus(new Status(State.STOPPING, 0, false, null, 0, null));
        retire(c);
        if (next != State.STOPPING) {
            closePorts();
        }
        setStatus(new Status(next, 0, false, failure, failedPort, null));
    }

    /*
     * Stop a client and wait for its threads to end (Orchid 3.2), so that
     * a change of settings, a pause or a reconnect does not leave a
     * stopped client's circuit builders and connections behind; before 3.2
     * they stayed until the process ended, and each restart added some.
     * On the control thread only (never the main thread): the wait is
     * usually a fraction of a second, at most RETIRE_WAIT_SECONDS.  The
     * proxy ports are not closed by this (see stopOnControlThread).
     */
    private static void retire(TorClient c) {
        c.stop();
        try {
            if (!c.awaitTermination(RETIRE_WAIT_SECONDS, TimeUnit.SECONDS)) {
                Log.w(TAG, "Some threads of the stopped client are still running");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Apply the current settings to the running client, where it can take
     * them without a restart (not the countries, which circuits already
     * built would not follow): the passwords (profiles), the isolation by
     * destination, SafeSocks and IPv6Traffic, which Orchid reads for each
     * new request.
     * The connections of a profile that was removed or given a new
     * password are closed (Orchid 2.11.0), since its old password would
     * otherwise keep them open; others stay as they are.  The rest (ports,
     * bridges) waits for the next connection; {@link #needsRestart} says
     * whether there is any.
     */
    void applySettings() {
        control.execute(new Runnable() {
            public void run() {
                final TorClient c = client;
                final Status s = status;
                if (s.state == State.PAUSED && s.settings != null) {
                    // Hold the ports as they are set now.
                    final Prefs.Snapshot wanted = prefs.snapshot();
                    if (s.settings.socksPort != wanted.socksPort || s.settings.httpPort != wanted.httpPort) {
                        pauseOnControlThread();
                    }
                    return;
                }
                if (c == null || s.settings == null || !s.isActive()) {
                    return;
                }
                final Prefs.Snapshot now = prefs.snapshot();
                final Prefs.Snapshot old = s.settings;
                if (now.passwords.equals(old.passwords) && now.isolateDest == old.isolateDest
                        && now.safeSocks == old.safeSocks && now.ipv6Traffic == old.ipv6Traffic) {
                    return;
                }
                final TorConfig config = c.getConfig();
                config.setSocksPasswords(now.passwords);
                config.setIsolateDestAddr(now.isolateDest);
                config.setSafeSocks(now.safeSocks);
                config.setIPv6Traffic(now.ipv6Traffic);
                int closed = 0;
                for (String profile : Profiles.toDisconnect(old.passwords, now.passwords)) {
                    closed += c.closeProxyConnections(profile);
                }
                if (closed > 0) {
                    Log.i(TAG, "Closed " + closed + " connections made with a password that is no longer valid");
                }
                setStatus(new Status(s.state, s.percent, s.dormant, s.failure, s.failedPort,
                        new Prefs.Snapshot(old.socksPort, old.httpPort, now.passwords, now.isolateDest,
                                now.safeSocks, now.ipv6Traffic, old.useBridges, old.bridges, old.webTunnelDns,
                                old.exitCountries, old.excludeCountries)));
            }
        });
    }

    /** Whether the client must be restarted to use these settings (after applySettings). */
    static boolean needsRestart(Prefs.Snapshot running, Prefs.Snapshot wanted) {
        return running.socksPort != wanted.socksPort || running.httpPort != wanted.httpPort
                || !running.exitCountries.equals(wanted.exitCountries)
                || !running.excludeCountries.equals(wanted.excludeCountries)
                || running.useBridges != wanted.useBridges
                || (wanted.useBridges && (!running.bridges.equals(wanted.bridges)
                        || running.webTunnelDns != wanted.webTunnelDns));
    }

    /* Tell Orchid when the device changes networks (Wi-Fi to mobile data, back online). */
    private void watchNetwork() {
        final ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return;
        }
        networkCallback = new ConnectivityManager.NetworkCallback() {
            private Network current;
            private boolean lost;

            @Override
            public void onAvailable(Network network) {
                // Also called once at registration, for the network in use: not a change.
                final boolean changed = (current != null && !current.equals(network)) || lost;
                current = network;
                lost = false;
                if (changed) {
                    notifyNetworkChanged();
                }
            }

            @Override
            public void onLost(Network network) {
                if (network.equals(current)) {
                    lost = true;
                }
            }
        };
        try {
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (RuntimeException e) {
            // Too many callbacks registered (a TooManyRequestsException on 11+).
            Log.w(TAG, "Cannot watch the network: " + e);
            networkCallback = null;
        }
    }

    private void unwatchNetwork() {
        if (networkCallback == null) {
            return;
        }
        final ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        try {
            cm.unregisterNetworkCallback(networkCallback);
        } catch (RuntimeException e) {
            // Not registered
        }
        networkCallback = null;
    }

    private void notifyNetworkChanged() {
        control.execute(new Runnable() {
            public void run() {
                final TorClient c = client;
                if (c != null && status.state == State.RUNNING) {
                    Log.i(TAG, "The default network changed");
                    c.notifyNetworkChanged();
                }
            }
        });
    }

    /**
     * A new identity: new circuits for everything opened from now on.
     * The callback gets 0 if it took effect now, the milliseconds until it
     * does (Orchid allows one every 10 seconds), or -1 if Orchid is not
     * running.
     */
    void newIdentity(final Callback<Long> callback) {
        control.execute(new Runnable() {
            public void run() {
                final TorClient c = client;
                long result = -1;
                if (c != null && status.state == State.RUNNING) {
                    result = c.newIdentity();
                }
                post(callback, result);
            }
        });
    }

    /**
     * A new identity for one app's profile: the circuits its connections
     * used take no new connections; other apps keep theirs.  The callback
     * gets the number of circuits retired, or -1 if Orchid is not running.
     */
    void newIdentity(final String profile, final Callback<Integer> callback) {
        control.execute(new Runnable() {
            public void run() {
                final TorClient c = client;
                int result = -1;
                if (c != null && status.state == State.RUNNING) {
                    result = c.newIdentity(profile);
                }
                post(callback, result);
            }
        });
    }

    /**
     * What the proxy ports were asked since the client started, by profile
     * (requests, and those that gave only an IP address), or null when no
     * client runs.  Cheap; any thread.
     */
    ProxyStatistics statistics() {
        final TorClient c = client;
        return c == null ? null : c.getProxyStatistics();
    }

    /**
     * The protocols the network now requires of clients and this Orchid
     * lacks, as "Name=versions ...", or null when none are missing or no
     * client runs.  Tor clients that miss one refuse to run.  Orchid 3
     * refuses new streams then (TorConfig#getRequireClientProtocols(), left
     * on), and Home tells the user to update.  There is no setting to go
     * on regardless: a required protocol is one the network no longer
     * works safely without.  Cheap; any thread.
     */
    String missingRequiredProtocols() {
        final TorClient c = client;
        if (c == null) {
            return null;
        }
        final com.subgraph.orchid.data.ProtocolVersions missing = c.getMissingRequiredProtocols();
        return missing.isEmpty() ? null : missing.toProtocolString();
    }

    /**
     * Failed connections to bridges by reason, since the last one that
     * succeeded (Orchid 3.1.1), or null when no client runs.  No bridge or
     * address in it.  Cheap; any thread.
     */
    java.util.Map<com.subgraph.orchid.BridgeConnectionFailure, Integer> bridgeFailures() {
        final TorClient c = client;
        return c == null ? null : c.getBridgeConnectionFailures();
    }

    /**
     * How far the device's clock seems to be from the relays', in seconds
     * (positive: ahead), or null when no client runs or fewer than three
     * relays have said (Orchid 3.4.0).  Cheap; any thread.
     */
    Long clockSkew() {
        final TorClient c = client;
        if (c == null) {
            return null;
        }
        final java.util.OptionalLong skew = c.getClockSkew();
        return skew.isPresent() ? skew.getAsLong() : null;
    }

    /** Whether an onion service's puzzle is being solved.  Cheap; any thread. */
    boolean isSolvingPuzzle() {
        return client != null && powSolver.isSolving();
    }

    /**
     * Whether the countries chosen leave no exit at all (see
     * {@link Countries#noExitFits}), on the main thread; false when no
     * countries are chosen, no client runs or the relays are not known yet.
     */
    void noExitFits(final Callback<Boolean> callback) {
        final Prefs.Snapshot settings = status.settings;
        if (settings == null || settings.exitCountries.isEmpty() && settings.excludeCountries.isEmpty()) {
            callback.onResult(false);
            return;
        }
        query.execute(new Runnable() {
            public void run() {
                final TorClient c = client;
                boolean result = false;
                if (c != null) {
                    try {
                        result = Countries.noExitFits(c.getDirectory().getAllRouters(),
                                settings.exitCountries, settings.excludeCountries);
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Cannot look for exits: " + e);
                    }
                }
                post(callback, result);
            }
        });
    }

    /** Bytes sent and received, or null when no client runs.  Cheap; any thread. */
    TrafficInfo traffic() {
        final TorClient c = client;
        return c == null ? null : c.getTrafficInfo();
    }

    /** The circuits, on the main thread; an empty list when no client runs. */
    void circuits(final Callback<List<CircuitInfo>> callback) {
        query.execute(new Runnable() {
            public void run() {
                final TorClient c = client;
                List<CircuitInfo> result = Collections.emptyList();
                if (c != null) {
                    try {
                        result = c.getCircuits();
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Cannot list the circuits: " + e);
                    }
                }
                post(callback, result);
            }
        });
    }

    /** The entry guards, on the main thread; an empty list when no client runs. */
    void guards(final Callback<List<GuardInfo>> callback) {
        query.execute(new Runnable() {
            public void run() {
                final TorClient c = client;
                List<GuardInfo> result = Collections.emptyList();
                if (c != null) {
                    try {
                        result = c.getEntryGuards();
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Cannot list the entry guards: " + e);
                    }
                }
                post(callback, result);
            }
        });
    }

    /** Run a slow task off the main thread and hand its result to the main thread. */
    <T> void background(final java.util.concurrent.Callable<T> task, final Callback<T> callback) {
        query.execute(new Runnable() {
            public void run() {
                T result = null;
                try {
                    result = task.call();
                } catch (Exception e) {
                    Log.w(TAG, "Background task failed: " + e);
                }
                post(callback, result);
            }
        });
    }

    private <T> void post(final Callback<T> callback, final T result) {
        main.post(new Runnable() {
            public void run() {
                callback.onResult(result);
            }
        });
    }

    private void setStatus(final Status s) {
        status = s;
        main.post(new Runnable() {
            public void run() {
                // Only the latest status matters; skip ones already superseded.
                if (status != s) {
                    return;
                }
                for (Listener l : listeners) {
                    l.onStatusChanged(s);
                }
            }
        });
    }
}
