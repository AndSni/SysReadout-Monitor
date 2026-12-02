# SysReadout Monitor — user manual

SysReadout Monitor (SR Monitor) shows what your phone reveals about itself on pages you swipe
between. Each page looks like a KDE Konsole session on Fedora: a prompt with a command, then that
command's output. The page on screen is the only one that samples, and only while the app is
open. Three optional background features are the one exception: live home-screen widgets, a
status-bar value and a permanent readout notification. When you switch one on, a background
service keeps it up to date (see [section 10](#10-widgets) and [section 11](#11-notifications)).

1. [Moving around](#1-moving-around)
2. [Reading a page](#2-reading-a-page)
3. [The pages](#3-the-pages)
4. [The scan page: find a network or a device](#4-the-scan-page-find-a-network-or-a-device)
5. [The shell](#5-the-shell)
6. [Access and permissions](#6-access-and-permissions)
7. [Shizuku](#7-shizuku)
8. [The DNS monitor](#8-the-dns-monitor)
9. [Settings](#9-settings)
10. [Widgets](#10-widgets)
11. [Notifications](#11-notifications)
12. [Battery use](#12-battery-use)
13. [Privacy](#13-privacy)

## 1. Moving around

- **Swipe** left or right, or tap a **tab**, to change page. The app opens on `sys`
  (Settings › Pages and display › "Open on the last page" makes it open where you left it).
- **Scroll** a page up and down; nothing is ever cut off. Long lines continue on the next row,
  indented under their column.
- **Pinch** with two fingers to change the text size, 8 to 20 sp. It's remembered;
  Settings › Pages and display › "Reset to 12" sets it back to 12.
- **Long-press** any line to copy it. You get the whole line even when it wraps over several
  rows; it lights up for a moment when copied.
- **Tap the first line** of a page (the prompt with the command) to pause that page, like
  pressing Ctrl+Z. It ends with `^Z` and `[1]+ Stopped` until you tap the prompt again.
- **Cyan, underlined** text does something when tapped: grants what's missing, changes a
  setting, or goes to another page.

## 2. Reading a page

- **Blue bold** words on the left are row names (`mem`, `wifi`) and table headers.
- **Grey** is secondary: units, process IDs, timestamps, `# comments`.
- Colour means something, and only then:

| Colour | Means |
|---|---|
| green | fine: a meter below its warning level, a strong signal, `none` thermal status |
| orange | warning: CPU or memory from 70 %, battery below 30 %, above 45 °C, storage above 85 %, medium signal, light or moderate thermal status |
| red | critical: CPU or memory from 90 %, battery below 15 %, above 55 °C, storage above 95 %, weak signal, severe thermal status, low memory |

- Meters work like htop's: `[|||||||      37.0%]`, the bars filling in the colour of the value.
- A line that starts with `!` says what's missing and what a tap does, for example
  `! needs usage access, tap to grant`.

## 3. The pages

| Tab | Command | What it shows |
|---|---|---|
| `sys` | `fastfetch` | in sections. **device**: maker and model, chipset, every ABI and the memory page size, GPU and graphics APIs, display. **android**: version and API level; build number, type and keys, incremental, build date, fingerprint; security and vendor patch with the security patch's age (orange after 3 months, red after 6); Google Play system update; the Android it shipped with, VNDK, the oldest apps it installs; build properties (A/B slot, verified boot, bootloader lock, treble); encryption, verified boot, verity and SELinux (Shizuku), each coloured by what it means; time zone, tzdata version and locale. **kernel and firmware**: kernel release, how it was built (date, flags, compiler; Android 14 lets only Shizuku read it), bootloader and baseband. **runtime and apps**: WebView, Play services and Play Store versions, ART, SDK extensions, media performance class, app counts. **time**: uptime, boot count, clock |
| `cpu` | `top` | cores with load meters (Shizuku) or clock meters (without), load average, thermal status and headroom, every temperature sensor, the monitor's own use, processes by CPU |
| `mem` | `free -h` | RAM and swap meters, memory detail, processes by memory |
| `power` | `upower -d` | battery meter, state, temperature, health, voltage, current and watts, average current and energy left, charge counter, capacity, cycles, time to full, the charger and the most it may deliver (V, A, W), cell technology and low-battery flag, battery saver, doze, do-not-disturb, ringer. With Shizuku, since the last charge: drain overall and per hour, with the screen on and off, in light and deep doze, rated, estimated and learned capacity, time left at that pace, battery use by part of the phone and by app, and wake locks held now |
| `net` | `ip addr; ss -tunp` | connection and speed, Wi-Fi signal, name, channel and standard, networks nearby, IP and gateway, mobile operator and signal, signal quality, 5G / LTE-CA and bandwidths, serving cell, traffic since boot and this month, traffic per app today, open connections per app with server names, recent DNS lookups per app |
| `scan` | `nmcli device wifi list; bluetoothctl scan on` | see [section 4](#4-the-scan-page-find-a-network-or-a-device) |
| `apps` | `dumpsys usagestats` | screen-on time and unlocks today, notifications, screen time per app, notifications per app, foreground services running |
| `sensors` | `sensors` | light, pressure, altitude, temperature, humidity, compass, GPS fix and every satellite, sunrise and sunset, moon, steps, radios, Bluetooth devices and their battery, audio, what's playing, next alarm, developer options and USB |
| `storage` | `df -h` | internal and removable storage, file systems (read-only system images are always full; they're greyed, not flagged), apps by size |
| `journal` | `journalctl -f` | a live event log, newest at the bottom (see below) |
| `shell` | | type commands, see [section 5](#5-the-shell) |

**The journal** keeps up to 500 events: network, power, battery, thermal and memory changes, apps
installed, updated and removed (`net power bat therm mem pkg`); app switches, foreground services,
screen and lock (`fg svc scrn lock`, usage access); new processes and connections, errors and
warnings from logcat (`proc conn logE logW`, Shizuku); DNS lookups (`dns`, DNS monitor);
notifications (`ntf`, notification access). When you come back to it, it catches up on what
Android kept meanwhile (the last hour of usage events, the DNS and notification logs, logcat).
Processes and connections are only seen while the page is open. Each source can be switched off in
Settings › Event journal.

## 4. The scan page: find a network or a device

**Wi-Fi.** Every access point in range, strongest first, its name on the line under its numbers:

```
  dBm  % ±dB SEEN BAND CH SIGNAL
* -52 80 1.2  5/5 5G   36 ||||||||
    HomeNet
```

- `*` marks the network you're connected to; its signal updates live.
- `%` is the signal on the scale `nmcli` uses: -40 dBm or better is 100 %, -100 dBm is 0 %.
- `±dB` is how much the signal wanders between scans, `SEEN` how many of the recent scans found
  it. Low `±dB` and a full `SEEN` mean a steady network.
- Android lets an app scan 4 times in 2 minutes, so the list refreshes about every 30 s. To
  compare spots (say, three home networks from the garden shed), stay at each spot for a minute.
- Needs the location permission and location switched on: Android shows no scan results without
  them.

**Bluetooth.** Paired devices first, even when silent (`linked`: connected but not advertising;
`unseen`: not heard), then everything else heard nearby, each with dBm, %, and `↑` (stronger than
a moment ago), `↓` (weaker) or `=`, and its name on the line below.

**Finding a lost device.** Tap its name. It moves to the top of the page with a full-width meter and
`↑`/`↓`. Walk around slowly and follow the numbers up; hold still for a moment at each spot,
because Bluetooth readings jump. A device that's connected to your phone, like a watch, usually
stops advertising, so SR Monitor reads its signal through the existing connection. A device that's
switched off, out of range or connected to another phone stays silent. Tap the name at the top
again to stop.

Needs the "nearby devices" permission on Android 12 and newer (never used for location), location
on older Android. Scanning runs only while this page is on screen.

## 5. The shell

A line-based shell: type a command, press Send (or Enter), see its output.

- With Shizuku connected, commands run as the `shell` user, with the access adb has. **What they
  change, they change for real** (settings, packages). Without Shizuku they run as SR Monitor's
  own user, which can see little of the system. The prompt says which:
  `[shell@your-phone /]$` or `[u0_a123@your-phone /]$`.
- `cd` carries over from one command to the next; variables don't.
- There's no terminal, so full-screen programs (`vi`, `less`, `top` without `-b -n 1`) don't
  work, and nothing can read input.
- The keys under the prompt: `^C` stops the running command (and everything it started), `↑` and
  `↓` step through history, `clear` clears the screen.
- A running command stops when SR Monitor leaves the screen.

Some commands worth trying: `dumpsys battery`, `getprop ro.product.model`, `pm list packages -3`,
`settings list global`, `cmd wifi status`, `logcat -d -t 50` (stop long ones with `^C`).

## 6. Access and permissions

Nothing is asked for until you tap something that needs it.

| Access | What it adds | How to grant |
|---|---|---|
| Usage access | screen time, traffic, app sizes, app switches and services, screen events | Android settings, opened by the tap |
| Notification access | notification counts and events, what's playing | Android settings, opened by the tap |
| Location | GPS, satellites, Wi-Fi name, networks nearby, serving cell, sunrise | permission dialog |
| Phone | 5G / LTE-CA details | permission dialog |
| Nearby devices | Bluetooth scanning on the scan page | permission dialog |
| Bluetooth | connected devices and their battery | permission dialog |
| Physical activity | steps | permission dialog |
| Shizuku | see [section 7](#7-shizuku) | the Shizuku app |
| Notifications (Android 13+) | the status-bar value and the permanent readout | permission dialog, when you switch one of them on |

If you refuse a permission twice, Android stops showing its dialog; the tap then opens SR
Monitor's page in Android settings instead. Settings › Permissions and Shizuku › "Take a permission back" opens it too.

## 7. Shizuku

[Shizuku](https://shizuku.rikka.app/) lets apps you allow use the shell's access, the same as a
computer connected over adb. It's optional: every page works without it. With it, SR Monitor also
shows processes, connections, per-core load, temperatures, wake locks, battery use per app and
logcat, and the shell runs as `shell`.

Settings › Permissions and Shizuku › Shizuku walks you through it, each step a link:

1. **install**: get Shizuku from its download page (Play Store or GitHub).
2. **start**: open Shizuku and start it. On Android 11 and newer use "Start via wireless
   debugging" and follow its pairing steps (developer options must be on); older Android needs a
   computer with adb once; with root, start it with root.
3. **allow**: let SR Monitor use it.
4. **access** (once it's connected): one tap switches on usage and notification access through
   Shizuku, the same switches as in Android's settings. They stay on after Shizuku stops.

Without root, Shizuku stops when the phone restarts; start it again in the Shizuku app. Until then
the pages show `! shizuku isn't running, tap to start it`. If Shizuku stops while SR Monitor is
open, the pages switch to that line and pick up again by themselves about two seconds after
Shizuku is back. If its helper keeps failing, SR Monitor leaves it alone for a while (30 s,
doubling up to 5 minutes) and says so; tap the line to try again at once.

## 8. The DNS monitor

Shows which app looks up which server name (`imap.gmail.com`, not just an IP), on the net page and
in the journal. It's a local VPN that routes only DNS: each lookup is noted and passed on unchanged
to your network's DNS server. With no DNS server (offline), lookups go unanswered as they would
without the monitor: there is no public fallback. Nothing else goes through it and nothing is
sent anywhere else.
Switch it on in Settings › DNS and names; Android asks once whether to allow the VPN.

- Android allows one VPN at a time, so it can't run next to another VPN.
- If private DNS is set to a specific provider (Android settings › network › private DNS),
  lookups go straight there and the monitor sees none; set it to automatic or off.
- Apps with their own encrypted DNS (some browsers) bypass it.

## 9. Settings

The tab strip has no settings tab. Tap the **gear icon** at the end of the tab strip to open
Settings. Settings use normal Android screens, not the terminal look. Tap the back arrow to go
back to the pages.

| Screen | What it does |
|---|---|
| Pages and display | refresh interval: 1, 2, 5 or 10 s (shell-based tables refresh every 5 s at most, dumpsys every 10 s, battery use every 5 minutes); text size (pinch on any page to change it, "Reset to 12" to go back); the banner at the top of `sys`; open on the last page; which pages show and their order |
| Live widgets | the live updates switch, the widgets you placed, and the Add and Edit buttons, see [section 10](#10-widgets) |
| Notifications | the status-bar value and the permanent readout, see [section 11](#11-notifications) |
| Background activity | the service status, the update interval, the wake lock, battery advice, the history and the consent |
| Permissions and Shizuku | what is granted, a link for what is not, "Take a permission back", and the guided Shizuku setup |
| DNS and names | the DNS monitor (see [section 8](#8-the-dns-monitor)) and reverse DNS: look up server names for connections the DNS monitor did not see |
| Event journal | which event sources the journal shows; logcat errors only, or warnings too; notification titles (off by default, they can be private) |
| About | version, licences, manual, source code, "What is new", support, and "Copy settings as text" for a bug report |

## 10. Widgets

Three home-screen widgets show live values: **digits** (1 to 6 values as numbers), **gauge** (one
value as an arc) and **graph** (one or two values as lines over 15 minutes, 1, 6 or 24 hours,
with the minimum and maximum). They use your phone's own font and your colours, not the
terminal look of the pages. A tap on a widget opens the page its first value belongs to.

**Widgets are off by default.** While they are off, a widget only says
`widgets are off · tap to switch on`. To switch them on, open Settings (gear icon) › Live widgets
and switch on "Live updates". The first time, SR Monitor shows the background consent (see
[section 12](#12-battery-use) for its cost). You accept or cancel. The consent is one for all
background features. SR Monitor asks it once, not once for each feature. The consent says:

- it runs in the background as a foreground service, with a silent notification;
- it reads the values that your widgets and notifications show every update interval while the
  screen is on, and once a minute while the screen is off;
- it keeps 24 hours of history on the phone only, and sends nothing;
- it uses some battery;
- you can switch it off at any time, in Settings or with "switch off" in the notification.

While only widgets are on, the service shows one small notification ("SR Monitor live widgets
are on"), because Android needs a visible notification for a background service. On Android 13
and newer, Android asks if SR Monitor may show notifications only when you switch on a
notification feature. After a restart of the phone or an update of the app, the background
features start again by themselves if they were on.

**Adding a widget.** Use the Add buttons in Settings › Live widgets, or add it from your
launcher's widget list (`SR Monitor digits`, `gauge`, `graph`). A new widget gets the default
values. Tap Edit to change it. The widget screen has a live preview and these settings:

| Setting | What it does |
|---|---|
| `[values]` | which values, in which order (`↑` moves one up). Digits up to 6, graph up to 2, gauge 1 |
| `background`, `text`, `accent` | colours: tap one of the palette (Konsole Breeze, black, white) or type a hex value |
| `transparency` | of the background, 0 to 100 % |
| `colour_by` | `state`: values and lines in green, orange or red with the same limits as the pages (where a value has them); `accent`: always the accent colour |
| `window` | graph only: 15m, 1h, 6h or 24h |
| `labels` | the names over the values |

To change a widget later, use your launcher's "reconfigure" (Android 12 and newer) or tap Edit in
Settings › Live widgets. To remove a widget, use your launcher.

**The values:**

| Name | Value | Needs |
|---|---|---|
| `bat`, `bat_temp` | battery level %, battery temperature | nothing |
| `bat_ma`, `bat_w` | battery current mA, battery power W (negative while discharging on most phones) | nothing |
| `mem`, `swap`, `storage` | memory, swap and internal storage used % | nothing |
| `clock` | average CPU clock, % of each core's maximum | nothing (`--` on phones that hide the clocks) |
| `net_down`, `net_up` | network speed | nothing |
| `wifi`, `cell` | Wi-Fi and mobile signal in dBm | nothing |
| `steps` | steps today | physical activity permission |
| `screen` | screen time today | usage access |
| `cpu`, `load1`, `temp_max` | CPU load %, load average, highest temperature | Shizuku, optional; `--` while it is not connected |

**Background activity.** This screen controls all background features together:

| Setting | What it does |
|---|---|
| Update interval | how often the background features update while the screen is on: 2, 5, 10 or 30 s. Shizuku values update every 5 s at most, `temp_max` every 10 s, storage and screen time every minute |
| Wake lock | off (default): while the phone sleeps deeply, nothing is read, and the graphs show that time as a gap. On: an alarm wakes the phone about once a minute (Android can allow it less often) for one sample of at most 10 s. For a full day's log or for debugging; it costs battery, and SR Monitor warns you before it goes on |
| Delete history | deletes the 24 hours of history. The graphs start empty |
| Withdraw consent | switches every background feature off, stops the service and shows the consent screen again at the next switch-on |

**History.** For each value in use, SR Monitor keeps one point a minute for 24 hours, and the
last 15 minutes in more detail in memory only. It is saved every 5 minutes and when the service
stops, in the app's own files (about 6 KB per value), and it is never backed up or sent.

## 11. Notifications

Two optional notifications show live values outside the app. Each one is off by default. Each
one has its own switch in Settings › Notifications. Both use the background service and the
one consent from [section 10](#10-widgets). On Android 13 and newer, Android asks if SR Monitor
may show notifications when you switch the first one on. If you refuse, the notification
features stay off.

**Status-bar value.** One live number as the icon in the status bar. Pull down the shade to see
its name and the update interval.

| Setting | What it does |
|---|---|
| Value | which number: battery level, battery temperature, memory used, swap, CPU clock, storage, CPU load or highest temperature. Other values do not fit the icon. CPU load and highest temperature need Shizuku |
| Invert when critical | at the critical level the number shows cut out of a filled square. A value with no critical level never inverts |
| Lock screen | Hide (default) keeps the notification off the lock screen. Show the number shows it, so anyone who sees your screen can read it |

The page shows a preview of the icon on a dark bar and a light bar. If the icon does not show,
open the help card "If the icon does not show" on that screen. It lists six checks. Some phones
hide silent notification icons by default.

**Permanent readout.** A silent notification with up to 6 values. The first 3 values show on the
collapsed line. The expanded notification shows one value on each line. A tap opens the page of
the first value.

**Lock-screen modes of the readout.** You choose one of three modes:

| Mode | What the lock screen shows |
|---|---|
| Hide (default) | nothing |
| Phone setting decides ("No values") | the text "Live readout is on" with no values. The values show only when the phone shows all notification content |
| Show values | the values |

Android's own setting for sensitive notifications can hide more than you choose here.

**Two notifications.** When both types are on, you see two notifications: the status-bar value
and the readout. When only widgets are on, you see the small service notification. Android
needs one notification for the service, so SR Monitor picks one of the notifications that show.

**Dismiss a notification to switch its feature off.** Android lets you swipe away these
notifications, also the ongoing ones (on Android 14 and newer). When you do, SR Monitor switches that feature off. It shows a message
the next time you open Settings. "Switch off" in the notification does the same. On the small
service notification, "switch off" switches every background feature off. To keep a notification
on, leave it in the shade.

"Android notification settings" on each screen opens the channel settings: Status-bar value,
Live readout and Background service. If you set the status-bar channel to None or Min in
Android, the icon is hidden. SR Monitor shows that state on the screen.

## 12. Battery use

SR Monitor samples only the page on screen, only while the app is open. With the app in the
background and all background features off it uses no CPU at all (measured: 0 CPU ticks in 30 s).
With a page open it used about 1 to 2 % of one core on the test emulator, Shizuku pages included.
GPS and Bluetooth scanning run only while their page is on screen. The DNS monitor and the
notification log, when you switch them on, keep working in the background; both only react to
events.

The background features (all off by default, see [section 10](#10-widgets) and
[section 11](#11-notifications)) run in the background while they are on. Measured on the test
emulator with 3 widgets (digits, gauge, 15-minute graph) and the launcher in front: about 0.7 % of
one CPU core at a 2 s interval (39 CPU ticks in 60 s; `top` showed 0.5 to 1 %), about 0.3 % at
5 s. With the screen off it reads once a minute and draws nothing: 4 CPU ticks in 120 s, `top`
0.0 %. A longer interval and fewer values cost less. The status-bar value and the readout
notification were not measured separately. The wake lock costs more, because the phone wakes up
once a minute. Settings › Background activity shows the advice for battery use and for phones
that stop background apps.

## 13. Privacy

No ads, no analytics, no tracking, no accounts. Everything is read on the phone and kept in memory
while the app runs; only your settings are stored, and, while background features are on, 24 hours of the
values (on the phone only, never backed up). Nothing is sent anywhere. The only network use
is the optional DNS monitor passing your apps' own lookups on to the DNS server your network
names, and optional reverse-DNS lookups of connection addresses, made by Shizuku's helper (or by
SR Monitor itself when Shizuku can't start the helper).
