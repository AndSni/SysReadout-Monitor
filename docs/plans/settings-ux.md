# UX specification: native settings, widget configure flow and notifications

Status: proposal for the owner. No code is changed by this file.
Language: ASD-STE100 Simplified Technical English.
Platform: Android 8 to 16 (minSdk 26, target 36), Jetpack Compose, Material 3 (already a dependency).
Guidelines used: Material Design 3 (settings lists, top app bars, switches, sliders, bottom sheets),
Android notification and foreground-service rules, WCAG 2.2 AA.

Sources read: `CLAUDE.md`, `docs/plans/widgets.md`, `docs/MANUAL.md` (sections 9 to 11),
`ui/TabStrip.kt`, `ui/MonitorScreen.kt`, `page/Conf*.kt`, `data/MonitorPrefs.kt`,
`widget/Metric.kt`, `widget/WidgetPrefs.kt`, `widget/WidgetService.kt`, `widget/Widgets.kt`,
the manifest, and the emulator screenshots.
Note: the file `conf.png` in the scratchpad shows the three widgets, not the conf page. It has the same
image as `widgets.png`. This specification uses the source code of the conf page instead.
The widget configure activity was not opened on the emulator: it needs an `appWidgetId` that
only a launcher can give.

---

## 0. Summary of the decisions

1. Settings move to a native Material 3 `SettingsActivity`. A gear icon opens it from the tab strip.
2. The terminal `conf` tab goes away. A read-only "copy settings as text" action in About replaces it.
3. One background consent covers widgets, the status-bar value and the permanent notification.
4. One foreground service runs. It shows one or two notifications. It uses separate channels for each type.
5. The status-bar value is a generated bitmap icon: 1 value, 2 digits (3 for 100), white mask, 96 x 96 px.
6. The widget configure activity becomes a native screen with a pinned live preview and three tabs.
7. The settings UI uses a fixed Material 3 colour scheme built from the Breeze palette, light and dark
   from the system. It does not use dynamic colour.
8. No new dependency. Navigation inside settings uses a small route stack, not `navigation-compose`.

---

## 1. Users and context

- Main user: a technical person who reads system values on a phone. They use one hand, often while walking.
- Goals in settings:
  1. Change how the terminal pages look and refresh.
  2. Switch on live values outside the app (widgets, status bar, notification) and control the battery cost.
  3. Grant a permission or set up Shizuku, so that a page or value works.
- Input: touch first. TalkBack, a keyboard and a D-pad must work also.
- Pain points today (from the owner): too many lines, small tap targets, long scroll, text links.

---

## 2. Part A: Settings screen

### 2.1 Where settings live

Recommendation: a separate `SettingsActivity` (Compose), with `parentActivityName` = `MainActivity`.

Reasons:

- The system back stack, the predictive back gesture and "Up" work with no extra code.
- A widget tap, a notification tap or a permission link can start it with an intent extra.
- `MainActivity` keeps its pager and page state. It has `configChanges` for density, and it does not restart.
- The settings screen follows the system font scale and the system theme. `MainActivity` does not need this.

Inside `SettingsActivity`, use a small route stack (`rememberSaveable` list of route names) with
`BackHandler`. Do not add `navigation-compose`. There are about 15 routes, with no arguments except
a "feature" for the consent screen.

### 2.2 Entry point: the gear on the tab strip

- Place the gear at the right end of the tab strip. It does not scroll with the tabs.
- Layout: a `Row`. The `LazyRow` of tabs has `weight(1f)`. After a 1 dp separator (`Breeze.backgroundFaint`)
  comes the gear button.
- Size: 48 dp wide, same height as the tabs (about 40 dp). The tap area is at least 48 x 48 dp.
  Add vertical padding to the touch area if the strip is shorter.
- Look: the Material "Settings" vector in `Breeze.foreground`, on `Breeze.background`.
  It is the only icon in the strip. This is an exception to the rule "text, not icons".
  Reason: the owner decided on a gear, and a gear is the platform symbol for settings.
- Do not draw a pictogram glyph from the font. Use a vector.
  `Icons.Filled.Settings` is in `material-icons-core`, which `material3` already pulls in. Check this in the build.
  Do not add `material-icons-extended` (large). If the icon is not in core, copy one small vector drawable.
- Accessibility: `contentDescription = "Settings"`, role Button. Focus shows a 2 dp ring in `Breeze.blueIntense`.
- State: while the tab strip scrolls, the gear stays. Long tab lists never push it out of view.
- The strip stays a terminal element in all other ways. Konsole has no gear. The gear is a small, clear exception.

### 2.3 Back behaviour and deep links

| Action | Result |
|---|---|
| Tap the gear | Opens `SettingsActivity` at the category list. `MainActivity` stays below it. |
| System back or gesture on a category | Goes up one level. On the list, it closes settings and shows the same page as before. |
| "Up" arrow in the top bar | Same as back, except in a deep-link task (see below). |
| Tap on a widget while widgets are off | Opens settings at `background/consent` for the feature "widgets". |
| Tap on a widget while widgets are on | Opens `MainActivity` at the page of the first value (unchanged). |
| Tap on a permanent notification (type b) | Opens `MainActivity` at the page of its first value. Same as a widget. |
| Tap on the status-bar notification (type a) | Opens `MainActivity` at the page of its value. |
| Action "Settings" in a notification (new) | Opens settings at the Notifications category. |
| Link "Set up Shizuku" on a page | Opens settings at `access/shizuku`. |
| Link "Grant" on a page that needs a permission | Opens settings at `access`, with the row highlighted for 2 s. Or it asks directly (see 2.8). |

Deep link rules:

- Use an explicit intent with extras: `EXTRA_SETTINGS_ROUTE` (string, for example `notifications/status`)
  and `EXTRA_FEATURE`. Do not export `SettingsActivity`. Do not add a URL scheme.
- Use `PendingIntent.getActivity` directly. Android 12 and newer blocks a receiver or service that starts an activity ("trampoline").
- Build a synthetic back stack with `TaskStackBuilder`: `MainActivity` then `SettingsActivity`.
  Then "Up" and back from a deep link lead to the page view, not to the launcher.
- A route that does not exist (an old extra) opens the category list.
- Debug builds only (like the other debug aids): `--es settings <route>` shows a screen without taps.
- Remove `Page.CONF`. Old stored values (`order`, `hidden`, `lastPage` containing `conf`) are ignored.
  `Page.byTab("conf")` returns the first page. Report to the orchestrator: `Tap.Conf`, `ConfAction`,
  `ConfDialog`, the anchors `SHIZUKU_ANCHOR` and `WIDGETS_ANCHOR`, and `ConfSampler` change or go.

### 2.4 Does the terminal `conf` tab stay?

Recommendation: no. Remove it from the tab strip.

Reasons:

- Two places for the same settings cost maintenance. They also confuse: the user does not know which one is right.
- The owner says the terminal settings are hard to tap and scroll. A read-only copy keeps the page long, and it has no benefit when the user cannot change anything on it.
- A read-only terminal view has little value for the main goal (change a setting).

What to keep from the idea:

- About has the action "Copy settings as text". It puts a `srm.conf`-style text on the clipboard.
  It does not use ConfSampler. It writes `key = value` lines from `MonitorPrefs`.
  This helps with bug reports and keeps the Konsole spirit. Mark it low priority.
- All 12 terminal pages stay as they are. Only the settings screen and the widget configure screen use native UI.

The "widget exception" in `CLAUDE.md` then changes. New text: "Settings and the widget configure screen are
native Material 3. Only the pages are a terminal." Report this to the orchestrator.

### 2.5 Visual design

Colour scheme:

- Recommendation: no dynamic colour. Use a fixed Material 3 `ColorScheme` built from the Breeze palette.
  Follow the system light or dark mode.
- Reasons:
  1. The pages are always Breeze dark. A wallpaper-based settings screen would look like a different app, and only on Android 12 and newer.
  2. The user colours for widgets use the same palette.
  3. The contrast is known and tested.
- Dark scheme (start values; check each pair for 4.5:1 for text, 3:1 for icons and borders):

| Role | Value | Note |
|---|---|---|
| background, surface | `#232627` | Breeze background |
| surfaceContainer | `#31363B` | Breeze faint |
| onSurface | `#FCFCFC` | contrast about 15:1 |
| onSurfaceVariant | `#BDC3C7` | for supporting text |
| primary | `#3DAEE9` | about 6:1 on the surface |
| onPrimary | `#00263A` | dark text on the primary button |
| error | `#FF8A80` | the Breeze red `#ED1515` has only about 3.4:1 on the surface, so do not use it for text |

- Light scheme: surface `#FCFCFC`, onSurface `#232627`, primary `#0B63A8` (about 6:1 on white; the
  Breeze blue `#1D99F3` has only about 3:1, so do not use it for text), error `#B3261E`.
- Status colours (good, warning, critical) in settings: always a word plus a colour (for example
  "Granted", "Not granted"). Never colour alone.
- Typography: the system font. M3 type scale. No Hack in settings. Text uses sentence case ("Text size"),
  not the lowercase terminal style.
- Shape and spacing: M3 defaults. 16 dp side padding. List rows: 56 dp minimum with one line, 72 dp with two lines,
  and they grow with the font size. Never fix the height of a row.
- Layout width: on a window wider than 600 dp, centre one column with a maximum width of 600 dp. No two-pane layout.
- Edge-to-edge with correct insets. Content scrolls under a transparent status bar.
- Motion: only the standard M3 transitions. They respect the system "remove animations" setting.

### 2.6 Information architecture

Top level: one list of 8 categories. Each row has a leading icon (vector), a title and one line of
supporting text that shows the current state. Rows are 72 dp high.

| # | Category | Supporting text (example) |
|---|---|---|
| 1 | Pages and display | 12 sp text, refresh every 2 s |
| 2 | Live widgets | Off · 3 widgets placed |
| 3 | Notifications | Status-bar value on · Readout off |
| 4 | Background activity | Off, or "Running · every 2 s" |
| 5 | Permissions and Shizuku | 5 of 8 granted · Shizuku connected |
| 6 | DNS and names | DNS monitor off |
| 7 | Event journal | 9 sources on |
| 8 | About | Version 0.2.0 |

Rows 2 to 4 are the new background group. A status card at the top of the list shows only when the service
is switched on but not running ("Switched on, not running. Start now"). See the states in section 6.

Every setting that exists today, and where it goes:

| Today (`MonitorPrefs` or conf page) | New place | Control |
|---|---|---|
| `intervalSec` (`refresh`) | 1 Pages and display | Segmented button 1 / 2 / 5 / 10 s. Supporting text: shell tables refresh every 5 s at most. |
| `textSp` (`text_size`) | 1 Pages and display | Slider 8 to 20 sp, step 0.5. A live sample line in Hack above it. "Reset to 12" text button. Pinch on pages stays. |
| `banner` | 1 | Switch: "Show the banner on the sys page". |
| `rememberPage` | 1 | Switch: "Open on the last page". |
| `order`, `hidden` | 1 › Pages | List of 11 pages with switch (shown) and a drag handle. Buttons "Move up" and "Move down" for accessibility. "conf" row does not exist any more. |
| `lastPage` | none | Internal. No UI. |
| `resolveHosts` (`reverse_dns`) | 6 DNS and names | Switch. Supporting text: uses Shizuku. Row shows "Needs Shizuku" and a link when Shizuku is missing. |
| `dnsVpn` (`dns_monitor`) | 6 | Switch plus explanation card (see 2.7). |
| `logcatWarnings`, `evLogcat` | 7 Event journal | Switch "Logcat events", and a dependent switch "Include warnings". |
| `notifTitles` | 7 | Switch "Show notification titles". Supporting text: titles can be private. They stay in memory only. |
| `evSystem`, `evApps`, `evServices`, `evScreen`, `evProcs`, `evConns`, `evDns`, `evNotif` | 7 | One switch each, in a card "Event sources". `evNotif` shows "Needs notification access" and a Grant button when missing. `evDns` shows "Needs DNS monitor". |
| Access rows (`usage`, `notifications`, `location`, `nearby`, `phone`, `bluetooth`, `activity`) and `revoke` | 5 Permissions and Shizuku | One row each with a state word and a button "Grant" or "Open settings". |
| Shizuku steps 1 to 4 and status | 5 › Shizuku card | Vertical stepper (see 2.8). |
| `widgetsEnabled`, `widgetsAccepted` | 2 Live widgets (switch) and 4 (consent) | See part D. |
| placed widgets list | 2 Live widgets | Cards with a small preview and an Edit button. |
| `widgetIntervalSec` (`interval`) | 4 Background activity | Segmented button 2 / 5 / 10 / 30 s. It applies to all background features. |
| `widgetWakeLock` (`wake_lock`) | 4 | Switch with the existing warning dialog. |
| `widgetLockHide` (`lock_screen`) | 3 Notifications | Per notification type, see part C. |
| `notifyMetrics` (`notify`) | 3 › Permanent readout | Value picker, see part C. |
| (new) status-bar value | 3 › Status-bar value | See part C. |
| version, licence, forked_from, font, libraries | 8 About | Rows and sub-screens. |
| `widgetsConsentAt`, `widgetMapAt` | none | Internal. |

#### 1 Pages and display

- Segmented button for the refresh interval. At 200 % font size, four segments do not fit. Then switch to a radio list in a dialog.
- Text size: the slider has 25 steps. Give it `stateDescription = "12 sp"`. A sample line shows
  `[user@phone ~]$ cat /proc/meminfo` in Hack at the chosen size.
- Pages sub-screen: header text "Drag to move. Switch to hide." The row has a 48 dp drag handle,
  the page name and a switch. Each row also has the accessibility actions "Move up" and "Move down".
  The page "sys" can be hidden like the others, but at least one page must stay on: the last switch is disabled
  with the supporting text "At least one page must show."

#### 2 Live widgets (see part B)

#### 3 Notifications (see part C)

#### 4 Background activity

- Status card at the top: "Running" or "Off" or "Switched on, not running" with a button "Start now".
- Lists which features use the service: "Widgets · Status-bar value · Permanent readout".
- Update interval (segmented).
- Wake lock switch ("Wake the phone each minute to record history"). The existing warning dialog stays, as a M3 `AlertDialog`.
- Section "Battery and reliability":
  - Row "Battery use": the measured text from `ConfDialog.BATTERY_COST` ("measured on an emulator, your phone can differ").
  - Row "Unrestricted battery use": opens `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`. This needs no extra permission.
    The row shows the state from `PowerManager.isIgnoringBatteryOptimizations`.
  - Row "If your phone stops the app": a help sheet for Xiaomi, Samsung, Oppo, Huawei and Vivo (see 4.8). A link to dontkillmyapp.com
    opens only when the user taps it.
- Section "Data": row "History: 24 hours, 12 KB, on this phone only". Button "Delete history" with a confirm dialog.
  This button is new. Report to the orchestrator: it needs a `History.clear()` function.
- Section "Consent": row "Background consent: accepted on 2026-12-01" and a button "Switch off everything and withdraw consent".
  A confirm dialog comes first.

#### 5 Permissions and Shizuku

- Group "Permissions": one row for each `Access` value. Row layout: title, "used for" supporting text, a status word on the right
  ("Granted", "Not granted"), and for missing ones a tonal button "Grant".
  A granted row has a check mark icon and the text "Granted". A missing row has no icon and a button.
- Rows (text from `ConfSampler`): Usage access, Notification access, Location, Nearby devices, Phone, Bluetooth, Physical activity.
- New rows: "Show notifications" (`POST_NOTIFICATIONS`, Android 13 and newer; on older versions it shows the channel state).
- Row "Take a permission back": opens the Android app settings page.
- Grant actions: runtime permissions open the system dialog. If the user chose "Don't ask again", the button changes to
  "Open Android settings". Special access (usage, notification listener) opens the matching system screen.
  The screen checks the state again in `onResume`.
- Group "Shizuku (optional)". See 2.8.

#### 6 DNS and names

- Switch "DNS monitor". Supporting text: "Shows which app looks up which server name."
- A collapsible card "What this does" with three short facts:
  1. It is a local VPN that routes only DNS lookups.
  2. It passes each lookup on unchanged to your network's DNS server and sends nothing elsewhere.
  3. Android allows one VPN at a time. Apps with their own encrypted DNS bypass it.
- States: Off. On and running. On but not running ("Another VPN may have taken over"). Private DNS blocks it (a warning card with
  a button "Open Android network settings"). When the user switches it on, Android shows the VPN consent dialog first.
- Switch "Look up server names" (reverse DNS).

#### 7 Event journal

- Intro text: "Choose which events the journal page shows."
- Card "Event sources" with 8 switches. Card "Logcat" with 2 switches. Row "Show notification titles".
- A switch that needs something that is missing stays enabled but shows an inline state line and a button. Do not hide it.

#### 8 About

- Rows: Version (with "debug" in debug builds), Licence (GPL-3.0-only), "Forked from SysReadout Launcher" (link),
  Font licence (Hack, opens a sub-screen with the text), Libraries (Shizuku API MIT; AndroidX and Kotlin Apache-2.0),
  Manual (link), Privacy ("Nothing leaves the phone", one paragraph from MANUAL section 12), "Copy settings as text".

### 2.7 Input patterns (M3)

- On or off: `Switch` in a row. The whole row is the touch target (`Modifier.toggleable`, `Role.Switch`). TalkBack reads
  "Banner, switch, on".
- 3 to 4 exclusive values: `SingleChoiceSegmentedButtonRow`. More, or large font: a radio list in a dialog.
- Number range: `Slider` with steps, a value label, and `stateDescription`.
- Dangerous or costly action: a confirm `AlertDialog` with the cost in the text. Use a snackbar with "Undo" for reversible changes
  (for example "Page hidden").
- Do not use a dialog for text of more than 8 lines. Use a full screen (see part D).

### 2.8 Shizuku setup

A card with a status line and four steps in a vertical stepper. Each step has a state (Done, Next, Locked) as an icon and a word.

```
Shizuku (optional)
Status: Installed, not running
 [x] 1  Install Shizuku            Done
 (2) 2  Start Shizuku              [ Open Shizuku ]
 ( ) 3  Allow SR Monitor           Locked
 ( ) 4  Usage and notification     Locked
        access through Shizuku
 How to start it   v
```

- The steps are the same as in `ConfSampler.shizuku()`. The status texts for `ShizukuState` map to the words:
  Connected, Connecting, Not installed, Installed but not running, Too old (needs version 11 or newer),
  Running but not allowed yet, Helper keeps failing (button "Restart helper"), Off.
- The text "How to start it" expands to the wireless debugging and root notes.
- Step 4 shows only when Shizuku is allowed and usage or notification access is missing.
- The same card appears in a bottom sheet when the user taps "Set up" in the widget configure screen or in a page link.

### 2.9 Accessibility

- Every icon button has a `contentDescription`. Decorative icons have none.
- Each category and each card header has `heading()` semantics. TalkBack users can jump by heading.
- Rows merge their children into one node. State is part of the reading ("Usage access, not granted, button Grant").
- Reorder lists: a drag handle for touch, "Move up" and "Move down" as custom accessibility actions, and the same two
  as visible buttons in an "Edit order" mode. Never make drag the only way.
- Colour swatches (part B) have names ("Breeze red") and a selected state. The selected swatch also has a check mark and a thick outline.
- Contrast: 4.5:1 for text, 3:1 for icons, borders and the slider track. Check light and dark.
- Font scaling: test at 200 %. Rows grow. Supporting text wraps (up to 4 lines). Segmented buttons change to a list. No text truncation of a key label.
- Touch targets: 48 dp minimum for every button, switch, swatch and handle. Spacing between targets: 8 dp.
- Keyboard and D-pad: all controls focusable in reading order. A visible focus ring. Space or Enter toggles.
- Reduced motion: no looping animation. The live preview updates by value, not by animation.
- Error text sits under its field, says what is wrong, and says how to fix it ("Enter 6 hex digits, for example 3DAEE9").

---

## 3. Part B: Widget configure flow

### 3.1 Principles

- The configure screen opens when the user places a widget (the system calls it) and from "Edit" in settings.
  On Android 12 and newer, the launcher also offers "reconfigure" (`reconfigurable`). On older versions, "Edit" is the only way.
- The user must reach a good widget with one tap: the defaults (`WidgetKind.defaults`, Breeze colours, 20 % transparency)
  already give a good result. "Add widget" at the top right accepts them.
- Back or the close button cancels. The result is `RESULT_CANCELED`, and the system removes the new widget.
- Everything on one screen: a pinned live preview and three tabs. The tabs keep the scroll short.

### 3.2 Layout

```
+----------------------------------------+
| X   Digits widget            [ Add ]   |   top bar: close, title, confirm
+----------------------------------------+
|  +----------------------------------+  |
|  | bat       mem                    |  |   live preview (pinned)
|  | 100%      49%                    |  |   on a checker background
|  | clock     storage                |  |
|  | --        23%                    |  |
|  +----------------------------------+  |
|  Preview. The size depends on your     |
|  launcher.                             |
+----------------------------------------+
|  Values   |  Colours  |  Layout        |   secondary tabs
+----------------------------------------+
|  (tab content scrolls here)            |
|                                        |
+----------------------------------------+
```

- Confirm button text: "Add widget" when new, "Save" when editing. It is a filled button in the top bar.
  The button is also in a bottom bar when the font scale is above 130 %, so that it stays visible.
- On a short window (landscape, split screen), the preview becomes smaller (maximum 30 % of the height) and the tab content scrolls.
- Preview content: the real renderer (`WidgetRender`) draws a bitmap and an `Image` shows it. So the preview matches the widget.
  It uses the real values, updated once a second while the screen is open. This is not background work: it stops when the activity closes.
- Preview background: a two-tone checker pattern, so the transparency is visible. Do not read the wallpaper (it needs a storage permission).
- Preview size: from the widget size in `AppWidgetManager.getAppWidgetOptions` when known; otherwise 4 x 2 cells (digits, graph) or 2 x 2 (gauge).
- A value without data shows `--` in the preview, with a short note under the preview: "clock shows -- on this phone".

### 3.3 Tab "Values"

- Digits: choose 1 to 6. Graph: 1 or 2. Gauge: exactly 1 (radio buttons instead of checkboxes).
- Top block "Selected (3 of 6)": the chosen values in order, each with Move up and Move down buttons and a drag handle.
- Below, the list "All values" in groups with headings: Battery, Memory and storage, CPU and temperature, Network, Activity.
  Each row: a checkbox, the name ("Memory used"), the unit, and a state line when the value needs something.
- The limit: when the maximum is reached, the other checkboxes are disabled. A line says "6 of 6. Remove one to add another."

Which values need what, and how the row shows it:

| Value ids | Needs | Row state line | Action |
|---|---|---|---|
| `bat`, `bat_temp`, `bat_ma`, `bat_w`, `mem`, `swap`, `clock`, `storage`, `net_down`, `net_up`, `wifi` | Nothing | none | none |
| `cell` | Phone permission | "Needs the Phone permission" | Button "Allow". It selects the value and asks the permission. |
| `steps` | Physical activity permission | "Needs the Physical activity permission" | Button "Allow" |
| `screen` | Usage access | "Needs Usage access" | Button "Open settings" |
| `cpu`, `load1`, `temp_max` | Shizuku (optional) | "Needs Shizuku. Shows -- until it connects." | Button "Set up" (opens the bottom sheet of 2.8) |

Rules:

- A value that needs something stays selectable. The user may set it up later. The preview shows `--` and the state line stays.
- After the user denies a permission, the row says "Not allowed" and keeps the button "Open Android settings".
- When Shizuku stops later, the widget shows `--`. The configure screen then shows "Shizuku is not running".
- The state is always a word plus an icon. Never colour alone.
- `clock` shows "--" on phones that hide CPU clocks. The row says "May show -- on some phones".

### 3.4 Tab "Colours"

- Row "Preset": chips "Breeze dark" (default), "Light", "Black", "High contrast". A preset sets background, text and accent together.
- Rows "Background", "Text", "Accent". Each row shows the current swatch and the hex value. A tap opens a bottom sheet with:
  - the swatches of `WidgetPrefs.PALETTE` (18 colours) plus black and white, 48 dp each, in a grid that wraps;
  - a button "Custom" that opens a dialog with a hex field and three RGB sliders (no new library).
- Switch "Colour by state": values and lines use green, orange or red from `Thresholds`. Supporting text: "Accent colour is used for labels."
- A contrast hint: when text against background has less than 3:1 contrast (without transparency), show
  "Low contrast. The text may be hard to read." under the preview. Do not block the user.
- Each swatch has a spoken name. Example: "Breeze red, `#ED1515`, selected".

### 3.5 Tab "Layout"

- Slider "Background transparency", 0 to 100 %, step 10 (`WidgetPrefs.TRANSPARENCIES`). The label shows "20 %".
- Segmented button "Graph window" (graph only): 15 min, 1 h, 6 h, 24 h. Supporting text: "A longer window needs the history to be on."
- Switch "Show labels".
- Info row (read only): "Widgets use your phone's font." This explains why there is no font choice.

### 3.6 Consent inside the flow

- The configure screen never blocks on the consent. The user can finish and place a widget that shows
  "Widgets are off. Tap to switch on."
- When the user taps "Add widget" and the background consent is missing, show one extra step before the activity closes:
  a bottom sheet "Make this widget live?" with the short consent text, the button "Accept and switch on" and the button
  "Place it switched off". Both buttons place the widget. The second leaves live updates off.
- This is the same consent as in part D. If it was accepted before, the sheet does not appear.

### 3.7 Settings › Live widgets

```
Live widgets
+------------------------------------+
| Live updates                [ on ] |
| Widgets update while on. Uses the  |
| background service.                |
+------------------------------------+
Placed widgets
+------------------------------------+
| [preview]  Digits  bat mem clock   |
|            storage        [ Edit ] |
+------------------------------------+
| [preview]  Gauge   bat    [ Edit ] |
+------------------------------------+
Add a widget
 [ Add digits ] [ Add gauge ] [ Add graph ]
 If your launcher does not support this,
 open its widget list and add "SR Monitor".
```

- The "Add" buttons call `AppWidgetManager.requestPinAppWidget` when `isRequestPinAppWidgetSupported()` is true (Android 8 and newer, launcher support needed).
  Otherwise show only the help text.
- The list shows a small preview image for each widget. The empty state says "No widget placed yet."
- Removing a widget happens in the launcher. Say this once in the help text.

---

## 4. Part C: Notifications

### 4.1 The two types

| | Type a: status-bar value | Type b: permanent readout |
|---|---|---|
| Purpose | One live number in the status bar, like a weather app shows the temperature | A notification with values the user chooses |
| Values | 1 | 1 to 6 (`MAX_NOTIFY`) |
| Update | When the rounded value changes | Every update interval |
| Small icon | The value as digits (generated bitmap) | The fixed app icon `ic_stat_srm` |
| Channel | `status_value`, "Status-bar value" | `readout`, "Live readout" |
| Default | Off | Off (existing users keep it on if widgets were on) |

### 4.2 One service, one or two notifications, three channels

- One `WidgetService` (foreground, type `specialUse`) serves widgets, type a and type b. It runs when at least one of them is on and consent exists.
- A foreground service needs one notification. Use this anchor rule:
  1. If type b is on, type b is the anchor.
  2. Else, if type a is on, type a is the anchor.
  3. Else (only widgets are on), a minimal notification "SR Monitor live widgets are on" with the action "Switch off" is the anchor.
     It uses the channel `service` with importance MIN, so it shows no icon in the status bar.
- The other type, when on, is a normal notification posted with `NotificationManager.notify` and its own id. It uses `setOngoing(true)`.
- When the anchor changes (the user switches b off while a is on), call `startForeground` again with the new anchor. Then cancel the old one.
- Use three channels. The user can then switch each type off in Android settings, and set its importance:
  - `status_value` importance LOW. Not MIN: a MIN channel hides the status-bar icon, and the feature has no meaning without it.
  - `readout` importance LOW. The existing channel id `widgets` becomes this channel. Only its name and description change.
  - `service` importance MIN.
  - All three: no sound, no vibration, no badge, no lights.
- Settings shows a row "Android notification settings" in each type. It opens `ACTION_CHANNEL_NOTIFICATION_SETTINGS` for that channel.
- The app watches the channel state (`getNotificationChannel(..).importance`). If the user sets a channel to "None" or "Min" in Android, the type shows
  the state "Hidden in Android settings" with a button "Open Android notification settings".
- Switching a type off in the app removes its notification. If it was the last feature, the service stops.

### 4.3 What the user sees

Type a, status-bar value (the example is CPU usage 37 %):

| Place | What shows |
|---|---|
| Status bar | The digits `37` as the small icon, white, next to the other icons |
| Shade, collapsed | App name "SR Monitor", title "CPU usage 37 %", no actions visible |
| Shade, expanded | Title "CPU usage 37 %", text "Updated live · every 2 s", actions "Settings" and "Switch off" |
| Lock screen | Setting "Show" (default off, see 4.5): the icon shows and the title shows. Setting "Hide": nothing. |
| Tap | Opens the page of the value (`cpu`) |
| Accessibility | TalkBack reads the title: "CPU usage 37 percent" |

Type b, permanent readout:

| Place | What shows |
|---|---|
| Status bar | The fixed app icon (terminal prompt `>_`) |
| Shade, collapsed | Title: the first 3 values on one line, for example `bat 74 % · mem 61 % · cpu 37 %`. Text: the next values on a second line. |
| Shade, expanded | `BigTextStyle`: one value for each line with the full name and unit, for example `Battery  74 %  31.2 °C`. Actions "Settings" and "Switch off". |
| Lock screen | By the setting (see 4.5) |
| Tap | Opens the page of the first value |

Notes:

- Today the summary is one line, and it cuts after 4 values with "…" (see `shade.png`). The new two-line layout fixes this.
- Use the default system font. Do not use `RemoteViews`. A standard layout works on all OEM shades and follows the font size.
- Both notifications have `setOnlyAlertOnce(true)`, `setSilent(true)`, `setShowWhen(false)`, `setCategory(SERVICE)`.

### 4.4 The status-bar icon

What Android does with a small icon: it keeps only the alpha channel. It draws every non-transparent pixel in white (status bar) or in the
notification colour (shade header, Android 12 and newer shows it in a coloured circle). Colour and grey levels in the bitmap are lost. So:

- Draw white (`#FFFFFFFF`) shapes on a transparent background. Anti-aliasing is good (it gives alpha steps).
- Bitmap: 96 x 96 px, `ARGB_8888`. This is 24 dp at xxxhdpi. The system scales it down. Create it with
  `IconCompat.createWithBitmap` and `setSmallIcon(IconCompat)`. This works on Android 6 and newer, so also on minSdk 26.
- Font: a bold condensed sans (`Typeface.create("sans-serif-condensed", Typeface.BOLD)`).
- Content: digits only. No unit, no `%`, no `°`. At 24 dp there is no room, and the unit shows in the shade text.

| Case | Draw |
|---|---|
| 0 to 99 | 2 digits (1 digit for 0 to 9, no leading zero), digit height about 64 px (about 16 dp) |
| 100 | 3 digits, squeezed with `textScaleX` about 0.75, height about 56 px. Check on a real phone. |
| Negative temperature | The minus sign and the digits, for example `-5` |
| No value (`null`) | Two dashes `--` |
| Critical state (optional) | Digits cut out of a filled rounded square (inverted). See 4.5. |

- These sizes are starting values. A prototype on the emulator, a Pixel and the Xperia 10 IV must confirm them.
  The gate: a person reads `37`, `99`, `100` and `8` at arm's length without squinting.
- Values that fit in the icon (eligible): `bat`, `bat_temp`, `mem`, `swap`, `clock`, `storage`, and the Shizuku values `cpu` and `temp_max`
  (the temperature is rounded to a whole degree).
- Values that do not fit in version 1: `bat_ma`, `bat_w` (sign and 3 digits or decimals), `net_down`, `net_up` (units change),
  `wifi`, `cell` (negative, 3 digits), `steps`, `screen`, `load1` (decimals).
  They show in the picker as disabled rows with the reason "Does not fit in the status bar icon. Use it in the readout or a widget."
- The icon redraws only when the displayed text changes. This saves work and avoids the notification rate limit.
  The update never goes faster than the update interval (minimum 2 s).
- Screen off: the icon updates with the one-minute sample, and only when its text changed. (The always-on display can show the icon.)

### 4.5 Settings for each type

Settings › Notifications has two cards, in this order, and one help card.

Card "Status-bar value":

```
Status-bar value                  [ off ]
Show one live number in the status bar.
+------------------------------------+
| Value        CPU usage        >    |   opens a single-choice list
| Preview      [37]  [37] on dark/light|  shows the icon at 1x and 3x
| Invert when critical        [ on ] |
| Lock screen  Show the number    >  |
| Android notification settings   >  |
+------------------------------------+
```

- "Value": a single-choice list of the eligible values (4.4), with the current number as supporting text. Disabled values show the reason.
  A value that needs Shizuku shows "Needs Shizuku" and a button "Set up".
- "Preview": the real generated icon on a dark and a light status-bar mock, at actual size and 3 times larger.
- "Invert when critical": at the critical level of `Thresholds` the icon switches to the inverted style. This is the only way to show a state in a mono-colour mask.
  Recommended default: on.
- "Lock screen": two choices. "Show the number" or "Hide" (default "Hide", as the existing `lock_screen` default).
  The number is in the icon. A hidden icon is the only way to keep the value private on the lock screen.

Card "Permanent readout":

```
Permanent readout                 [ off ]
Show chosen values in a notification.
+------------------------------------+
| Values  battery, memory, cpu     > |   opens the picker
| Lock screen  Hide values         > |
| Android notification settings    > |
+------------------------------------+
```

- "Values": a full-screen picker (like the widget "Values" tab): "Selected (3 of 6)" with reorder, then all values by group.
  All 16 values can be chosen. The state lines for permissions and Shizuku are the same as in 3.3.
- "Lock screen": three choices.
  - "Hide": nothing on the lock screen (`VISIBILITY_SECRET`). This is the default and the same as today's `hide`.
  - "Show without values": the lock screen shows "Live readout is on" (`VISIBILITY_PRIVATE` and a public version).
  - "Show values": the lock screen shows the values (`VISIBILITY_PUBLIC`).
  Today's `system` choice becomes "Show without values". Android's own "sensitive notifications" setting
  can still hide more. The supporting text says this.
  Report to the orchestrator: `widgetLockHide` (Boolean) must become an enum for type b, and a second field is needed for type a.

Card "If the icon does not show" (help, collapsed by default). The checks, in order:

1. The notification permission is on (Android 13 and newer).
2. The channel is not "None" or "Min" in Android settings.
3. Android 12 and newer on Pixel: Settings › Notifications › "Show silent notifications in the status bar" is on. (Verify on the test phone. The name varies.)
4. Samsung One UI: Settings › Notifications › Status bar › "Show notification icons" is "All". The default can show only the 3 newest.
5. The status bar has room. When it is full, Android collapses the extra icons into a dot.
6. Battery use for SR Monitor is "Unrestricted" (see 4.8).

The card shows a live status for checks 1, 2 and 6, because the app can read them.

### 4.6 Dismissing and Android 14

- On Android 14 and newer, the user can swipe away the notification of a foreground service. The service keeps running.
  Only the anchor notification can be swiped away. Other ongoing notifications stay.
- Recommendation: treat the swipe of the anchor as the user's choice. Use `setDeleteIntent`: switch that type off, stop the service if nothing else
  runs, and show a snackbar the next time settings opens ("You dismissed the notification. Status-bar value is off.").
  Reason: a notification that comes back after a swipe feels hostile.
- The service stays visible in Android's "Active apps" list (Android 13 and newer). The user can stop it there. After that, the settings screen
  shows "Switched on, not running" with the button "Start now". The service never restarts itself in the background after a user stop.

### 4.7 Android 8 to 16

| Version | Effect on the design |
|---|---|
| 8 to 9 | Channels are required. `startForegroundService` then `startForeground` within 5 s. The shade header tints the small icon with `setColor`. |
| 10 to 11 | No new rule for this design. |
| 12 and 12L | A start from the background is blocked, except from `BOOT_COMPLETED`. So the user switches features on in the foreground. Notification trampolines are blocked (use `getActivity`). `PendingIntent` needs `FLAG_IMMUTABLE`. |
| 13 | `POST_NOTIFICATIONS` is a runtime permission. A foreground service still runs without it, but it does not show a notification. Android lists it in "Active apps". Type a and b have no meaning without it. |
| 14 | A foreground service needs a type (`specialUse` is used). The user can swipe the anchor away (see 4.6). |
| 15 | `specialUse` can start from `BOOT_COMPLETED`. Types such as `dataSync` have time limits, so they are not used. |
| 16 | New "Live updates" (promoted ongoing notifications and status-bar chips) exist, but only for some categories and with extra permission. Do not use them in this version. Test that the normal notification and the icon work as before. Check the notification grouping of Android 16 for two notifications from one app. |

- Targets above 12 need the `enableOnBackInvokedCallback` opt-in for predictive back (default on at target 36). Test the settings screen with it.

### 4.8 Known OEM limits

- Xiaomi (MIUI, HyperOS), Oppo and Realme (ColorOS), Vivo, Huawei and Samsung (One UI "sleeping apps") can stop a foreground service
  or hide its status-bar icon. Settings that help: autostart on, battery "No restrictions", "Lock" the app in recent apps.
- Some skins show status-bar icons in their own colour, or hide icons of silent channels. The icon can then look different from the preview.
- The settings screen cannot detect all of this. It shows the checks it can read (4.5) and a help sheet with the usual steps.
  It says plainly: "Some phones stop background apps. SR Monitor cannot change this."
- Test on: the emulator, a Pixel launcher, and the Xperia 10 IV (stock-like). A Samsung and a Xiaomi test is desirable. Without one, say so in the release notes.

---

## 5. Part D: Opt-in and consent

### 5.1 One consent for all

Recommendation: one consent covers all background features.

Reasons:

- All three use the same service, the same data and the same battery cost.
- Three equal texts would train the user to tap "Accept" without reading.
- The text of one feature differs only in a short block.

How it works:

- The first time the user switches on any of widgets, status-bar value or readout, the app opens the screen `background/consent`.
  The `feature` argument adds one block of text for that feature.
- After "Accept", the other features switch on with no second dialog. Under each switch a short line says
  "Uses the background service". Each switch in Android 13 and newer still triggers the notification permission request when needed.
- `wake_lock` keeps its own warning (it costs much more).
- The app stores `consentVersion`. When a new version adds something (a new feature in the service), the consent screen shows again.
- The existing rule stays: consent given on another install (backup restore, reinstall) does not count (`forInstall`).
- "Withdraw consent" (in Background activity) switches all features off, stops the service and clears the consent.
  History and widget settings stay.

### 5.2 The consent screen

A full screen, not a dialog. The text is long, and a dialog fails at a large font size. The buttons are pinned at the bottom.

```
+----------------------------------------+
| <-  Background activity                |
+----------------------------------------+
| Run SR Monitor in the background?      |
|                                        |
| If you switch this on, SR Monitor:     |
|  - runs a foreground service with a    |
|    silent notification;                |
|  - reads your chosen values every 2 s  |
|    while the screen is on, and once a  |
|    minute while it is off;             |
|  - keeps 24 hours of history on this   |
|    phone only and sends nothing;       |
|  - uses some battery.                  |
|                                        |
| Battery use: about 0.7 % of one CPU    |
| core with 3 widgets at 2 s. About 0.3  |
| % at 5 s. Almost none with the screen  |
| off. Measured on an emulator. Your     |
| phone can differ.                      |
|                                        |
| For widgets: <feature block>           |
|                                        |
| You can switch it off at any time in   |
| settings or from the notification.     |
+----------------------------------------+
|   [ Cancel ]    [ Accept, switch on ]  |
+----------------------------------------+
```

Text of the feature blocks (one short block shows):

- Widgets: "Your widgets update live. A widget shows `--` when its value is not available."
- Status-bar value: "A number in the status bar shows your chosen value. Anyone who sees your screen can read it."
- Permanent readout: "A notification shows your chosen values. You decide what the lock screen shows."

Rules:

- "Accept, switch on" is the primary button. "Cancel" is a text button. Both are at least 48 dp high.
- Back, Up and Cancel leave the feature off and change nothing.
- Use the numbers in `ConfDialog.BATTERY_COST` so the text and the MANUAL agree.
- After "Accept": on Android 13 and newer and for a notification feature, show a one-line explanation, then the system dialog:
  "Android asks next if SR Monitor may show notifications."
- If the user refuses the notification permission:
  - Widgets stay on. A line says "Notifications are blocked. The service has no visible notification."
  - Type a and type b switch back to off, and a snackbar says "Notifications are blocked." with the action "Settings".
    Reason: these two features exist only as notifications.

### 5.3 Where the disclaimer shows

| Trigger | Result |
|---|---|
| Switch "Live updates" in Live widgets, first time | Consent screen, feature "widgets" |
| Tap on a widget that shows "Widgets are off" | Settings opens on the consent screen, feature "widgets" |
| Tap "Add widget" in configure, consent missing | Bottom sheet with the short text (3.6). Accept leads to the same stored consent. |
| Switch "Status-bar value" on, first time | Consent screen, feature "status-bar value" |
| Switch "Permanent readout" on, first time | Consent screen, feature "readout" |
| Any switch, consent already accepted | No screen. The switch turns on. |
| Consent text version changed | Consent screen again, at the next switch-on. Features that run now keep running until the user opens settings. |
| `wake_lock` on | The existing warning dialog, every time it goes on from off |

---

## 6. Part E: Mockups and states

### 6.1 Tab strip with the gear

```
+-------------------------------------------+
| sys | cpu | mem | net | power | st... | ⚙ |
+-------------------------------------------+
  active tab: faint background        gear is a
  other tabs: normal background       vector, 48dp
```

### 6.2 Settings list

```
+----------------------------------------+
| <-  Settings                           |
+----------------------------------------+
| (!) Background activity is switched on |
|     but not running.      [ Start now ]|
+----------------------------------------+
| [i] Pages and display                  |
|     12 sp text, refresh every 2 s      |
| [w] Live widgets                       |
|     On · 3 widgets placed              |
| [n] Notifications                      |
|     Status-bar value on · Readout off  |
| [b] Background activity                |
|     Running · every 2 s                |
| [k] Permissions and Shizuku            |
|     5 of 8 granted · Shizuku connected |
| [d] DNS and names                      |
|     DNS monitor off                    |
| [j] Event journal                      |
|     9 sources on                       |
| [a] About                              |
|     Version 0.2.0                      |
+----------------------------------------+
```

### 6.3 Pages and display

```
+----------------------------------------+
| <-  Pages and display                  |
+----------------------------------------+
| Refresh interval                       |
| [ 1 s ][ 2 s ][ 5 s ][ 10 s ]          |
| Shell tables refresh every 5 s at most.|
|                                        |
| Text size                      12 sp   |
| 8 ----o---------------------- 20       |
| [user@phone ~]$ cat /proc/meminfo      |
|                       [ Reset to 12 ]  |
|                                        |
| Banner on the sys page          [ on ] |
| Open on the last page           [off ] |
|                                        |
| Pages                              >   |
| 11 shown, 0 hidden                     |
+----------------------------------------+
```

### 6.4 Notifications

```
+----------------------------------------+
| <-  Notifications                      |
+----------------------------------------+
| Status-bar value               [ on ]  |
| Show one live number in the status bar.|
|  Value            CPU usage        >   |
|  Preview          [37] dark [37] light |
|  Invert when critical          [ on ]  |
|  Lock screen      Hide             >   |
|  Android notification settings     >   |
|                                        |
| Permanent readout              [ off ] |
| Show chosen values in a notification.  |
|                                        |
| If the icon does not show          v   |
+----------------------------------------+
```

Status bar and shade (type a, type b on):

```
Status bar:   [37] [>_]  ....     wifi sig bat
Shade, collapsed:
+----------------------------------------+
| (37) SR Monitor                    v   |
| CPU usage 37 %                         |
+----------------------------------------+
| (>_) SR Monitor                    v   |
| bat 74 % · mem 61 % · cpu 37 %         |
| net 1.2 MB/s · temp 31 °C              |
+----------------------------------------+
Shade, expanded (type b):
+----------------------------------------+
| (>_) SR Monitor                    ^   |
| Battery         74 %   31.2 °C         |
| Memory          61 %                   |
| CPU             37 %                   |
| Network         1.2 MB/s down          |
| [ Settings ]        [ Switch off ]     |
+----------------------------------------+
```

### 6.5 Widget configure (tab "Colours")

```
+----------------------------------------+
| X   Gauge widget            [ Add ]    |
+----------------------------------------+
|        +------------+                  |
|        |   ( 100% ) |  preview         |
|        |     bat    |                  |
|        +------------+                  |
+----------------------------------------+
|  Values  | *Colours* | Layout          |
+----------------------------------------+
| Preset  (Breeze dark) (Light) (Black)  |
| Background        [#232627]            |
| Text              [#FCFCFC]            |
| Accent            [#3DAEE9]            |
| Colour by state             [ on ]     |
| Low contrast: text may be hard to read.|
+----------------------------------------+
```

### 6.6 Permissions and Shizuku

```
+----------------------------------------+
| <-  Permissions and Shizuku            |
+----------------------------------------+
| Permissions                            |
| Usage access           [x] Granted     |
|   screen time, traffic, app sizes      |
| Notification access    Not granted     |
|   notification events, now playing     |
|                        [ Grant ]       |
| Location               Not granted     |
|   gps, wi-fi names, serving cell       |
|                        [ Grant ]       |
| Show notifications     [x] Granted     |
| Take a permission back             >   |
|                                        |
| Shizuku (optional)                     |
| (stepper, see 2.8)                     |
+----------------------------------------+
```

### 6.7 List of states

| Screen or part | State | What the user sees |
|---|---|---|
| Whole app | First start | All background features off. No consent. Settings list shows no warning card. |
| Settings list | Feature switched on, service not running | Warning card with "Start now". |
| Live widgets | Off | Switch off. Text "Widgets show a message until you switch on". The list of placed widgets shows the widgets with the badge "Off". |
| Live widgets | Empty | "No widget placed yet" with the three "Add" buttons. |
| Live widgets | Launcher cannot pin | The "Add" buttons are hidden. The help text shows. |
| Widget (home screen) | Off | "Widgets are off · tap to switch on" |
| Widget (home screen) | Paused | "Widgets paused · tap to open SR Monitor" |
| Widget (home screen) | Value missing | `--` |
| Configure | Loading | The preview shows a placeholder with a small progress indicator for under 1 s. |
| Configure | Value needs permission | Row state line and button "Allow" (3.3). |
| Configure | Value needs Shizuku, Shizuku missing | "Needs Shizuku. Shows -- until it connects." and button "Set up". |
| Configure | Shizuku stopped | "Shizuku is not running." and button "Open Shizuku". |
| Configure | Maximum reached | Other checkboxes disabled and a message. |
| Configure | Low contrast | A hint under the preview. |
| Configure | Cancel | The widget is removed by the system. |
| Notifications | Permission missing (Android 13 and newer) | Both cards show "Notifications are blocked" and a button "Allow". Switches turn on only after the permission. |
| Notifications | Channel hidden in Android settings | State line "Hidden in Android settings" and a button. |
| Notifications | Value cannot show in an icon | Row disabled with the reason. |
| Notifications | Value has no data | The icon shows `--`. The title says "CPU usage not available". |
| Notifications | Shizuku missing (value `cpu`) | The picker row says "Needs Shizuku". The icon shows `--` until it connects. |
| Notifications | Dismissed by the user (Android 14 and newer) | The type is off. A snackbar shows at the next visit. |
| Background activity | Off | "Off. Switch on a feature to start." |
| Background activity | Running | "Running · every 2 s" and the list of features. |
| Background activity | Stopped by the user or the system | "Switched on, not running" and "Start now". |
| Background activity | Wake lock on | A line "Wakes the phone each minute. Costs battery." |
| Background activity | Battery restricted | Row "Unrestricted battery use" shows "Restricted" and a button. |
| Background activity | Offline | Not relevant. Nothing in these features needs the network. |
| Permissions | Granted | A check icon and the word "Granted". |
| Permissions | Denied once | Button "Grant" asks again. |
| Permissions | Denied permanently | Button "Open Android settings". |
| Shizuku | Not installed | Step 1 is the next step. |
| Shizuku | Installed, not running | Step 2 is the next step. |
| Shizuku | Running, not allowed | Step 3 is the next step. |
| Shizuku | Connected | All steps "Done". |
| Shizuku | Helper failing | A button "Restart helper". |
| DNS and names | VPN consent needed | The system VPN dialog opens after the switch. If the user refuses, the switch goes back to off. |
| DNS and names | Another VPN active | "Not running. Another VPN may have taken over." |
| DNS and names | Private DNS set | A warning card and a button for network settings. |
| Event journal | Source needs something missing | An inline line and a button. |
| Pages | Last page left | The last switch is disabled with the reason. |
| Whole settings | Large font (200 %) | Rows grow. Segmented buttons change to a list. No cut-off key text. |
| Whole settings | Landscape or tablet | One column, 600 dp wide, centred. |

---

## 7. Implementation notes for the developer

- Package: new `ui/settings/` (`SettingsActivity`, `SettingsTheme`, one file per category), `ui/widgetconfig/` for the configure screen
  (the activity class `WidgetConfigActivity` and its manifest entry keep their names).
- State: read `MonitorPrefs` from the settings store as a `StateFlow`. Change settings through one function, as today in `Conf.apply`.
  Move `ShizukuBridge` access to `SrmApp` (already in the widget plan), so settings and the service share it.
- New code in the service: `StatusIcon.kt` (pure function `iconText(metric, value): String?` with unit tests, and the bitmap renderer),
  two notification builders, the anchor rule, the delete intent, the channel state watcher.
- New or changed prefs (report to the orchestrator, no change made here):
  `backgroundAccepted` (reads the old key `widgetsAccepted`), `consentVersion`, `statusValueOn`, `statusMetric`, `statusInvertCritical`,
  `statusLockShow`, `readoutOn`, `readoutLock` (enum), and `notifyMetrics` for the readout. A migration: a user with `widgetsOn` gets `readoutOn = true`
  and the old `notifyMetrics` and lock setting.
- New back-end calls: `History.clear()`, the channel state reader, the service state for the status card.
- Tests: unit tests for `iconText`, the prefs migration, the anchor rule, and the contrast helper. A Compose UI test for the consent flow
  and the order of the values list. Manual tests: TalkBack walk-through, font scale 2.0, display size largest, dark and light, Android 8, 13, 14 and 16 images.
- Update after the build: `CLAUDE.md` (widget exception and the gear), `docs/MANUAL.md` sections 9 to 11, `docs/BRIEF.md` section 5,
  `README.md`, the fastlane text, and the debug extras (`--es settings <route>`).
- Visual check: take screenshots with the debug extra and `adb exec-out screencap -p`. Do not drive the UI with `input tap`.

---

## 8. Open questions for the owner, with recommendations

| # | Question | Recommendation |
|---|---|---|
| 1 | Does the terminal `conf` tab go away completely? | Yes. Keep only "Copy settings as text" in About. |
| 2 | Dynamic colour or the fixed Breeze scheme? | Fixed Breeze scheme, light and dark from the system. It is a small change to turn dynamic colour on later. |
| 3 | One consent for widgets, status-bar value and readout? | Yes, with a version number and a short block for each feature. |
| 4 | When both types are on, show two notifications or merge them into one? | Two. The owner wants one channel for each type. The merged option would give less clutter but one switch for both. |
| 5 | Which values may the status-bar icon show? | Percent values and whole-degree temperatures only (8 values). Others in version 2. |
| 6 | Show 100 as three squeezed digits? | Yes, after a prototype test. If it is not readable, show `99` and put "100 %" in the title. |
| 7 | Invert the icon at the critical level (the only state signal in a mono mask)? | Yes, default on, with a switch. |
| 8 | Should the icon cycle through several values? | No in version 1. It adds a timing setting and makes the icon hard to read. |
| 9 | Lock screen: three choices for the readout and two for the status-bar value (needs new prefs)? | Yes. The default stays "Hide" for both. |
| 10 | A swipe on the anchor notification (Android 14 and newer): switch that type off? | Yes. It respects the user's action. The user can switch it on again in one tap. |
| 11 | A tap on a notification: open the page of the value, or settings? | Open the page. Add an action "Settings" in the expanded view. |
| 12 | One update interval for all features, or one for each? | One, in Background activity. Default 2 s as decided. For an icon alone, a 5 s interval is enough. The owner may want a lower default when only type a is on. |
| 13 | Add "Add widget" buttons that use `requestPinAppWidget`? | Yes, with a text fallback. |
| 14 | Add "Delete history" in Background activity? | Yes, with a confirm dialog. It needs a new back-end function. |
| 15 | Two-pane settings on tablets? | No. One centred column of 600 dp. |
| 16 | Search in settings? | No. There are 8 categories. |
| 17 | Should a selected value that needs Shizuku stay selectable when Shizuku is missing? | Yes, with a clear state line. The user may set it up later. |
| 18 | Which OEM phones can the owner test? | At least the Xiaomi or Samsung, if the owner has one. Without one, put the OEM warning in the release notes. |

## 9. Decisions of the owner (2026-12-01)

1. The `conf` tab goes. About gets "Copy settings as text".
2. Fixed Breeze colour scheme, light and dark from the system. No dynamic colour.
3. One consent for all background features, with a version number. `wake_lock` keeps its own warning.
4. Two notifications when both types are on, each with its own channel.

All other open questions in section 8 use the recommendation of this spec.
