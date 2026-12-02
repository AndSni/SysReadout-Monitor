# Plan: live home-screen widgets (issue #1)

Source: [issue #1](https://github.com/AndSni/SysReadout-Monitor/issues/1) and the decisions of the
owner on 2026-12-01.

## 1. Decisions of the owner

- Widgets are **off by default**. The user switches them on in settings (`conf` page).
- When the user switches them on, the app shows a **disclaimer**. The user must accept it. It says
  that the app then runs in the background and uses battery.
- Widgets are **live**. They update all the time while they are on.
- A widget shows data as **digits, graphs or gauges**.
- The user can change **colours and transparency** for each widget.
- Widgets use the **phone's default UI font**, not Hack.
- Use case: the user tracks a value for a full day. Thus the widgets keep a **history**.

These decisions are an exception to two project rules, for widgets only:

- "Nothing runs while the app isn't visible" (BRIEF section 5). The exception applies only after
  the user accepts the disclaimer.
- "One style, Konsole defaults, text not icons" (CLAUDE.md). The app pages do not change.

## 2. Design

### 2.1 Opt-in and the disclaimer

- `conf` page: new section `[widgets]` with `enabled = no`, `interval`, `wake_lock = no`,
  `notify`, and a list of the placed widgets (each line opens its settings).
- Tap `enabled` -> a terminal-style dialog with the disclaimer text:
  - the app runs a foreground service with a permanent, silent notification;
  - it reads the chosen values every few seconds while the screen is on, and every minute while
    the screen is off;
  - it keeps 24 hours of history on the phone only, and sends nothing;
  - it uses some battery (the measured number goes here);
  - the user can switch it off at any time in `conf` or from the notification.
- Accept -> ask for `POST_NOTIFICATIONS` (API 33+), then start the service.
- Switch off -> stop the service, delete nothing, and show "widgets are off · tap to switch on"
  on each widget.
- A widget that the user places while widgets are off shows the same text. A tap opens `conf`
  at `[widgets]`.

### 2.2 The service (`WidgetService`)

- Foreground service, type `specialUse` (subtype "live system monitor widgets"). The `dataSync`
  type has a 6-hour limit on API 35+, thus do not use it.
- Notification: channel "Live widgets", importance LOW, no sound. Text: a one-line summary, for
  example `cpu 1.8 GHz · mem 61% · bat 74% 31.2°C`. Action: "Switch off". This also answers the
  "no notify" part of the issue.
- Starts from:
  - `conf`, while the app is visible;
  - `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`, only if `enabled` is on (`specialUse` is not in
    the Android 15 list of types that boot receivers cannot start).
- Stops when `enabled` is off. It also runs with no widget placed: then only the notification
  summary updates (the "notify" feature of the issue). The summary metrics are chosen in
  `[widgets]` (`notify = bat,mem,clock` by default).
- Screen on: read the metrics that the placed widgets use, every `interval` (2 / 5 / 10 / 30 s,
  default 2 s), and update the widgets.
- Screen off: do not update the widgets. Record history every 60 s.
- `wake_lock` (off by default): when off, the service takes no wake lock. When the phone sleeps
  deeply, no samples come, and the graph shows this time as a gap. When on (for debugging or
  full logging), an alarm (`setExactAndAllowWhileIdle` if exact alarms are allowed, else
  `setAndAllowWhileIdle`; request no exact-alarm permission) wakes the service each minute, and
  it takes a short partial wake lock (timeout 10 s) for one sample. Add `WAKE_LOCK`. Switching it
  on shows a second, short warning about the battery cost.
- Reads only the metrics that a widget or the notification uses.

### 2.3 Metrics (phase 1: no Shizuku)

New `widget/Metric.kt`: id, label, unit, range for gauges, threshold function (from `Thresholds`),
needed `Access`, and `read(): Double?`. Reuse `ProbeReader` functions.

| id | Value | Access |
|---|---|---|
| `bat` | battery level % | none |
| `bat_temp` | battery temperature °C | none |
| `bat_ma` | battery current mA | none |
| `bat_w` | battery power W | none |
| `mem` | memory used % | none |
| `swap` | swap used % | none |
| `clock` | average CPU clock, % of maximum | none |
| `storage` | internal storage used % | none |
| `net_down`, `net_up` | network speed B/s (`TrafficStats`) | none |
| `wifi` | Wi-Fi signal dBm | none |
| `cell` | mobile signal dBm | phone |
| `steps` | steps today | activity |
| `screen` | screen time today, minutes | usage |

Shizuku metrics (optional): used only when Shizuku is connected and the app has access. Shizuku
is never required. Without it, these metrics show "needs shizuku" in the configure activity and
`--` on the widget.

| id | Value | Source |
|---|---|---|
| `cpu` | CPU load % | `/proc/stat` through `ShizukuBridge.readFile` (`Parsers.cpuTicks`) |
| `load1` | load average (1 min) | `/proc/loadavg` |
| `temp_max` | highest temperature °C | `dumpsys thermalservice` (existing parser in `Parsers.kt`) |

Shizuku metrics are read at most every `MonitorPrefs.SHELL_MIN_SEC` (5 s), `temp_max` at most
every 10 s. This needs one `ShizukuBridge` for the process: move it out of `MonitorViewModel`
into a process-wide holder (new `SrmApp : Application`), which the activity and the service
share. Keep every guard of `ShizukuBridge` (Shizuku can stop at any time).

### 2.4 History (`widget/History.kt`)

- Per metric: a ring of 1440 points (24 h at 1 min). Each point is a float; NaN marks a gap.
- Also a short ring in memory: the last 15 min at the screen-on interval, for short graphs.
- Saved to `filesDir/history/<metric>.bin` every 5 min and when the service stops. Read again
  when the service starts. Size: about 6 KB per metric.
- No database. No data leaves the phone. Excluded from backup (`allowBackup` rules).

### 2.5 Widget kinds

Three `AppWidgetProvider` classes. All can be resized.

1. **Digits:** 1 to 6 metrics, each as a label and a value with unit, in a grid.
2. **Gauge:** 1 metric as an arc with the value in the centre.
3. **Graph:** 1 or 2 metrics as lines over a time window (15 min, 1 h, 6 h, 24 h), with min,
   max and current value.

Tap on a widget: opens the app at the related page (`power`, `mem`, `cpu`, `net`, `storage`).

### 2.6 Drawing

- Plain `RemoteViews`. Do not add `androidx.glance`: it adds a dependency, and its recomposition
  costs more at a 5 s update rate.
- Digits: `TextView`s with the default font (`Typeface.DEFAULT`, which follows the phone font).
- Gauges and graphs: draw with `Canvas` to a `Bitmap` at the widget size (from
  `AppWidgetManager.getAppWidgetOptions`), in `ImageView`. Text in the bitmap uses
  `Typeface.DEFAULT`. Keep the bitmaps small: the system limits the bitmap memory of each
  widget.
- Use `partiallyUpdateAppWidget` for each update.

### 2.7 Customization (for each widget)

- Configure activity (`android:configure`), opened when the user places the widget. On API 31+
  `widgetFeatures="reconfigurable"` lets the launcher open it again. On older Android versions,
  the `[widgets]` list in `conf` opens it.
- Settings:
  - metrics (and their order);
  - background colour and transparency (0 to 100 %);
  - text colour;
  - accent colour, or "colour by state" (green / yellow / red from `Thresholds`);
  - graph window;
  - show labels on or off.
- The activity uses the terminal style of the app (same as `conf`). Colours: the Breeze palette
  plus black and white, and a hex field.
- Stored per `appWidgetId` in a new `WidgetPrefs` (JSON, in `SettingsStore`). Deleted in
  `onDeleted`.

## 3. Battery target

Measure with `top -b -n 5 -d 2 -p <pid>` and with `dumpsys batterystats`:

- screen on, launcher in front, 3 widgets, 5 s interval: under 1 % of one core on average;
- screen off: no CPU between the 60 s samples.

Write the measured numbers in the disclaimer, the MANUAL and the BRIEF.

## 4. Files

Read first:

- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/asnidev/sysreadoutmonitor/log/ProbeReader.kt`, `log/ProbeCatalog.kt`
- `.../term/Thresholds.kt`, `.../ui/Breeze.kt`
- `.../data/MonitorPrefs.kt`, `.../data/SettingsStore.kt`
- `.../page/Conf.kt`, `.../page/ConfSampler.kt`
- `.../MainActivity.kt` (page extras, permission requests), `.../MonitorViewModel.kt`
- `.../page/PowerSampler.kt`, `.../page/NetSampler.kt` (current, watts, traffic)

Change:

- `AndroidManifest.xml`: permissions `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`; the service with its
  `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`; three widget receivers; the boot receiver; the configure
  activity.
- `data/MonitorPrefs.kt`: `widgetsEnabled`, `widgetsAccepted`, `widgetIntervalSec`.
- `page/Conf.kt`, `page/ConfSampler.kt`: the `[widgets]` section and the disclaimer.
- `MainActivity.kt`: the disclaimer dialog, the notification permission, the page from a widget
  tap.
- `res/xml/`: three `appwidget-provider` files; backup rules exclude `history/`.
- `res/layout/`: widget layouts.
- `docs/MANUAL.md`, `README.md` (permissions table), `docs/BRIEF.md` section 5, `CLAUDE.md`
  (the widget exception), `metadata/en-US/` (description, changelog).

New (package `widget/`):

- `../SrmApp.kt` (process-wide `ShizukuBridge`; register in the manifest)
- `Metric.kt`, `MetricReader.kt` (reads the metrics, without the `Coordinator`)
- `History.kt`
- `WidgetPrefs.kt`
- `WidgetService.kt`, `BootReceiver.kt`
- `DigitsWidget.kt`, `GaugeWidget.kt`, `GraphWidget.kt`, `WidgetRender.kt` (Canvas drawing)
- `WidgetConfigActivity.kt`
- tests: `HistoryTest`, `MetricTest`, `WidgetPrefsTest`, `WidgetRenderTest` (sizes, gaps)

## 5. Tests

- Unit tests above, plus the existing `:app:testDebugUnitTest` and `lintDebug`.
- On the emulator and the phone:
  - place, resize, reconfigure and remove each widget kind;
  - accept and decline the disclaimer; switch off from `conf` and from the notification;
  - reboot with widgets on and off;
  - kill the process (`am kill`) and check the restart and the history;
  - `dumpsys deviceidle force-idle`, then wake: the graph shows a gap, nothing crashes;
  - revoke the notification permission and the runtime permissions while running;
  - `wm density 560` / `300` while widgets are placed;
  - with the user's launcher (SysReadout Launcher) and with the Pixel launcher.
- Measure the battery cost (section 3).
- The release build with R8: widgets and the service still work.

## 6. Out of scope

- Quick Settings tile and floating overlay from the issue. The service can host them later.
- A clock or date widget.

## 7. Answers of the owner (2026-12-01)

1. Screen-on interval: 2 s by default; 2 / 5 / 10 / 30 s in `[widgets]`.
2. Wake lock for full history: a switch, off by default.
3. Shizuku: optional; its metrics work when it is connected.
4. The notification can run alone, with no widget placed.
5. Data only; no clock or date widget.
6. Version 0.2.0 (versionCode + 1).
