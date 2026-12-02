# SysReadout Monitor — build brief

Read [`../CLAUDE.md`](../CLAUDE.md) first for the rules, the exact look, the environment and the
lessons already learned. This brief says **what** to build and in what order.

## 1. What and why

**SysReadout Monitor** (short: SRM) is a standalone Android app that shows everything the phone
reveals about itself: hardware, CPU, memory, power, network, apps, sensors, storage and a live
event journal. The data is grouped into **pages you swipe left and right between**, each drawn as a
KDE Konsole terminal session on Fedora.

It exists because the same data inside a launcher (SysReadout Launcher) runs whenever the home
screen is visible, which you see many times a day. A dedicated app only works while you are
looking at it, and only for the page on screen, so the full monitor costs almost nothing the rest
of the time.

It is a **fork and rework** of SysReadout Launcher (`/home/asni/projects/SysReadout`, public repo
`github.com/AndSni/SysReadout-Launcher`, forked from `main` at `f2fe298` or later). The data layer
comes across nearly unchanged; the launcher, its styling system and its home-screen features do not.

### Name and identity (confirm with the user before creating the repo)

| | |
|---|---|
| Store name | SysReadout Monitor |
| Icon label | SR Monitor (short, and distinct from the launcher's "SysReadout" when both are installed) |
| applicationId | `com.sysreadoutmonitor.app` (the user's `com.<name>.app` convention) |
| Code package | `com.asnidev.sysreadoutmonitor` |
| Repo | suggest `AndSni/SysReadout-Monitor`; the user creates it |

Checked on 2026-09-24: "sysreadoutmonitor" appears in no F-Droid or IzzyOnDroid app name, no Google
Play search result, no GitHub repo; `sysreadoutmonitor.com`/`.app` are unregistered;
`com.sysreadoutmonitor.app` is unused on Google Play and F-Droid. "SysReadout" itself was screened
the same way for the launcher. Re-check just before publishing.

## 2. The fork: keep, rework, drop

Copy the launcher's working tree into this folder **without** its `.git`, `build/`, `.gradle/`,
`.kotlin/`, `local.properties`, keystore or `keystore.properties`. Start a fresh git repository.
Credit the upstream in the README ("forked from SysReadout Launcher"). Licence stays GPL-3.0-only.
Rename the package and every user-visible "SysReadout Launcher" string.

**Keep (the data layer), with light edits:**

| File (under `app/src/main/java/com/asnidev/sysreadout/`) | What it gives you |
|---|---|
| `log/ProbeReader.kt`, `log/ProbeCatalog.kt` | 52 status rows (`cpu`, `mem`, `bat`, `wifi`, `gnss`…), each tagged with the access it needs (`Access`: NONE, USAGE, SHIZUKU, NOTIFICATIONS, LOCATION, PHONE, BLUETOOTH, ACTIVITY) |
| `log/SensorWatch.kt`, `LocationWatch.kt`, `StepWatch.kt`, `BtWatch.kt`, `PhoneWatch.kt` | listeners that run only while needed |
| `log/DeviceInfo.kt` (`SystemProps`, `GpuInfo`), `log/Sun.kt` | build properties, GPU, sunrise/sunset |
| `monitor/Parsers.kt` | parsers for `top`, `/proc/net/*`, `pm list`, thermal, wake locks, media sessions, logcat, `/proc/stat`, batterystats (all unit-tested) |
| `monitor/ShizukuBridge.kt`, `ShellService.kt`, `aidl/…/IShellService.aidl` | shell-level access through Shizuku |
| `monitor/UsageSource.kt` | usage access: events, screen time, traffic, today's screen-on and unlocks, data this month |
| `monitor/Dns.kt`, `DnsVpnService.kt` | the optional DNS monitor (app → hostname) |
| `monitor/NotifListener.kt` | notification log |
| `data/MonitorPrefs.kt`, `data/SettingsStore.kt` | settings storage (trim the fields that only make sense in a launcher) |
| tests: `monitor/ParsersTest.kt`, `log/SunTest.kt` | keep and keep green |

**Rework:**

- `log/LogEngine.kt` → split into **one sampler per page** behind a small interface
  (`suspend fun sample(): PageContent`). A coordinator runs only the *visible* page's sampler, only
  while the activity is started (`repeatOnLifecycle(STARTED)`). The journal page collects events
  from the event sources (usage events, DNS log, notification log, logcat, system changes) and
  backfills on open, as the engine does now. Keep the engine's labelling helpers (`pkgLabel`,
  `procLabel`, `uidLabel`, `shortPkg`) and its threading rule (one serial dispatcher, no locks).
- `MainActivity.kt`, `LauncherViewModel.kt` → a normal app activity (no HOME intent filter,
  `singleTop`), a `MonitorViewModel` holding each page's state.
- `ui/settings/*` → Android-native settings screens in `SettingsActivity`, opened by a gear icon on the tab strip (see section 14). The first plan was a `conf` page inside the pager. 0.2.0 removed it.

**Drop:** everything that exists because it's a launcher or because of the launcher's styling:
`apps/AppRepository.kt` (use `PackageManager` directly), `ui/HomeScreen.kt`, `ui/Drawer.kt`,
`ui/EntryChip.kt`, `ui/Dialogs.kt`, `ui/LogBackdrop.kt`, `ui/Crt.kt`, `ui/Fonts.kt` (font import),
`ui/Styled.kt`, `data/Theme.kt` (presets), `log/BannerText.kt`, `log/Feed.kt` and its test,
`system/LockScreen.kt`, `system/LockService.kt` and its accessibility XML, `system/SystemActions.kt`
(keep only what the settings screens need), the settings pages for appearance, CRT, lock screen, drawer,
gestures and hidden apps, the Haze dependency and the bundled fonts other than Hack. Manifest: drop
the HOME/DEFAULT categories, `EXPAND_STATUS_BAR`, `REQUEST_DELETE_PACKAGES`, `SET_ALARM`,
`SET_WALLPAPER` and the accessibility service. Keep every other permission; each is still asked
for only when the page or row that needs it is used.

## 3. The screen

```
┌─────────────────────────────────────────────┐
│ sys │ cpu │ mem │ power │ net │ apps │ …    │  ← tab strip, like Konsole's tabs
├─────────────────────────────────────────────┤
│ [user@xperia-10-iv ~]$ free -h              │  ← prompt + the page's "command"
│ mem    3.1G / 7.6G avail   59% used         │
│        [||||||||||||||||||       ] 59%      │  ← htop-style ASCII meter, coloured by threshold
│ swap   0.6G / 1.8G used   33%               │
│ # detail                                    │  ← section comment, dim
│ cached 992M  active 1.1G  dirty 12M  …      │
│ # top by memory                             │
│   PID   RES  PROCESS                        │  ← table header, bold
│   552  341M  system_server                  │
│ …                                           │
│ [user@xperia-10-iv ~]$ █                    │  ← blinking block cursor
└─────────────────────────────────────────────┘
```

- **Pages:** a Compose `HorizontalPager`. Swipe left/right, or tap a tab. The tab strip looks like
  Konsole's (active tab on `#31363B`, others on the background, text in the foreground colour, a
  thin separator). It remembers the last page.
- **Each page** is one vertically scrollable `LazyColumn` of terminal lines, so nothing is ever cut
  off. It starts with the prompt and a command that fits the page, and ends with a prompt and a
  blinking block cursor (blinks only while visible).
- **Lines** are lists of coloured spans (`AnnotatedString`), monospaced Hack, one line each, no
  wrapping. Keys in a left column, as in the launcher's rows. Tables use fixed-width columns with a
  bold header line.
  *As built:* samplers emit `term.Line`s (spans with a `Tone`); `term.Wrap` splits each to the
  screen's column count before display, continuing at a hanging indent (value column for rows,
  last column for tables), preferring field breaks (two spaces). Each on-screen row is one
  unwrapped `BasicText`, and nothing is cut off at any text size. The key column is 8 wide
  (`compass` + a space; the launcher's 6 glued `compass` to its value). Meters stretch to the
  remaining width, htop-style with the label inside. Tabs use the system UI font, like Konsole's.
- **Text size:** pinch to zoom, 8–20 sp, remembered.
- **Missing access:** a page or row that needs something shows a cyan, tappable line such as
  `! needs shizuku, tap to set up` or `! needs location permission, tap to allow`, which runs the
  same grant flow as the launcher (runtime permission request, usage-access settings,
  notification-listener settings, Shizuku permission, VPN consent).
- **Pause:** a tap on the prompt line pauses and resumes sampling for that page (the cursor stops
  blinking while paused).

## 4. Pages

Every launcher row, table and event type must appear on one of these pages. The "command" is
flavour text for the prompt line.

| # | Tab | Prompt command | Contents |
|---|---|---|---|
| 1 | `sys` | `fastfetch` | device, maker, model, codename; Android version, API, security patch; kernel; build props (A/B slot, verified boot, bootloader lock, treble, first API, build type); SoC and ABI; GPU, GLES and Vulkan; display (resolution, refresh rate, density, brightness); uptime and awake %; boot count; time zone and unix epoch; installed/launchable app counts. Rows: `dev` `os` `kern` `props` `soc` `gpu` `disp` `up` `boot` `time` `apps` |
| 2 | `cpu` | `top` | online cores, clock range and governor (`cpu`); a meter per core (`cores`, Shizuku) with its current clock; load average (`load`, Shizuku); thermal status and headroom (`therm`); every temperature sensor (`temps`, Shizuku); processes sorted by CPU (table, Shizuku); SysReadout Monitor's own process (`self`) |
| 3 | `mem` | `free -h` | RAM with a meter and the low-memory flag (`mem`); swap/zram (`swap`); detail (`vm`); processes sorted by memory (table, Shizuku) |
| 4 | `power` | `upower -d` | battery level with a meter, status, temperature, health (`bat`); voltage, current, watts, source (`pwr`); charge counter, estimated capacity, cycles, time to full (`chg`); saver, doze, do-not-disturb, ringer (`mode`); battery drain per app since the last charge (table, Shizuku); wake locks (table, Shizuku) |
| 5 | `net` | `ip addr; ss -tunp` | connection type and throughput (`net`); Wi-Fi signal, speed, band (`wifi`); SSID, BSSID, channel, standard (`ssid`, location); nearby networks (`aps`, location); IP and gateway (`ip`); mobile operator and signal (`cell`), signal quality (`rf`), 5G/LTE-CA and bandwidths (`link`, phone), serving cell (`tower`, location); traffic since boot (`data`) and this month (`month`, usage); traffic per app today (table, usage); open connections per app with host names (table, Shizuku; host names from the DNS monitor, else reverse DNS); recent DNS lookups per app (table, DNS monitor) |
| 6 | `apps` | `dumpsys usagestats` | screen-on time and unlocks today (`today`); notifications showing now and received today (`ntf`, notification access); screen time per app (table, usage); notifications per app today (table, notification access); currently running foreground services (from usage events) |
| 7 | `sensors` | `sensors` | ambient light, pressure, altitude, temperature, humidity (`env`); compass (`compass`); GPS fix (`gps`) and satellites per constellation (`gnss`), plus a per-satellite table (constellation, ID, C/N0, used) from `GnssStatus`; sunrise and sunset (`sun`); moon phase (`moon`); steps (`steps`); radios (`radio`: airplane, Bluetooth, NFC, location); connected Bluetooth devices and their battery (`bt`); audio volumes and output (`audio`); now playing (`media`, Shizuku); next alarm (`alarm`); debug state (`debug`: developer options, adb, wireless adb, USB) |
| 8 | `storage` | `df -h` | internal storage with a meter (`fs`); removable volumes (`sd`); **new:** app sizes (app, data, cache) for the largest apps via `StorageStatsManager` (usage access) |
| 5b | `scan` | `nmcli device wifi list; bluetoothctl scan on` | *Added 2026-09-25 at the user's request.* Every Wi-Fi access point (in-use `*`, dBm, % on nmcli's scale, ±dB spread and how many recent scans saw it, bars, band, channel, SSID) to find the best network, and every Bluetooth device (paired ones even when silent, then nearby named/unnamed) with dBm, %, a stronger/weaker arrow and bars, to find a lost device such as a watch. Tap a device to track it: full-width meter on top; if it's connected to the phone (and so not advertising) its signal is read over the link with GATT `readRemoteRssi`. Scans only while visible (BLE low-latency scan; Wi-Fi every 30 s, Android's limit). Needs location (Wi-Fi) and nearby devices (Bluetooth) |
| 9 | `journal` | `journalctl -f` | the launcher's event stream: `net power bat therm mem pkg` (system), `fg svc scrn lock` (usage), `proc conn logE logW` (Shizuku), `dns` (DNS monitor), `ntf` (notifications). Newest at the bottom, auto-scrolls while at the bottom, timestamps on (dim), keys coloured by source |
| 9b | `shell` | *(the tab takes input)* | *Added 2026-09-25 at the user's request.* A line-based shell: type a command, see its output. Runs `sh -c` in its own process group (`setsid`), as the shell user through Shizuku (the access adb has) or else as the app's own user; the prompt shows which (`[shell@…]$` / `[u0_a195@…]$`). `cd` carries over (the wrapper reports `pwd`), variables don't; no tty, so full-screen programs don't work; stdin is closed. `^C` sends SIGINT to the group, SIGKILL 0.7 s later. Keys row: `^C ↑ ↓ clear`; history with ↑/↓. A running command is stopped when the app leaves the screen. The only page with a cursor (the text field's caret) |
| 10 | *(no page)* | Settings (gear icon) | **Removed in 0.2.0.** The first brief had a `conf` page here. Settings are now Android-native screens, opened by the gear icon on the tab strip: pages and display (refresh 1/2/5/10 s, shell-based tables at least 5 s, which pages show and their order); live widgets; notifications (status-bar value, permanent readout); background activity and consent; permissions and Shizuku (grant actions, guided Shizuku setup); DNS and names (DNS monitor with its consent and caveats, reverse DNS); event journal (sources, logcat level, notification titles); about (version, licences) |

GPS and satellites switch the GPS on, so they run only while the `sensors` page is visible. Say so
on the page in a dim comment line.

## 5. Battery and performance targets

- **Nothing runs while the app isn't visible**, except the optional DNS monitor and the notification
  listener, which are event-driven and cheap (the same as in the launcher), and the optional live
  widgets (issue #1, 0.2.0, plan `docs/plans/widgets.md`).
- **Background features: the one exception, by the owner's decision (2026-12-01).** Live widgets,
  the status-bar value and the permanent readout are each off by default. Only after the user
  accepts the one background consent (Settings › Live widgets, Notifications or Background
  activity) does a foreground service (type `specialUse`, silent notification with "switch off")
  run: it reads the metrics the widgets and the notifications use every 2/5/10/30 s (default 2 s) while the screen is on, draws nothing and
  samples once a minute while it is off, keeps 24 h of history on the phone (`files/history/`,
  excluded from backups), and takes no wake lock unless the user switches the wake lock on. Boot
  and package-replaced receivers start it only while a background feature is on. Widgets use the phone's font
  and the user's colours; the app pages keep the Konsole style.
- **Widget cost, measured 2026-12-01 on `sharpright_avd` (Android 14)** with 3 widgets (digits,
  gauge, 15-minute graph), launcher in front, `/proc/<pid>/stat` ticks and
  `top -b -n 5 -d 2 -p <pid> -o PID,%CPU,RES,NAME -q`: 2 s interval 0.65 % of one core (39 ticks
  in 60 s, top 0.5-1.0 %); 5 s interval 0.28 % (17 ticks in 60 s); screen off 0.03 % (4 ticks in
  120 s, top 0.0 %). Target was under 1 % at 5 s. Not yet measured on the phone, and not with
  `dumpsys batterystats`.
- **Only the visible page samples.** Switching pages stops the old page's sources (sensors, GPS,
  telephony callbacks, Shizuku commands) and starts the new one's.
- **Targets, measured with `top -p` on the emulator:** under 3 % of one core on pages without shell
  commands, under 8 % on the `cpu`/`mem`/`power`/`net` pages with Shizuku, 0 % with another app in
  front. The launcher measured about 2 % idle and 5 % with every Shizuku table on.
- The cursor blink and meters must not cause continuous recomposition of the whole page: blink only
  the cursor span.

## 6. Milestones

Commit at the end of each milestone with the checks green.

1. **Fork and strip.** Copy, rename (package, app ID, strings), remove everything in the Drop list,
   fresh git repo with the local identity from `CLAUDE.md`. Builds, lint clean, kept tests pass. The
   app opens to a placeholder.
2. **Terminal shell.** Pager, tab strip, Hack font, Breeze colours, prompt and cursor, span-based
   lines, tables, meters, pinch zoom, the `Thresholds` object with tests, and the debug-only
   `--es page <tab>` extra.
3. **Pages 1–4** (`sys`, `cpu`, `mem`, `power`) with per-page samplers and lifecycle handling.
   Screenshot each page on the emulator with the debug extras (never by tapping).
4. **Pages 5–8** (`net`, `apps`, `sensors`, `storage`), including the per-satellite table and the
   app-size table.
5. **Journal page and settings screens** (first built as a `conf` page, replaced in 0.2.0), all access and grant flows, persisted settings.
6. **Verification:** battery measurements against the targets, every page checked with the needed
   permissions granted on the emulator (then revoked), no row cut off at 20 sp.
7. **Release** (ask the user for the repo and the go-ahead first): README, `docs/MANUAL.md`,
   fastlane metadata with screenshots, `.fdroid.yml`, workflows, new signing key, CI secrets,
   v0.1.0 tag, then the full verification list in `CLAUDE.md` (Binaries URL, certificate,
   signing blocks, reproducibility).

## 7. Done means

- Every datum the launcher can show appears on some page; nothing is cut off at any text size.
- Swiping between all pages is smooth; each page scrolls vertically.
- Colours follow the table in `CLAUDE.md`; thresholds are unit-tested.
- No permission is requested before the user opens the thing that needs it.
- 0 % CPU in the background; the targets above are met and the numbers are reported.
- `./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest` is green, and the CI release
  build is byte-identical to a local build.
- The user has installed it on the phone and confirmed the pages look right.

## 8. As built (decisions made while building)

- **Wrapping, not cutting.** See §3: lines wrap to the screen's columns at a hanging indent.
- **Access lines** say what is missing and what a tap does: `! needs shizuku, tap to set up`
  (opens the Shizuku app), `… tap to install it`, `… permission, tap to allow`, `! needs usage
  access, tap to grant`. A runtime permission Android no longer offers (refused twice) opens the
  app's settings instead. `! needs the dns monitor, tap to set it up` opens Settings › DNS and names, where the caveats
  are.
- **Journal:** the first visit backfills the last hour of usage events, everything the DNS and
  notification logs hold, and the last 20 logcat lines; later visits catch up from where they left
  off. Network/power/thermal/memory changes and installs that happened while away are reported
  on return. Process and connection events need a baseline, so they only appear while the page is
  open. 500 entries kept. Each source can be switched off in Settings › Event journal.
- **Extras beyond the launcher:** nearby Wi-Fi networks as a table, per-satellite table, running
  foreground services, a `df` table (read-only system images dimmed rather than flagged as full),
  app sizes, the monitor's own CPU use in `self`.
- **Background work** that takes seconds (reverse DNS, sizing every app) runs on the samplers'
  serial dispatcher in `Env.scope`, is cancelled when its page leaves the screen, and pokes the
  coordinator when done.
- **No closing prompt** (user request, 2026-09-25): monitor pages end with their last row; a
  trailing prompt with a blinking cursor looked like it was waiting for input. Only the shell tab
  has a cursor. A paused page still ends with `^Z` / `[1]+ Stopped`.
- **Long press copies** (user request): a long press on any row copies its whole logical line
  (however it wrapped; meters as drawn) with a haptic tick and a 0.6 s highlight; Android 12 and
  older also get a "copied" toast. Taps on links and scrolling are unaffected.
- **Debug extras:** `--es run "<cmd>"` types into the shell, `--ez interrupt true` is ^C;
  `--es page <tab>` (`--es anchor <name>` scrolls the page to that line),
  `--ef textsp <sp>` (not saved), `--es track <bt address>`.
- **Opens on sys** (user request, 2026-09-25): the app starts on `sys` every time; the setting
  "Open on the last page" (Settings › Pages and display) brings back the brief's "remembers the last page".
- **Banner** (user request): `SYSTEM READOUT MONITOR` / `- ASNIDEV INC 2026-<year> -`, centred
  in the fastfetch-logo colour at the top of `sys`; the setting "Banner on the sys page" switches it off.
- **Shizuku is optional** (user request): every page is useful without it. Without Shizuku the
  cores show clock meters (current/max, readable by apps) instead of load, and now playing comes
  from media sessions through notification access. Settings › Permissions and Shizuku has a Shizuku screen with status and
  linked steps (install, start, allow); a page's `! needs shizuku (optional), tap to set it
  up` jumps there, `shizuku isn't running, tap to start it` opens Shizuku, `needs shizuku
  permission` asks for it. The app must survive Shizuku dying at any time: see CLAUDE.md.

## 9. Verification (milestone 6, 2026-09-25, emulator `sharpright_avd`, Android 14)

- **CPU** (release build, `top -b -n 6 -d 2` on the app and its Shizuku service, first sample
  dropped): 1.6–1.7 % of one core with any page visible, Shizuku pages included; 0 in the
  background (0 CPU ticks in 30 s, twice, after the cursor blink was tied to the lifecycle; before
  that fix it was 0.1–1.0 % with one 4.9 % outlier).
- **20 sp:** every page screenshotted; long rows, table cells and prompts wrap, nothing is cut.
- **Permissions:** every page checked with location, phone, bluetooth, nearby devices, activity,
  usage access, notification access and Shizuku granted over adb, then all revoked.
- **Shizuku dying:** `shizuku_server` killed 5 times mid-sampling, cold start while stopped, only the
  app's shell service killed: no crash, reconnects ~2 s after Shizuku is back.
- **DNS monitor:** started as in CLAUDE.md; lookups from `ping` (root) and Chrome appeared per app
  on net and in the journal; stopped cleanly (`tun0` gone).
- **After removing the closing prompt** (no cursor blinking): 1.1 % (sys), 1.2 % (cpu, shell)
  with the page visible, 0.1–0.2 % in the background (`top`'s floor).
- **Shell tab:** as shell through Shizuku and as the app user; `cd` carries over; `^C` removes a
  running `logcat` within ~1.5 s, leaving the app within ~2.5 s.
- **Still open:** the user's check on their phone (debug build installed 2026-09-25) and taps,
  which only the user tests.

## 10. Release 0.1.0 (milestone 7, 2026-09-25)

- Repo: https://github.com/AndSni/SysReadout-Monitor (public). The phone's adb serial was removed
  from the whole history before the first push (kept in `.claude/local.md`, gitignored).
- Signing key: `sysreadoutmonitor-release.jks` + `keystore.properties` in the repo root (gitignored),
  alias `sysreadoutmonitor`, RSA 4096, valid to 2054; certificate SHA-256
  `3b69c2d7c54417c453b4c676f23e36119374a68e1109c323a0c251581c6005dc`. The same values are in the
  repo's Actions secrets. **Back both files up**: without them no update can ever install over
  this one.
- `v0.1.0` tag on `2c253e5`; `.fdroid.yml` pins that commit, linted with fdroidserver 2.4.5
  (`rewritemeta` formatting, categories Battery / Network Analyzer / System).
- Verified: the `Binaries` URL downloads, its certificate matches `AllowedAPKSigningKeys`, the APK
  Signing Block holds only v2 (`0x7109871a`) and padding (`0x42726577`), and CI's JDK 17 build is
  byte-identical to a local JDK 21 build of the tag (whole-file SHA-256 `306390ef…d8db77`).
- Installed on the user's phone (user 0) from the published APK after removing the debug build.
- Not done: the fdroiddata merge request (read its MR template first, see CLAUDE.md).

## 11. 0.1.1 (2026-09-28)

- Fix: power and net showed `srm: … SecurityException` on the user's phone (work-profile uids).
- Ported from the launcher: Shizuku bridge with time-limited calls, backoff, protocol check and
  Sui; `ShellExec` (null on failure, capped output, separate thread pools); bounded DNS monitor
  that takes itself down if its loop ends; settings corruption handler; sticky µA detection;
  PhoneWatch executor leak; approximate location for sunrise; fewer step-counter writes;
  `CHANGE_WIFI_STATE` (without it `startScan()` did nothing); unsigned release without a keystore
  and no VCS info in the APK (F-Droid); `.claude/` no longer tracked; DNS fallback disclosed.
- Power page (user request: "as much battery data as possible"): average current, energy left,
  charger (type, max V/A/W, invalid charger), cell (technology, low, present), and with Shizuku the
  "since last charge" block from `dumpsys batterystats` (drain per hour, screen on/off, doze,
  rated/estimated/learned capacity, time left) and use per part from `--usage`. Kernel
  `power_supply` files are not readable on the user's phone, even as shell.
- Scan page (user request): each access point / device as a metrics line with its name on the next
  line; the tracked device on top of the page.
- Settings › Shizuku, step 4 ("Usage and notification access through Shizuku"): one tap grants usage and notification access through Shizuku.

## 12. 0.1.2 (2026-09-28)

- sys page in sections (device, android, kernel and firmware, runtime and apps, time) with the
  software detail the user asked for: build number/type/keys, incremental, build date,
  fingerprint, security + vendor patch with age (`Thresholds.patchAge`: warn > 90 days, crit >
  180), Play system update (module metadata), shipped-with Android, VNDK, min target SDK,
  encryption/verified boot/verity/SELinux (Shizuku `getenforce`) coloured, time zone + tzdata +
  locale, kernel build from `/proc/version` (Android 14 denies it to apps; read through Shizuku),
  bootloader, baseband, WebView/Play services/Play Store versions, ART, SDK extensions, ABIs and
  page size. Helpers in `page/Software.kt`, tested.

## 13. 0.1.3 (2026-10-01)

Brought in line with SysReadout Launcher 0.2.3 and its F-Droid review (MR !50444):

- Icon: the launcher's "6f" CRT tube (four bowed edge arcs, tangent corners, aspect 1.25) with
  "SM" drawn from VT323's glyphs, in Breeze intense blue `#3DAEE9` on `#232627`. "SM" over
  "SRm": two glyphs at the launcher's size and place, and a lowercase m is mush at 48 px.
  Checked against 4,097 F-Droid and ~600 Play icons (closest 0.37 F-Droid, 0.42 Play; nothing
  under 0.30). Monochrome uses the same drawable.
- No EmojiCompat: `InitializationProvider` merge with `EmojiCompatInitializer` removed. On a
  fresh API 37 AVD, 0.1.2 made Play services fetch "Noto Color Emoji Compat" (3.0 MB on our
  uid); 0.1.3 makes no font query and no traffic.
- DNS monitor: no 9.9.9.9 / 1.1.1.1 fallback; only the network's own servers.
- R8 (`-dontobfuscate`, keep rule for `ShellService`'s constructor, which Shizuku calls by
  reflection), shrinkResources: release APK 7.6 → 1.7 MB.
- Ported launcher fixes: NotifListener survives an unreadable extras bundle; a missing VPN
  consent screen doesn't crash; logcat stack-trace continuation lines dropped, a repeated error
  shown at most once a minute (`Parsers.isStackTraceLine`, tested). Shizuku API credited as MIT.
- Found in testing: a display-size change (handled in-process, `configChanges` density) left the
  column count stale, so lines ran off the right edge; `charWidth` is now keyed on the measurer.
- Tested on throwaway AVDs (API 37 and 34, deleted afterwards): fresh install with no traffic,
  process death, landscape, font 1.3 + density 560/300, forced RTL, 2 × 15k monkey events
  (0 crashes, 0 ANRs; one Pixel Launcher crash outside the app), 0 CPU ticks hidden; R8 release
  with Shizuku (helper starts as shell, exec/readFile), and an R8-minified debug build through
  every page, the shell tab (`id` as uid 2000, ^C) and reverse DNS. New screenshots from the
  API 34 one (demo-mode status bar, device name "Pixel 7").

## 14. 0.2.0 decisions (2026-12, branch `feature/widgets`)

Plan: `docs/plans/settings-impl.md`, design: `docs/plans/settings-ux.md`.

- **The `conf` page is gone.** Settings are Android-native screens in `SettingsActivity`. A gear
  icon at the end of the tab strip opens them. There are 11 page tabs (all except `conf`).
- **One consent for all background features.** Live widgets, the status-bar value and the
  permanent readout are each opt-in, and all use the one background service. The user accepts
  the consent once. "Withdraw consent" switches everything off.
- **Two notification types.** The status-bar value is one number as a status-bar icon (eligible
  values: battery, battery temperature, memory, swap, CPU clock, storage, CPU load, highest
  temperature; the icon can invert at the critical level). The permanent readout shows up to 6
  values. With both on, two notifications show. With only widgets on, one small service
  notification shows (its channel is LOW, because Android raises a MIN channel of a foreground
  service to LOW).
- **Lock-screen modes.** The status-bar value: Hide or Show the number. The readout: Hide, Phone
  setting decides (no values in the public version), or Show values. Default is Hide.
- **Dismiss means off.** When the user swipes a notification away, its feature switches off, and
  Settings shows a message once. A swipe of the small service notification does nothing.
- **Fixed choices.** The widget colour palette is Konsole Breeze. The wake lock is off by
  default. The update interval is 2, 5, 10 or 30 s. Shizuku stays optional.
- **Debug extras** for the new features are in `CLAUDE.md`.
