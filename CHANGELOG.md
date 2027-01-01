# Changelog

## 1.7.0 (2027-01-01)

With Orchid 3.6.1.  Orchid 3.6.0 and 3.6.1 come in together.

### Orchid 3.6.0 and 3.6.1

- Bridges get 15 seconds to answer, not 5: a slow WebTunnel or obfs4
  bridge was given up while it was still answering.
- A server that does not read what it is sent can no longer take all the
  places of the proxy (256 connections at once).
- Onion services can be reached by a name with a subdomain
  ("www.example.onion").
- Limits on how long a relay may take over a handshake and a directory over
  an answer; a guard is no longer blamed for a connection that Orchid closed.
- A port that no exit serves no longer makes Orchid build circuits that
  cannot carry it, for an hour after an app asked for it.
- An onion service or an exit can no longer cut off everything that goes
  through the same guard with one malformed cell, nor fill the memory with
  tiny ones.
- The guards are kept when Android kills the app while it saves them, and
  while a new list of relays is taken in.  New ones were chosen at times.
- A bridge that was away at the start is asked again later, while another
  one works.
- A site that refuses connections fails after three exits, not after two
  minutes, and a slow app no longer makes a download stop for good.
- Connecting works with a list of relays that expired within a day, as when
  the clock is some hours ahead.  The list is not downloaded again and again
  then, and relays are not all downloaded anew once a week.
- More relays are used as exits: those that list the ports they refuse.

### Settings

- Privacy › Exit countries: leave the Tor network only from relays in the
  countries you choose.  Privacy › Countries to avoid: do not choose
  relays there for any hop, nor any whose country is not known.  Neither
  is set by default; both leave fewer relays to blend in with.  Relays
  that others choose can still be in a country to avoid: bridges, those an
  onion service names, and the directories of the very first connection.
  (They were taken out of 1.6.0 before its release, since Orchid 3.5.0 did
  not apply them.)
- Home says when no exit fits the countries chosen.

### Other

- "Using it from other apps" says that from Android 17 on, an app in a
  work profile or the private space needs Rakkyo installed there too.

### Fixed

- Turning "Require a password" off no longer deletes the apps set up in
  Settings › Apps: they and their passwords are kept, and work again when
  it is turned back on (#14).
- The marks ⚠ for bridges on this device or the local network, and the
  check of WebTunnel servers' names, also know IPv6 addresses that carry a
  local IPv4 address (::192.168.1.1) and 240.0.0.0/4.
- The puzzles of onion services under attack are solved up to an effort
  of 2000, not 10000, which a phone could seldom finish in the three
  minutes it has: the connection was then made without a proof.  Home says
  while one is being solved.

### Known limitations

- The Persian, Russian and Chinese translations, including the new texts,
  are not yet checked by native speakers.

## 1.6.0 (2026-12-24)

With Orchid 3.5.0.  Orchid 3.4.0 and 3.5.0 come in together.

### Orchid 3.4.0 and 3.5.0

- Onion services that ask for proof of work while under attack can be
  reached: Rakkyo solves their puzzle with orchid-pow, Equi-X in pure
  Java.  At the highest effort that can take some minutes of one core on
  a phone.
- The first relay can be reached over IPv6, as in Tor, and plain bridges
  with an IPv6 address work ("[2001:db8::1]:443 FINGERPRINT").  A relay's
  other address is tried when the first cannot be reached.
- Conflux: when the network asks for it, the streams of an exit circuit
  go over a linked pair of circuits.
- A connection whose relay stops answering is no longer used, and a
  circuit that closes while apps use it no longer holds them up.

### Connecting

- Home says when the device's clock is an hour or more from the relays',
  with a button to the date and time settings: Tor and obfs4 bridges do
  not work with a wrong clock.  When every obfs4 bridge fails, the advice
  now includes checking the clock.
- When Rakkyo cannot start (unusable bridge lines, or Orchid refuses to
  start) and "Keep the ports" is on, it keeps holding the ports, refusing
  connections, instead of letting them go.
- The name of a WebTunnel server that resolves only to addresses on this
  device or the local network is not used.

### Bridges

- Before new lines are saved, obfs4 and plain bridges on this device or
  the local network are listed and marked ⚠, as WebTunnel servers were.
- An obfs4 bridge without a fingerprint is no longer reported as one that
  anyone on the way could pretend to be: its cert= prevents that.
- On Circuits, a bridge's Tor version reads "unknown" instead of nothing.

### Other

- The licences under Settings now include orchid-pow (LGPL-3.0) and the
  texts of the LGPL-3.0 and the GPL-3.0.
- CI builds with JDK 21, as the release, and checks that the release APK
  is reproducible.

### Known limitations

- The Persian, Russian and Chinese translations, including the new texts,
  are not yet checked by native speakers.

## 1.5.0 (2026-12-10)

With Orchid 3.3.0.  Orchid 3.1.1, 3.2.0 and 3.3.0 come in together.

### obfs4 bridges

- obfs4 bridges work, as bridges.torproject.org, @GetBridgesBot and Tor
  Browser hand them out: Orchid 3.3.0 has obfs4 built in, in pure Java,
  so no other program is needed.  A connection to an obfs4 bridge looks
  like random bytes; where obfs4 is blocked, WebTunnel may still get
  through, and the other way round.
- A line whose cert= or iat-mode= is missing or cut short is refused when
  it is entered, with the line's number, instead of failing to connect.

### Orchid 3.1.1, 3.2.0 and 3.3.0

- Every stream keeps to a deadline (2 minutes, as Tor), to onion services
  too, and a name that three exits cannot resolve fails at once: an app
  no longer waits until it gives up.
- The first start is about 10 seconds shorter, and Counter Galois Onion
  takes about a quarter of the CPU time it did.
- SOCKS RESOLVE, and IPv6 destinations through exits that allow them.
- The family certificates of relays are checked.
- A SOCKS RESOLVE that an exit answers with internal addresses (127.0.0.1,
  192.168.x.x…) fails, as in Tor.
- With no bridge or directory reachable, Rakkyo waits longer and longer
  between tries instead of trying again at once: less battery and data
  used where Tor is blocked.

### Connecting

- While Rakkyo connects through bridges that fail, Home says why (the
  server's name cannot be looked up, the bridge cannot be reached, times
  out, or answers wrongly) and what to try: DNS over HTTPS, or other
  bridges.  No bridge or address is shown.
- Settings › Privacy › IPv6 destinations: on by default; off for IPv4
  only, as before.
- A bridge line whose WebTunnel server is written as "localhost.",
  "127.1" or another spelling of a local address is now marked as local,
  as "localhost" and "127.0.0.1" were.
- After a change of ports or bridges, a pause or a reconnect, the old
  client's threads end before the new client starts; before, each restart
  left some behind for as long as the app ran.

### Circuits

- Tap a relay to see its Tor version, bandwidth and flags (not its name,
  fingerprint or address).
- For the first relay of a circuit (the guard or bridge), the series of
  its Tor version ("0.4.9.x") is shown, and not its bandwidth: with these,
  it could be found in the public list of relays.
- Each circuit lists the apps' streams on it: the kind, the port and the
  age.  Where they go, only while "Show where streams go" is on; it is
  off again when you leave the tab, and the screen cannot be captured.

### Other

- F-Droid's listing in Persian, Russian and Chinese (Simplified).

### Known limitations

- The Persian, Russian and Chinese translations are not yet checked by
  native speakers.

## 1.4.0 (2026-12-03)

With Orchid 3.1.0.  1.3 was not released; its changes are here.

### Bridges

- WebTunnel bridges, as bridges.torproject.org hands them out: they look
  like an ordinary HTTPS connection to a website, and get through where
  plain bridges are blocked.  obfs4 and Snowflake are still not
  supported.
- "Scan QR code" in the bridge dialog reads the QR code of
  bridges.torproject.org with a scanner app (such as Binary Eye).  Rakkyo
  does not ask for the camera.
- Before new bridge lines are saved, Rakkyo shows the servers WebTunnel
  will connect to, marks any on the device or the local network, and
  warns of bridges without a fingerprint, which anyone on the way to them
  can impersonate.  Lines saved before without a fingerprint are counted
  under Settings › Bridge lines.
- A WebTunnel line Orchid would leave out (an empty or http url=, as
  bridges.torproject.org sometimes hands out) is refused where it is
  entered, with its line number.
- Settings › "Look up WebTunnel servers with": the network's DNS (the
  default), or DNS over HTTPS with Cloudflare or Quad9, so that the
  network's DNS cannot see or block the server's name.
- The guide says where to get bridges, and how to keep the server's name
  from the network's DNS.

### Orchid 3.0 and 3.1

- Relay cells are encrypted with Counter Galois Onion on every hop that
  supports it, and the consensus is fetched as a diff from the one the
  app has: circuits and directory fetches look like those of current Tor
  clients, and take far less data.
- A closed stream no longer stays counted against the limit on unread
  data (2.11.0), which could close a healthy circuit after a long run.
- While the Tor network requires something this version lacks, apps
  cannot connect until Rakkyo is updated; Home says so.

### Privacy

- Those who use the proxy without a password (from 1.0, or with the
  Wi-Fi setting) are asked once whether to turn it on.
- The limit on unread data follows the app's memory: a quarter of it, at
  most 64 MiB, so that the oldest devices do not run out of memory first.

### Other

- A quick settings tile to connect and disconnect.
- Persian, Russian and Chinese (Simplified), not yet checked by native
  speakers.

## 1.2.0 (2026-12-02)

With Orchid 2.11.0.

### Orchid 2.11.0

- Congestion control is negotiated with every hop, as Tor 0.4.9.12 does,
  and also with onion services that offer it (proposal 324).  A consensus
  can no longer turn it off.
- An exit or onion service that keeps sending after being told to stop
  (XOFF) can no longer fill the phone's memory: Orchid bounds what apps
  have not read yet, and closes the circuit that sends too much.
- When an app reads again, the XON tells the other end how fast it reads,
  as Tor does, instead of 0.
- The ntor-v3 handshake no longer keeps its secret in memory afterwards.

### Apps

- Making a new password for an app, or deleting its profile, now also
  closes the connections the app opened with the old password.  Turning
  passwords on closes the connections made without one.
- Settings › Apps › (an app) › "New identity for this app" gives only that
  app new circuits; the other apps keep theirs.

### Updates

- If the Tor network starts requiring something this version does not
  support, Home says so and asks you to update, instead of connections just
  failing.

### Bridges

- The message for obfs4, Snowflake and WebTunnel bridge lines says what to
  use instead (plain bridges, or Tor Browser or Orbot).

## 1.1.1 (2026-11-24)

- The release APK is built with R8, which removes the code and resources
  the app does not use (F-Droid asks for it).  Nothing is renamed, so
  stack traces read as before.
- English: with the HTTP CONNECT port on, the paused status said "Port
  9150, 8118 is kept"; it now says "Ports 9150, 8118 are kept".
- Japanese: "user" is written ユーザ.

## 1.1.0 (2026-11-22)

Privacy by default, with Orchid 2.9.0, for Android 16.  1.0.1 was not
released; its fixes are here.

### Other apps on the device

Every app on the device can connect to `127.0.0.1`.  1.0 let any of them
use the proxy, tell from it that Tor is in use, and take its ports while
it was stopped.

- A password for each app: Settings › Apps has a profile (a name and a
  random password) for every app set up to use the proxy, and since
  streams with different credentials never share a circuit, each app has
  circuits of its own (Orchid 2.9.0, `TorConfig#setSocksPasswords`).
- New installs require a password and have the HTTP CONNECT port off; the
  first run asks whether the Wi-Fi proxy setting, which can send no
  password, will be used instead.  Updates from 1.0 keep their settings:
  the single password, if any, becomes the "Default" profile.
- Disconnecting pauses: the ports stay bound and refuse every connection,
  so that the apps set up to use the proxy fail instead of reaching an app
  that took the port.  The notification stays, with Connect and "Close the
  ports".  A pause survives a process restart and a reboot.  Settings can
  turn this off.
- The ports also stay open while the proxy restarts to apply new
  settings (Orchid 2.9.0 accepts on server sockets that Rakkyo keeps).  A
  port held by another app is found before the proxy starts, and the
  message says what it means: the apps set to use the port may be
  sending their traffic to that app, not through Tor.
- Passwords, profiles, the isolation by destination and the new SafeSocks
  setting apply at once, without reconnecting.  Ports and bridges still
  need a reconnection.

### DNS leaks

- While connected, the Home screen warns when an app gives the proxy only
  an IP address, which means it looked the host name up itself, outside
  Tor: how many, from which app, and how to fix it.  Settings shows each
  profile's connections since connecting.
- "Refuse connections by IP address" (Tor's SafeSocks), off by default.

### Lock screen, logs, screenshots

- The notifications are no longer shown on a secure lock screen: they say
  that Tor is in use.  (Visibility "private" would not be enough: with
  Android's default lock screen setting, private notifications are shown
  in full.)
- Release builds no longer write Orchid's warnings to logcat, which adb,
  bug reports and device makers' log collection can read.  Orchid 2.9.0
  also leaves the addresses of guards and bridges out of its log.
- The bridge dialog is kept out of screenshots and the recent apps screen,
  and the keyboard is asked not to learn the bridge lines and port
  numbers (IME_FLAG_NO_PERSONALIZED_LEARNING; Android 8.0 and later).
- A copied password is taken off the clipboard after a minute, if it is
  still there.
- The guide says that the Wi-Fi proxy setting does not apply to mobile
  data or other networks, where apps connect directly.
- Orchid 2.9.0: the ports no longer answer stray requests in words that
  name Tor ("Tor is not an HTTP Proxy"), and TLS sessions with relays are
  no longer resumed, so that a guard or bridge cannot link the
  connections made before and after a network change.

### Android 16

- Targets Android 16 (API 36), as Google Play requires from 31 August
  2026, with the Android Gradle plugin 8.13.2.
- The predictive back gesture: Back goes from another tab to Home, and
  leaves the app from Home with the system's animation.

### Build

- Gradle dependency verification (`gradle/verification-metadata.xml`):
  Orchid must be signed by its maintainer's key, and every other
  dependency and plugin match its key or checksum.
  `tools/update-verification-metadata.sh` updates it after a dependency
  change, as CI builds (an empty Gradle home, every task run), adds
  aapt2 for Linux, Windows and macOS (which Gradle does not record), and
  lists what is new for review.  The keys are kept as text in
  `gradle/verification-keyring.keys`.
- CI builds the release APK too; the GitHub Actions are pinned to
  commits, and Dependabot proposes updates.
- Built with the Android Gradle plugin 8.13.2 on Gradle 8.14.3.  The
  release APK is signed outside the build, with APK Signature Scheme v2
  and v3.

## 1.0.0 (2026-11-21)

First release, with Orchid 2.8.0.  Rakkyo runs a proxy on the device that
sends the connections of other apps through the Tor network.  It needs
Android 7.0 (API 24) or later; no root, no native code, no VPN slot.

### Proxy

- SOCKS5 on `127.0.0.1:9150` and HTTP CONNECT on `127.0.0.1:8118`, both
  on the loopback address only; the ports can be changed, and HTTP CONNECT
  turned off.  HTTP CONNECT carries `https://` sites only.
- Optional random password: SOCKS5 user name/password, or
  `Proxy-Authorization` for HTTP CONNECT.
- Separate circuits per destination host (Tor's IsolateDestAddr), on by
  default.
- New identity, from the Home screen or the notification.
- Plain bridges (`ADDRESS:PORT [FINGERPRINT]`).

### Screens

- Home: connect and disconnect, the progress of the connection in four
  steps, the proxy addresses with copy buttons, and the traffic so far.
- Circuits: the circuits in use, idle and on standby, with the country of
  each relay; a summary of the entry guards, which warns and offers
  bridges when none of them can be reached.  The guard details are on a
  screen of their own.  Both are kept out of screenshots and the recent
  apps screen.
- Settings, and a guide to using the proxy from browsers and the Wi-Fi
  proxy setting.
- English and Japanese (per-app language on Android 13 and later); dark
  theme.

### Running

- A foreground service keeps the proxy running, with a notification to
  stop it or ask for a new identity; optionally started at boot.
- Follows network changes (Wi-Fi to mobile data, back online).
- Rests after an hour without use, and wakes at the next connection.

### Privacy

- Country codes come from Tor's GeoIP database (IPFire Location,
  CC BY-SA 4.0), bundled with the app and used only on the device.
- No relays, guards or traffic in the logs or notifications; the app's
  data, entry guards included, is excluded from backups and device
  transfers.
- No network connections of its own besides those of Tor.

### Not yet supported

- Pluggable transports (obfs4, Snowflake, WebTunnel).
- IPv6.
- A VPN mode: only apps set to use the proxy go through the Tor network.
