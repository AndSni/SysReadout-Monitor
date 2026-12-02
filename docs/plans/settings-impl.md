# Implementation plan: native settings, widget configure screen, notifications, and the graph range fix

Branch: `feature/widgets` (based on 405d20c and 6d08899). Version stays 0.2.0, versionCode 6.
Language: ASD-STE100 Simplified Technical English.

---

## 0. Summary

- I split the work into 8 phases (0 to 7). Each phase is one commit. Each commit passes `./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest`.
- I changed the suggested split for three reasons:
  1. The graph bug fix is phase 0. It is small and does not depend on the other work.
  2. The settings screen is two phases (2 and 3), so that each review stays small. The `conf` tab stays until phase 4. Both write the same `MonitorPrefs` through `SrmApp.updatePrefs`, so they do not conflict.
  3. The consent screen moves into phase 4, with the removal of `conf`. If `ConfDialog.DISCLAIMER` goes before a new consent screen exists, there is a commit where nobody can switch widgets on with consent. That state is not valid.
- No new app dependency. Do not add `navigation-compose`, `material-icons-extended`, Robolectric or Compose UI test libraries. All new logic goes into pure Kotlin objects that have JVM unit tests.
- Do not use `adb shell input tap` or `input swipe` in any test. Every state is reached through a debug-only intent extra, `am start` of an exported activity, `dumpsys`, or `cmd statusbar`.

---

## 1. The graph range bug (phase 0)

**Symptom.** The graph widget shows "6%–7%" under the graph, while the current value at the top is "3%".

**Cause** (in `widget/WidgetRender.kt`, `WidgetDraw.graph`, the block `// Bottom: min–max of each line.`):

```kotlin
val mm = RenderMath.minMax(series.getOrNull(i)?.values ?: FloatArray(0)) ?: return@forEachIndexed
```

- The top line shows `values[i]`, which is the raw sample from this tick.
- The min–max uses only `series.values`. These are averages, not raw samples:
  - 15 min window: `RecentRing.buckets` averages the samples in each 5 s bucket. At a 2 s interval, the newest sample is averaged with 1 or 2 others.
  - 1 h, 6 h and 24 h windows: `MinuteRing.record` averages all samples in one minute. At 2 s, that is up to 30 samples. The current minute's slot is the running average, so a dip to 3 % in this minute shows as about 6 %.
  - 6 h and 24 h windows: `RenderMath.downsample` averages again when the window has more points than `size.width / 2`.
- So a short dip or spike never reaches min or max. The current value can be outside the printed range.
- The same cause affects `RenderMath.range` (the y axis of graphs that do not use 0 to 100). There, the line can be clamped at the edge of the plot.

**Fix.**

1. Change `RenderMath.minMax(values: FloatArray)` to `minMax(values: FloatArray, current: Double? = null): Pair<Float, Float>?`. Include `current` when it is not null and not NaN. If the series is empty and `current` exists, return `current to current`.
2. Change `RenderMath.range(values, metric)` to `range(values, metric, current: Double? = null)` and use the same rule. The 0 to 100 percent case does not change.
3. In `WidgetDraw.graph`, pass `values.getOrNull(i)` to both calls.
4. Update the KDoc: "Min and max of the line in the window and the current value."
5. Optional, later: store a per-minute min and max in `MinuteRing` (file format version 2). This gives true extremes for long windows. It is out of scope now. Write it in the plan file as a follow-up.

**Tests** (`WidgetRenderTest`):

- `minMaxIncludesTheCurrentValue`: series `[6, 7, NaN]`, current 3.0 gives `3f to 7f`. Current 9.0 gives `6f to 9f`.
- `minMaxWithOnlyTheCurrentValue`: empty series, current 5.0 gives `5f to 5f`. Empty series with null gives null.
- `minMaxIgnoresNaNCurrent`.
- `rangeIncludesTheCurrentValue` for `BAT_TEMP` (not a percent metric).

---

## 2. Decisions this plan makes where the specification is silent or wrong

Give these items to the owner with the plan. Each one has a default that the plan uses.

| # | Item | Plan default |
|---|---|---|
| D1 | Default `statusMetric` | `mem`. It needs nothing, it fits the icon, and the system already shows the battery. |
| D2 | Old 0.2.0 disclaimer and the new consent version | An old acceptance counts as `consentVersion = 1`. 0.2.0 was not released, so only test installs have it. |
| D3 | Swipe of the minimal "service" notification (only widgets on) | No action. The service keeps running. Widgets stay on. This is not a "type" in spec 4.6. |
| D4 | Notification permission when the user switches on widgets only | Do not ask (spec 5.2 asks only for notification features). This changes the current 0.2.0 behaviour. |
| D5 | Compose UI tests from spec section 7 | Not added. They need new test dependencies and a device. The consent flow and the values order use pure reducers with JVM tests. |
| D6 | Preview in the configure screen | Use `RemoteViews.apply()` on the real `RemoteViews` from a refactored `WidgetRenderer`. This works for all three kinds. A bitmap-only preview cannot show the digits widget. |
| D7 | `SettingsActivity` from adb | It is not exported. In debug builds, `MainActivity --es settings <route>` forwards to it. |

Report these errors in the specification (see section 6 for the tests):

- **Spec 4.2, the `service` channel at importance MIN.** Android raises the channel of a foreground-service notification from MIN to LOW (`NotificationManagerService` corrects a MIN channel for FGS notifications). So the "widgets only" anchor shows the app icon in the status bar. Plan: create the channel at LOW, state this in the MANUAL, and check it on the emulator.
- **Spec 4.6, "Only the anchor notification can be swiped away. Other ongoing notifications stay."** On Android 14 and newer, the user can dismiss all `FLAG_ONGOING_EVENT` notifications. The exceptions are the lock screen and "Clear all". Plan: put a delete intent on both type a and type b.
- **Spec 3.7, the "Add" buttons.** When a widget is pinned with `requestPinAppWidget`, the launcher usually does not start the configure activity. The widget gets the defaults. The help text must say "Tap Edit to change it".

---

## 3. Phase overview

| Phase | Content | Agent | Size |
|---|---|---|---|
| 0 | Graph min–max fix | junior-programmer | S |
| 1 | Prefs model, migration, consent model, service predicate | senior-programmer | M |
| 2 | Settings foundation: theme, route stack, gear, deep links, Display, Pages, About, copy as text, debug `settings` extra | senior-programmer (plumbing), then ui-ux-designer (screens) | L |
| 3 | Settings: Permissions and Shizuku, DNS and names, Event journal; shared grant flows | ui-ux-designer, senior-programmer for `Grants` | M |
| 4 | Background group: Live widgets, Background activity, Notifications (readout only), consent screen; remove `Page.CONF` and all conf code | senior-programmer (removal, controller), ui-ux-designer (screens) | L |
| 5 | Native widget configure activity with live preview | ui-ux-designer, senior-programmer for the renderer refactor and the preview data | L |
| 6 | Notifications: channels, anchor rule, status-bar icon, readout layout, lock screen, channel state, delete intent | senior-programmer, ui-ux-designer for the Notifications screen | L |
| 7 | Docs, debug extras, final verification | junior-programmer (docs), senior-programmer (verification) | M |

For every phase:

- Before `./gradlew`, run `export JAVA_HOME=~/.gradle/jdks/eclipse_adoptium-21-amd64-linux.2`.
- After the checks pass, install on emulator-5554 and do the phase checks.
- Make one commit, with the `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` trailer. Do not push.

Paths below are relative to `app/src/main/java/com/asnidev/sysreadoutmonitor/` unless they start with `app/`, `docs/` or `metadata/`.

---

## Phase 0: graph min–max fix

- **Agent:** junior-programmer.
- **Read:** `widget/WidgetRender.kt`, `widget/History.kt`, `widget/Widgets.kt` (`series`), `app/src/test/.../widget/WidgetRenderTest.kt`.
- **Change:** `widget/WidgetRender.kt` (`RenderMath.minMax`, `RenderMath.range`, `WidgetDraw.graph`). See section 1.
- **Tests:** the four tests in section 1.
- **Emulator:**
  - `adb shell appwidget grantbind --package com.sysreadoutmonitor.app`
  - `am start -n com.sysreadoutmonitor.app/com.asnidev.sysreadoutmonitor.widget.DebugWidgetHost --es graph clock --ei window 60`
  - `am start -n .../MainActivity --es widgets on`
  - Take a screenshot with `adb exec-out screencap -p`.
- **Acceptance:** The printed range always contains the printed current value. Check 10 screenshots over 1 minute with `clock` or `cpu`. All existing tests pass.

---

## Phase 1: prefs model, migration and the consent model

- **Agent:** senior-programmer.
- **Read:** `data/MonitorPrefs.kt`, `data/SettingsStore.kt`, `SrmApp.kt`, `page/Conf.kt`, `page/ConfSampler.kt` (section `widgets`), `MonitorViewModel.kt` (`setWidgets`), `widget/WidgetService.kt`, `widget/BootReceiver.kt`, `widget/Widgets.kt` (`refreshNow`), `page/Page.kt`, `app/src/test/.../page/ConfTest.kt`, `PageTest.kt`.

### Change `data/MonitorPrefs.kt`

New and changed fields. Keep the old JSON keys where the meaning stays the same.

| Field | JSON key | Default | Note |
|---|---|---|---|
| `backgroundAccepted: Boolean` | `backgroundAccepted` (reads old `widgetsAccepted`) | false | One consent for all background features. |
| `consentVersion: Int` | `consentVersion` | 0 | `CONSENT_VERSION = 1` constant. |
| `consentAt: Long` | `widgetsConsentAt` (same key) | 0 | Install time of the consent. Rename only the Kotlin property. |
| `consentAcceptedMs: Long` | `consentAcceptedMs` | 0 | Wall-clock time, for "accepted on 2026-12-01". |
| `widgetsEnabled` | same | false | Unchanged. |
| `widgetIntervalSec`, `widgetWakeLock` | same | 2, false | Unchanged. They now apply to all background features. |
| `readoutOn: Boolean` | `readoutOn` | false | Type b. |
| `notifyMetrics` | same | `bat, mem, clock` | The readout values. |
| `readoutLock: ReadoutLock` | `readoutLock` | `HIDE` | Enum `HIDE`, `NO_VALUES`, `SHOW`. |
| `statusOn: Boolean` | `statusOn` | false | Type a. |
| `statusMetric: String` | `statusMetric` | `mem` | See D1. |
| `statusInvertCritical: Boolean` | `statusInvertCritical` | true | |
| `statusLock: StatusLock` | `statusLock` | `HIDE` | Enum `HIDE`, `SHOW`. |
| `dismissedNotice: String` | `dismissedNotice` | `""` | `status` or `readout`. Settings shows a snackbar once, then clears it. |
| `widgetMapAt` | same | 0 | Unchanged. |

Removed fields. `fromJson` reads them only for migration. `toJson` never writes them.

- `widgetsAccepted`
- `widgetLockHide`

New derived values:

- `consentCurrent: Boolean = backgroundAccepted && consentVersion >= CONSENT_VERSION`
- `anyFeatureOn: Boolean = widgetsEnabled || readoutOn || statusOn`
- `serviceWanted: Boolean = backgroundAccepted && anyFeatureOn`. Features that run keep running after a version change until the user switches something (spec 5.3).
- Keep `widgetsOn = backgroundAccepted && widgetsEnabled`. The renderer and the widget messages use it.

`forInstall(installedAt)`:

- If (`backgroundAccepted` or any feature is on) and `consentAt != installedAt`, set `backgroundAccepted = false`, `consentVersion = 0`, `consentAt = 0`, `consentAcceptedMs = 0`, `widgetsEnabled = false`, `readoutOn = false` and `statusOn = false`.
- Keep the values, the lock modes and the interval.

`fromJson` cleanup:

- Remove `"conf"` from `order` and `hidden`.
- If `lastPage == "conf"`, set it to `""`.
- Unknown enum strings give the default.

Migration in `fromJson`:

- When the key `consentVersion` is absent, the file is from 0.1.x or 0.2.0. Apply section 5.
- When the key is present, read only the new keys.
- `fromJson(toJson(x)) == x` must be true for all x.

### New file `data/Consent.kt` (pure)

```kotlin
enum class Feature { WIDGETS, STATUS, READOUT }
sealed interface SwitchResult { data class Applied(val prefs: MonitorPrefs) : SwitchResult; data class NeedsConsent(val feature: Feature) : SwitchResult }
object Consent {
  fun switch(p: MonitorPrefs, f: Feature, on: Boolean): SwitchResult // off always Applied; on needs consentCurrent
  fun accept(p: MonitorPrefs, f: Feature, installedAt: Long, nowMs: Long): MonitorPrefs // sets consent and switches f on
  fun withdraw(p: MonitorPrefs): MonitorPrefs // all three off, consent cleared; values, lock modes, history and widget prefs kept
}
```

### Other changes in phase 1

- `page/Conf.kt` and `page/ConfSampler.kt` are a temporary bridge. They go in phase 4.
  - `ConfAction.Widgets` switches `widgetsEnabled` and `readoutOn` together. This keeps 0.2.0 behaviour.
  - `ConfAction.WidgetLockScreen` toggles `readoutLock` between `HIDE` and `NO_VALUES`.
  - The `lock_screen` line shows `hide` or `system`.
- `MonitorViewModel.setWidgets`: use `Consent.accept` and `Consent.switch`.
- `widget/WidgetService.kt`:
  - Use `serviceWanted` instead of `widgetsOn` in `run()`.
  - `ACTION_STOP` uses `Consent.switch(...)` to switch all three off.
  - The notification text is the summary when `readoutOn`. Otherwise it is "SR Monitor live widgets are on".
  - Map `readoutLock` to the visibility: `HIDE` is SECRET, `NO_VALUES` is PRIVATE with a public version, `SHOW` is PUBLIC.
  - Read only the readout metrics when `readoutOn`.
- `widget/BootReceiver.kt`, `widget/Widgets.kt` (`refreshNow`) and `MonitorViewModel.init`: use `serviceWanted`.
- `SrmApp.onCreate`: change the log condition to compare `backgroundAccepted`.
- `page/Page.kt`: `arrange` must never return an empty list. If everything is hidden, return `[SYS]`. CONF stays in this phase.

### Tests

- New `app/src/test/.../data/MonitorPrefsTest.kt`. Move the prefs tests from `ConfTest` here.
  - Round trip with all new fields.
  - 0.1.4 fixture: a real JSON string with `intervalSec`, `order`, `hidden`, `lastPage: "conf"`, `textSp` and the `ev*` keys. It gives defaults for all background fields, and `lastPage` becomes `""`.
  - 0.2.0 fixture with widgets on: `readoutOn = true`, `consentVersion = 1`, `readoutLock` from `widgetLockHide`, and `consentAt` kept.
  - 0.2.0 fixture, accepted, widgets off: accepted, `readoutOn = false`.
  - 0.2.0 fixture, not accepted, `widgetsEnabled: true` (debug state): `serviceWanted` is false.
  - `forInstall` on another install clears all three features and the consent.
  - Idempotence: `fromJson(toJson(fromJson(old))) == fromJson(old)`.
  - `"conf"` is removed from `order` and `hidden`.
  - An unknown `readoutLock` string gives `HIDE`.
- New `ConsentTest.kt`:
  - Switch-on without consent gives `NeedsConsent`.
  - Switch-on with consent gives `Applied`.
  - Off always gives `Applied`.
  - `accept` sets the version, `consentAt` and `consentAcceptedMs`.
  - `withdraw` keeps `notifyMetrics`, `statusMetric` and `widgetIntervalSec`.
  - Version 0 with `backgroundAccepted` (impossible after migration) needs consent.
- `PageTest`: everything hidden gives `[SYS]`.
- `ConfTest`: update to the new names.

### Emulator

- Install over an existing 0.2.0 test install with widgets on. The service keeps running. The notification keeps its values.
- Run `adb shell run-as com.sysreadoutmonitor.app cat files/datastore/srm.preferences_pb | strings` and check the new keys.

### Acceptance

- No user-visible change for 0.1.4 users.
- 0.2.0 test installs keep the widgets and the notification on.
- All the tests above pass.

---

## Phase 2: settings foundation

- **Agents:** senior-programmer first (routes, activity, view model, deep links, theme tokens). Then ui-ux-designer (components and screens). One commit.
- **Read:** `docs/plans/settings-ux.md` sections 2.1 to 2.7, 2.9, 6.1 to 6.3. Also `ui/TabStrip.kt`, `ui/MonitorScreen.kt`, `ui/Breeze.kt`, `MainActivity.kt`, `MonitorViewModel.kt`, `page/Conf.kt` (page order logic), `page/ConfSampler.kt` (about texts), `app/src/main/res/values/themes.xml`, `AndroidManifest.xml`.

### Create

- `ui/settings/SettingsActivity.kt`.
  - `ComponentActivity`. Use `enableEdgeToEdge()` with `SystemBarStyle.auto`.
  - Read `EXTRA_SETTINGS_ROUTE` and `EXTRA_FEATURE` in `onCreate` and `onNewIntent`.
  - `companion fun intent(context, route, feature)`.
  - `companion fun pendingIntent(context, requestCode, route, feature)` uses `TaskStackBuilder`: `MainActivity`, then `SettingsActivity`, with `FLAG_IMMUTABLE`.
- `ui/settings/Routes.kt` (pure).
  - Enum `Route(path, parent)` for: `""`, `display`, `display/pages`, `widgets`, `notifications`, `notifications/status`, `notifications/status/value`, `notifications/readout`, `notifications/readout/values`, `background`, `background/consent`, `access`, `access/shizuku`, `dns`, `journal`, `about`, `about/font`.
  - `Route.parse(String?)`: an unknown route gives the root.
  - `stackFor(route)` gives the list from the root down to the route.
- `ui/settings/SettingsNav.kt`.
  - `rememberSaveable` list of paths, with push and pop.
  - `BackHandler` pops. Back on the root calls `finish()`.
- `ui/settings/SettingsViewModel.kt` (`AndroidViewModel`).
  - `prefs` and `widgets` come from `SrmApp`.
  - `update(transform)`.
  - The Shizuku bridge is acquired in `init` and released in `onCleared`.
  - `resumed()` recomputes the access states.
- `ui/settings/SettingsTheme.kt`. Fixed light and dark `ColorScheme` with the values in spec 2.5. No dynamic colour. Use `isSystemInDarkTheme()`.
- `ui/settings/Contrast.kt` (pure). WCAG relative luminance and `ratio(a: Int, b: Int)`. The configure screen also uses it.
- `ui/settings/Components.kt`.
  - `SettingsScaffold` (TopAppBar with Up, a centred column of 600 dp maximum, a snackbar host).
  - `CategoryRow`, `SwitchRow` (`Modifier.toggleable`, `Role.Switch`, merged semantics).
  - `SegmentedRow`. It changes to a radio dialog when `LocalDensity.current.fontScale > 1.3`.
  - `SliderRow` with `stateDescription`.
  - `SectionHeader` with `heading()`.
  - `StatusWord` (an icon plus a word, never colour alone).
- `ui/settings/CategoryList.kt`. The 8 rows of spec 2.6 with supporting text. Rows 2 to 4 show "Available in a later step" until phase 4. The status card stays hidden until phase 4.
- `ui/settings/DisplayScreen.kt`: refresh segmented row, text-size slider with a Hack sample line and "Reset to 12", banner switch, remember-page switch, "Pages" row.
- `ui/settings/PagesScreen.kt`.
  - One row per page: drag handle, name, switch.
  - Visible "Move up" and "Move down" buttons in "Edit order" mode.
  - `customActions` "Move up" and "Move down".
  - The switch of the last shown page is disabled, with the text "At least one page must show."
  - Snackbar "Page hidden" with "Undo".
- `page/PageOrder.kt` (pure). Move `Conf.order`, the `MovePage` logic and the `TogglePage` logic here. Add `canHide(prefs, page)` (false for the last shown page) and `move(prefs, page, toIndex)` for drag.
- `ui/settings/AboutScreen.kt`: Version (with "debug"), Licence, Forked from (link), Font licence (route `about/font` shows `assets/licenses/Hack-LICENSE.md`), Libraries, Manual (link), Privacy paragraph, "Copy settings as text".
- `ui/settings/SettingsText.kt` (pure). `confText(prefs, widgets: Map<Int, WidgetPrefs>, version: String): String` writes `key = value` lines in `[section]` groups. Copy it with `ClipboardManager`.
- `app/src/main/res/values-night/themes.xml` and `values/themes.xml`: a new `Theme.SRMonitor.Settings` with light and night parents (`android:Theme.Material.Light.NoActionBar` and `android:Theme.Material.NoActionBar`), the window background `#FCFCFC` or `#232627`, and transparent bars.

### Change

- `ui/TabStrip.kt`.
  - A `Row` with the `LazyRow` at `weight(1f)`, a 1 dp separator, then an `IconButton` with `Icons.Filled.Settings`, 48 x 48 dp, `contentDescription = "Settings"`, a 2 dp `Breeze.foregroundIntense` focus ring, and a new `onSettings` callback.
  - First, check that the icon is in `material-icons-core`: run `./gradlew :app:dependencies --configuration debugRuntimeClasspath | grep material-icons`. The Gradle cache has `material-icons-core-android:1.7.6`. If it is not on the classpath, copy one vector drawable. Never add `material-icons-extended`.
- `ui/MonitorScreen.kt`: pass `onSettings`.
- `MainActivity.kt`.
  - `onSettings` starts `SettingsActivity`.
  - Debug extra `--es settings <route> [--es feature <f>]` forwards to `SettingsActivity` (D7).
- `AndroidManifest.xml`: `SettingsActivity` with `exported="false"`, `parentActivityName=".MainActivity"`, `theme="@style/Theme.SRMonitor.Settings"`, a label, and no `configChanges` (it follows the system font and theme by restarting).
- `page/Conf.kt`: delegate to `PageOrder`.

### Tests

- `RoutesTest`: parse, unknown route, `stackFor`.
- `PageOrderTest`: move the `ConfTest` page tests here; add tests for the last page and for drag `move`.
- `ContrastTest`: known pairs (`#FFFFFF`/`#000000` = 21). Every text pair of both schemes is at least 4.5. Primary on surface is at least 3.
- `SettingsTextTest`: stable keys, no secrets, the widget lines.

### Emulator

- `am start -n com.sysreadoutmonitor.app/com.asnidev.sysreadoutmonitor.MainActivity --es settings display` and the other routes. Take a screenshot each time.
- Light and dark: `adb shell cmd uimode night yes` and `night no`.
- Font scale: `adb shell settings put system font_scale 2.0`, then `1.0`.
- `adb shell wm density 560` and `300`, then `wm density reset`.
- Predictive back: test at target 36 with the gesture by hand (the owner does this).

### Acceptance

- The gear is visible on every page and does not scroll.
- Back from the category list returns to the same page.
- The refresh, text-size, banner, remember-page and page order settings change the terminal pages. The `conf` page shows the same values.
- All screens pass a TalkBack check by the owner.
- At 200 % font, no key label is cut off.

---

## Phase 3: Permissions and Shizuku, DNS and names, Event journal

- **Agents:** senior-programmer for `ui/Grants.kt`. Then ui-ux-designer for the screens.
- **Read:** `MainActivity.kt` (`grant`, `runtime`, `notificationAccess`, `shizuku`, `dnsMonitor`), `page/Env.kt` (`missing`), `page/ConfSampler.kt` (`access`, `shizuku`, DNS texts), `monitor/ShizukuBridge.kt`, `monitor/ShizukuSetup.kt`, `log/ProbeCatalog.kt` (`Access`), `monitor/DnsVpnService.kt`, `monitor/Dns.kt` (`DnsLog`), spec 2.6 (sections 5 to 7), 2.8, 6.6.

### Create

- `ui/Grants.kt`. A class that a `ComponentActivity` creates in `onCreate`.
  - It registers the launchers: multiple permissions, `POST_NOTIFICATIONS`, VPN consent.
  - It gives `grant(access)`, `notificationAccess()`, `usageAccess()`, `appSettings()`, `channelSettings(id)`, `vpn(on)`.
  - It keeps the "asked" set. On the second refusal, the button changes to "Open Android settings".
  - `MainActivity` and `SettingsActivity` both use it. Later the configure activity uses it too.
- `ui/settings/AccessState.kt` (pure plus a thin reader).
  - `data class AccessRow(access, granted, blockedForever)`.
  - Add a row for `POST_NOTIFICATIONS` (on API 32 and older, it shows the result of `areNotificationsEnabled()`).
  - Text "N of 8 granted".
- `ui/settings/AccessScreen.kt`: rows with title, "used for" text, status word, and a tonal "Grant" button. A "Take a permission back" row. Check the states again in `onResume`.
- `ui/settings/ShizukuCard.kt`.
  - A stateless composable with parameters `state`, `isSui` and callbacks.
  - It has the stepper of spec 2.8: Done, Next or Locked, each as an icon plus a word.
  - "How to start it" expands.
  - Step 4 calls `ShizukuSetup.usage` and `ShizukuSetup.notifications`.
  - The configure screen reuses it in a bottom sheet in phase 5.
- `ui/settings/ShizukuSteps.kt` (pure). `steps(state): List<StepState>` and `statusWord(state)`.
- `ui/settings/DnsScreen.kt`: the DNS monitor switch (VPN consent through `Grants`), a "What this does" card, the states (on, running, another VPN, private DNS with a button for network settings), and the reverse DNS switch.
- `ui/settings/JournalScreen.kt`: a card with 8 source switches, a Logcat card with a dependent "Include warnings" switch, and "Show notification titles". `evNotif` shows "Needs notification access" and "Grant". `evDns` shows "Needs DNS monitor" and a link to `dns`.

### Change

- `MainActivity.kt`.
  - Use `Grants`.
  - In `shizuku()`, the guide case opens `SettingsActivity.intent(this, "access/shizuku")` instead of `vm.jump(Page.CONF, ...)`.
- `term/Tap.kt`: add `data class Settings(val route: String) : Tap`.
- `page/NetSampler.kt` (line 127) and `page/JournalSampler.kt` (line 250): change `Tap.Goto(Page.CONF)` to `Tap.Settings("dns")`.
- `MainActivity.onTap`: handle `Tap.Settings`.

### Tests

- `ShizukuStepsTest`: every `ShizukuState` gives the expected steps and word.
- `AccessStateTest`: the count text and `blockedForever` logic (inject the booleans).

### Emulator

- Shizuku running and granted: `--es settings access/shizuku` shows all steps "Done".
- `adb shell kill $(adb shell pidof shizuku_server)`, then take a screenshot. It shows "Installed, not running" and step 2 is "Next". Start Shizuku again with the `libshizuku.so` command from CLAUDE.md.
- `pm revoke com.sysreadoutmonitor.app android.permission.READ_PHONE_STATE`, then take a screenshot of `access`.
- The DNS page link on `net` opens `dns`: use `--es page net` and let the owner tap it by hand.

### Acceptance

- Every grant flow works from the settings screen and from the pages.
- The state updates on resume.
- The `conf` page and the settings screen show the same states.

---

## Phase 4: background group, consent screen, and removal of `conf`

- **Agents:** senior-programmer for the controller, `History.clear` and the removal. Then ui-ux-designer for the screens.
- **Read:** spec 2.6 (sections 2 and 4), 3.7, 4.5 (readout card), 5, 6.4, 6.7. Also `MonitorViewModel.kt`, `MainActivity.kt`, `ui/MonitorScreen.kt`, `page/*` that use conf, `widget/WidgetService.kt`, `widget/Widgets.kt`, `widget/History.kt`, `term/Tap.kt`, `term/WrapTest.kt`.

### Create

- `widget/Background.kt`, the one place that starts or stops the service.
  - `fun sync(context)`: if `serviceWanted` and the service does not run, start it. If not `serviceWanted`, stop it and redraw the widgets with `Message.OFF`.
  - `fun setFeature(context, feature, on): SwitchResult` uses `Consent.switch`.
  - `fun accept(context, feature)`.
  - `fun withdraw(context)`.
  - `fun clearHistory(context)`: if the service runs, it clears in the service scope; otherwise it deletes `files/history/`.
  - `WidgetService.running: StateFlow<Boolean>` in the companion. It is set in `onCreate` and `onDestroy`. The status card uses it.
- `History.clear()`: empty the maps and delete the `.bin` and `.tmp` files.
- `ui/settings/ConsentScreen.kt`.
  - A full screen with the text of spec 5.2 and the feature block from `EXTRA_FEATURE`.
  - The buttons are pinned at the bottom.
  - Use the battery numbers from one constant: move `ConfDialog.BATTERY_COST` to `widget/Background.kt` as `BATTERY_COST`, in sentence case.
  - "Accept, switch on" calls `Background.accept`. For STATUS and READOUT on API 33 and newer, it shows the one-line note and then requests `POST_NOTIFICATIONS`. On refusal, it switches the feature back off and shows a snackbar "Notifications are blocked." with the action "Settings".
  - Back and Cancel change nothing.
- `ui/settings/WidgetsScreen.kt`.
  - The live-updates switch (consent flow).
  - Placed widget cards with a small preview (a text summary until phase 5) and "Edit" (opens `WidgetConfigActivity` with the id).
  - "Add digits", "Add gauge" and "Add graph" use `requestPinAppWidget` only when `isRequestPinAppWidgetSupported()` is true. The help text is always visible.
- `ui/settings/BackgroundScreen.kt`.
  - Status card ("Running", "Off", or "Switched on, not running" with "Start now").
  - Feature list.
  - Interval segmented row (2, 5, 10, 30 s).
  - Wake lock switch with an M3 `AlertDialog` that has the old `WAKE_LOCK` text in sentence case.
  - "Unrestricted battery use" row (`PowerManager.isIgnoringBatteryOptimizations`, `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`).
  - OEM help sheet. The dontkillmyapp.com link opens only on tap.
  - History row and "Delete history" with a confirm dialog.
  - Consent row with "Switch off everything and withdraw consent" and a confirm dialog.
- `ui/settings/NotificationsScreen.kt`, phase-4 part only.
  - The "Permanent readout" card: switch (consent flow), "Values" row, "Lock screen" row (3 choices), "Android notification settings" row.
  - The status-bar card is not shown yet.
- `ui/settings/ValuesPicker.kt`. A pure reducer `ValuesPicker.toggle`, `moveUp` and `moveDown` with a maximum, plus the composable.
  - "Selected (n of max)" block with reorder.
  - Groups: Battery, Memory and storage, CPU and temperature, Network, Activity.
  - A state line for each value that needs something.
  - Phase 5 uses it for widgets with max 6, 2 or 1.
- `widget/MetricGroups.kt` (pure). The group of each `Metric`, and `needs(metric)` giving `Access`.

### Delete

- `page/ConfSampler.kt`, `page/ConfDialog.kt`, `page/Conf.kt` (the `Setting` enum and `ConfAction`).
- `app/src/test/.../page/ConfTest.kt`. The tests already moved to `MonitorPrefsTest` and `PageOrderTest`.
- `Page.CONF` in `page/Page.kt`. `arrange` no longer appends CONF. `byTab("conf")` returns null, and all callers already fall back to SYS.
- `Page.CONF -> ConfSampler(env)` in `page/Samplers.kt`.
- `Tap.Conf`, `Tap.WidgetsConsent` and `Tap.ConfigureWidget` in `term/Tap.kt`.
- `vm.dialog`, `conf()`, `setWidgets()` and the use of `ConfDialog` in `MonitorViewModel.kt`. `TermDialog` in `ui/MonitorScreen.kt`. `acceptWidgets`, `askNotifications` and the `dialog` debug extra in `MainActivity.kt`.
- `Env.openLicences` in `page/Env.kt`.

### Change

- `widget/Widgets.kt` `WidgetRenderer.message`: `OFF` uses `SettingsActivity.pendingIntent(context, w.id, "background/consent", "widgets")`. `PAUSED` stays `Widgets.open(..., Page.SYS)`. Remove the `ConfSampler` import.
- `widget/WidgetService.kt`:
  - The content intent opens the page of the first readout value, or `Page.SYS`.
  - Add an action "Settings" (`SettingsActivity.pendingIntent(..., "notifications")`).
- `MainActivity` debug extras.
  - `--es widgets on|off` calls `Background.accept` or `Background.setFeature`. It bypasses the screen, as today.
  - New `--es readout on|off`.
- `MonitorViewModel.init`: `Background.sync(app)` instead of the direct start.
- `term/WrapTest.kt`: change `Page.CONF` to `Page.SCAN`. `PageTest`: remove CONF from the expected lists.
- `CategoryList.kt`: enable rows 2 to 4 and the "Switched on, not running" card. Show the snackbar for `dismissedNotice`.

### Tests

- `ValuesPickerTest`: limit, reorder, keep at least 1 for the gauge, a disabled reason.
- `HistoryTest`: `clear()` deletes the files and empties the rings.
- `BackgroundTest` on the pure parts: map `SwitchResult` to the route to open.
- `PageTest`: no CONF, `arrange` is never empty, an old `order` with `"conf"` works.

### Emulator

- `--es settings background/consent --es feature widgets`: take a screenshot at font scale 1.0 and 2.0.
- `--es widgets on`, then the DebugWidgetHost: the widgets update.
- `--es settings background`: the status card shows "Running".
- `adb shell am stopservice` does not work on a non-exported service. Use `adb shell am force-stop com.sysreadoutmonitor.app`, then open settings: the card shows "Switched on, not running".
- A widget in the OFF state: check the tap target with `adb shell dumpsys appwidget`. The owner taps it by hand.
- `grep -rn "CONF\|ConfSampler\|ConfAction\|ConfDialog" app/src` returns nothing.

### Acceptance

- The `conf` tab is gone. An old `lastPage = conf` opens `sys`.
- Every switch-on without consent opens the consent screen. Accept switches on. Cancel changes nothing.
- "Withdraw" stops the service and keeps the history and the widget settings.
- "Delete history" empties the graphs.

---

## Phase 5: native widget configure activity

- **Agents:** senior-programmer for the `WidgetRenderer` refactor and `PreviewData`. Then ui-ux-designer for the screen.
- **Read:** `widget/WidgetConfigActivity.kt`, `widget/Widgets.kt` (`WidgetRenderer`), `widget/WidgetRender.kt`, `widget/WidgetPrefs.kt`, `widget/MetricReader.kt`, `widget/History.kt`, `widget/DebugWidgetHost.kt`, spec part B (3.1 to 3.6) and 6.5.

### Change

- `widget/Widgets.kt`.
  - Split `WidgetRenderer` into `build(w, data, sizeDp): RemoteViews?` (pure building) and `send` (the cache and the update).
  - The service path does not change in behaviour.
  - `build` takes the size as a parameter. The service reads it from `getAppWidgetOptions`. The preview passes its own size.
- `widget/WidgetConfigActivity.kt`. Keep the class name and the manifest entry. Keep:
  - `setResult(RESULT_CANCELED)` first.
  - `Widgets.kindOf` id check.
  - `filterTouchesWhenObscured`.
  - The Shizuku acquire and release pattern.
  - `allowedNow()` off the main thread.

  Then it hosts the new screen in `SettingsTheme` and uses `Grants`.

### Create

- `ui/widgetconfig/WidgetConfigScreen.kt`.
  - Top bar: close (X), "Digits widget", and a filled "Add widget" or "Save" button. The button is also in a bottom bar when `fontScale > 1.3`.
  - Pinned preview with a two-tone checker background. Its maximum height is 30 % of the window in a short window.
  - Note "Preview. The size depends on your launcher."
  - Notes "<value> shows -- on this phone" and the low-contrast hint.
  - Tabs: Values, Colours, Layout.
- `ui/widgetconfig/WidgetPreview.kt`.
  - `AndroidView` with a `FrameLayout`.
  - Each second, `renderer.build(...)?.apply(context, frame)`, then replace the child.
  - The child is not clickable. Put an empty clickable overlay on top so the preview `PendingIntent`s never fire.
  - The size comes from `getAppWidgetOptions`. If unknown, use 4 x 2 cells (digits, graph) or 2 x 2 (gauge), as dp from `WidgetPreviewSize` (pure).
- `ui/widgetconfig/PreviewData.kt`.
  - Its own `MetricReader` and a local `History(Widgets.historyDir(ctx))`. It reads the disk rings. It records its own 1 s samples. It never calls `save()`.
  - It runs only while STARTED (`repeatOnLifecycle`), on one serial dispatcher.
  - `reader.shizuku` is the bridge while a Shizuku metric is selected.
- `ui/widgetconfig/ColoursTab.kt`.
  - Preset chips.
  - Rows Background, Text, Accent, each with a swatch and the hex value.
  - A bottom sheet with `WidgetPrefs.PALETTE` swatches, 48 dp, named, with a check mark and a thick outline for the selected one.
  - A "Custom" dialog with a hex field and 3 RGB sliders. The error text is "Enter 6 hex digits, for example 3DAEE9".
  - A "Colour by state" switch.
- `ui/widgetconfig/LayoutTab.kt`: transparency slider (steps of 10), graph-window segmented row (graph only), labels switch, info row "Widgets use your phone's font."
- Values tab: reuse `ValuesPicker` with `kind.maxMetrics`. The gauge uses radio rows. The rows have the state lines of spec 3.3 and the actions "Allow", "Open settings" and "Set up" (the `ShizukuCard` in a `ModalBottomSheet`).
- Consent sheet (spec 3.6). If `!consentCurrent` on "Add widget", show a `ModalBottomSheet` with "Accept and switch on" and "Place it switched off". Both save and finish with `RESULT_OK`.
- `widget/WidgetPrefs.kt`: add `PRESETS` (Breeze dark, Light, Black, High contrast) and `PALETTE_NAMES`.

### Tests

- `WidgetPrefsTest`: every preset has a text/background contrast of at least 4.5 (with `Contrast`).
- `WidgetPreviewSizeTest`.
- `ValuesPickerTest`: gauge cases.
- The existing `WidgetRenderTest` keeps passing. `build` is not unit-testable on the JVM, because `RemoteViews` is an Android stub.

### Emulator

- Bind with DebugWidgetHost. Find the ids with `adb shell dumpsys appwidget | grep -B2 -A6 sysreadoutmonitor`.
- `am start -n com.sysreadoutmonitor.app/com.asnidev.sysreadoutmonitor.widget.WidgetConfigActivity --ei appWidgetId <id>`. This works because the activity is exported.
- Debug-only extra `--es tab values|colours|layout` selects the tab. Take a screenshot of each tab, for each kind, in light and dark mode, and at font scale 2.0.
- Check that the preview matches the widget on the DebugWidgetHost screen.

### Acceptance

- One tap on "Add widget" gives a good widget.
- Cancel and back give `RESULT_CANCELED`.
- The preview updates once a second and stops when the activity stops. Check with `top -p` after the activity closes.
- A foreign id finishes at once.

---

## Phase 6: notifications

- **Agents:** senior-programmer for the service, the icon and the pure logic. Then ui-ux-designer for the status-bar card, the icon preview and the help card.
- **Read:** spec part C (4.1 to 4.8) and 6.4. Also `widget/WidgetService.kt`, `widget/BootReceiver.kt`, `widget/Metric.kt`, `term/Thresholds.kt`, `ui/settings/NotificationsScreen.kt`, `app/src/main/res/drawable/ic_stat_srm.xml`, `app/src/main/res/values/strings.xml`.

### Create

- `widget/Channels.kt`.
  - `ensure(context)` creates `status_value` ("Status-bar value", LOW), `readout` (the existing id `widgets`, renamed "Live readout") and `service` (at LOW; see section 2).
  - None of them has sound, vibration, badge or lights.
  - `state(context, id): ChannelState` (pure mapping `ChannelState.of(appEnabled: Boolean, importance: Int?)` gives `OK`, `APP_BLOCKED`, `HIDDEN` for NONE or MIN, `MISSING`).
- `widget/Anchor.kt` (pure).
  - `enum NotifKind { STATUS, READOUT, SERVICE }`.
  - `fun anchor(statusOn, readoutOn, widgetsOn): NotifKind?`: readout first, then status, then service.
  - `fun plan(old: Set<NotifKind>, oldAnchor: NotifKind?, wanted: Set<NotifKind>): PostPlan(startForeground: NotifKind, notify: List<NotifKind>, cancel: List<NotifKind>)`.
  - The rule:
    1. Call `startForeground` with the new anchor.
    2. Then `notify` the non-anchor type again. The system cancels the old foreground notification when the id changes.
    3. Then cancel the types that are now off.
- `widget/StatusIcon.kt`.
  - Pure `iconText(metric, value): String?`: digits only, a whole number, `--` for null or NaN, `-5` for a negative temperature, `null` for a metric that is not eligible.
  - `ELIGIBLE = setOf(BAT, BAT_TEMP, MEM, SWAP, CLOCK, STORAGE, CPU, TEMP_MAX)`.
  - `reason(metric)` for disabled rows.
  - Pure `IconLayout.fit(text, measure: (String, Float) -> Float): IconSpec(textSizePx, scaleX, baselinePx)` with the rules of spec 4.4: 96 px, digit height about 64 px, 3 digits about 56 px with `scaleX` about 0.75.
  - `StatusIconRenderer.draw(text, inverted): Bitmap`. White `#FFFFFFFF` on transparent, `sans-serif-condensed` bold, `ARGB_8888`. Inverted cuts the digits out of a filled rounded square (`PorterDuff.Mode.CLEAR`). It caches the last text and the last bitmap.
- `widget/ReadoutText.kt` (pure). `build(metrics, values): ReadoutText(title = first 3 joined " · ", text = rest, bigLines = "Title  value")` and `statusTitle(metric, value)` ("Memory used 61 %", or "<Title> not available").
- `widget/NotifActions.kt`, a non-exported receiver.
  - `ACTION_DISMISSED` with an extra kind. STATUS or READOUT switches that type off and sets `dismissedNotice`. SERVICE does nothing (D3).
  - `ACTION_SWITCH_OFF` with an extra kind.
  - Register it in the manifest. A broadcast is safer than `getService` from the background on Android 12 and newer.

### Change

- `widget/WidgetService.kt`.
  - Replace `notification()`, `channel()` and `foreground()` with the builders and `Anchor.plan`.
  - Keep `FOREGROUND_SERVICE_IMMEDIATE` and the `specialUse` type.
  - Use the ids `ID_READOUT = 0x5244` (the existing one), `ID_STATUS = 0x5245` and `ID_SERVICE = 0x5246`.
  - Status icon:
    - Redraw and post only when `iconText` or the inverted state changes. Never more often than the interval (2 s minimum).
    - With the screen off, update on the one-minute sample, and only when the text changed.
    - Use `NotificationCompat.Builder.setSmallIcon(IconCompat.createWithBitmap(...))`. First check that core 1.13.1 has this overload. If not, build type a with the platform `Notification.Builder` and `Icon.createWithBitmap` (API 23 and newer, so it is fine for minSdk 26).
  - Readout: post only when the text changes or the lock mode changes. Update only with the screen on, as today.
  - All notifications use `setOnlyAlertOnce(true)`, `setSilent(true)`, `setShowWhen(false)`, `CATEGORY_SERVICE`, `setOngoing(true)`, a delete intent, and the actions "Settings" and "Switch off".
  - Visibility: status `HIDE` is SECRET and `SHOW` is PUBLIC. For the readout, see phase 1.
  - Read the metrics: the union of the widgets, the readout values (when on) and the status metric (when on).
  - If `POST_NOTIFICATIONS` is denied while STATUS or READOUT is on, switch them off and set a notice. Widgets keep running.
- `ui/settings/NotificationsScreen.kt`.
  - Add the "Status-bar value" card: switch, Value (single choice, the reason on disabled rows, "Needs Shizuku" and "Set up"), Preview (the real bitmap at 1x and 3x on dark and light mock bars), Invert when critical, Lock screen (2 choices), and "Android notification settings" (`ACTION_CHANNEL_NOTIFICATION_SETTINGS` with the channel id).
  - Show the channel state line and the "If the icon does not show" help card, with live checks 1, 2 and 6.
- `CategoryList.kt`: the Notifications supporting text.
- `MainActivity` debug extras: `--es status <metricId|off>`, `--ez status_invert`, `--es status_lock hide|show`, `--es readout_lock hide|no_values|show`, and `--es simulate_dismiss status|readout`. The last one sends the same explicit broadcast to `NotifActions`.

### Tests

- `StatusIconTest`:
  - `iconText` for 0, 8, 37, 99, 99.6 (gives 100), 100, -5.4 (gives -5), null, NaN, and every metric that is not eligible.
  - `IconLayout.fit` with a fake monospace measure: 2 digits fit in 96 px, 3 digits use `scaleX` below 1, and `--` fits.
- `AnchorTest`:
  - Every combination of the three switches.
  - Plan sequences: a only, then b on (b becomes the anchor, a is re-posted); b off while a is on; all off (stop); widgets only (SERVICE).
- `ReadoutTextTest`: 1, 3, 4 and 6 values. The title has at most 3 values. `bigLines` has one line per value.
- `ChannelStateTest`.
- Critical state: `Metric.tone(v) == Tone.CRIT` sets inverted only when `statusInvertCritical` is true.

### Emulator

See section 6 for the risk tests. Minimum:

- `--es status mem`, `--es readout on`, `--es widgets on` in all orders.
- After each step, run `adb shell dumpsys activity services com.sysreadoutmonitor.app | grep -E "isForeground|foregroundId"` and `adb shell dumpsys notification --noredact | grep -A25 "pkg=com.sysreadoutmonitor.app"`.
- Expect exactly one notification for each type that is on, no orphan, and `foregroundId` equal to the anchor.
- `adb shell cmd statusbar expand-notifications`, take a screenshot, then `cmd statusbar collapse`.

### Acceptance

- The status bar shows the digits of the chosen value. They update when the value changes.
- The readout shows two lines collapsed and one line per value expanded.
- The lock-screen modes work: check with `adb shell input keyevent KEYCODE_SLEEP`, then `KEYCODE_WAKEUP`, then a screenshot. Key events are not taps.
- No logcat line matches "Shedding" or "enqueue rate".

---

## Phase 7: docs, debug extras, final verification

- **Agents:** junior-programmer for the docs. senior-programmer for the verification runs.

### Change

- `CLAUDE.md`.
  - Replace the "Widget exception" paragraph with: "Settings and the widget configure screen are native Material 3 with a fixed Breeze colour scheme (light and dark from the system). Only the pages are a terminal. The gear on the tab strip is the only icon on a terminal screen."
  - Update the debug-aid list: `--es settings <route> [--es feature f]`, the configure `--es tab`, `--es readout`, `--es status`, `--es status_lock`, `--es readout_lock` and `--es simulate_dismiss`. Remove `--es dialog`.
- `docs/MANUAL.md`.
  - Rewrite sections 9 (Settings), 10 (Widgets: configure flow, the range text "lowest and highest in the window, now included") and 11 (Battery use).
  - Add a new section "Notifications": the two types, the lock screen, the help checks, and the OEM text "Some phones stop background apps. SR Monitor cannot change this."
  - Section 12: the consent and its withdrawal.
  - Change every `conf ›` reference.
- `docs/BRIEF.md`: in section 5, replace `conf › [widgets]` and the disclaimer text. Add a note "0.2.0 settings rework" under section 8.
- `README.md`: the page table (remove `conf`), lines 39, 42, 76 and 133 (Settings, gear), and the permissions table (`POST_NOTIFICATIONS` for the status-bar value and the readout).
- `metadata/en-US/full_description.txt`: line 3 and line 17 (remove the "conf" bullet, add "Settings" and "status-bar value").
- `metadata/en-US/changelogs/6.txt`: rewrite it for 0.2.0. Include widgets, the status-bar value, the readout, native settings, the removal of the conf tab, and the OEM note. F-Droid limits a changelog to 500 characters, so check the length.
- `docs/plans/widgets.md`: add a note that `settings-ux.md` replaces its section 2.1 and 2.7.
- `app/build.gradle.kts`: no change (versionCode 6, versionName 0.2.0).

### Verification (senior-programmer)

- Full checks: a clean build with `./gradlew clean :app:assembleDebug :app:lintDebug :app:testDebugUnitTest`.
- Minified run:
  - Temporarily set `isMinifyEnabled = true` on debug.
  - Install. Test the gear, all settings routes, the configure activity, the status icon and Shizuku `cpu` in the status bar while Shizuku is connected.
  - Revert the change. Do not commit it.
- `./gradlew assembleRelease` builds unsigned with R8 and no new warnings.
- No network at first start, on a throwaway AVD (CLAUDE.md procedure): no `FontLog` query, no uid row in `dumpsys netstats detail`. Open the settings screen and the About screen too.
- Battery: repeat the measurement of BRIEF section 5 with only the status icon on at 2 s. Write the number in the MANUAL and in `BATTERY_COST` if it differs.

### Acceptance

- No doc mentions `conf ›` as a place to change settings.
- `git grep -n "conf ›\|\[widgets\]"` finds only history sections (BRIEF 8 to 13, old changelogs).

---

## 5. Migration rules for existing settings

The rules live in `MonitorPrefs.fromJson` (when the key `consentVersion` is absent) and in `forInstall`. `MonitorPrefsTest` has one fixture test for each rule.

| Source state | Result |
|---|---|
| 0.1.4 or older (no widget keys) | All background features off. `backgroundAccepted = false`, `consentVersion = 0`. Pages, text size, interval, journal and DNS settings unchanged. `lastPage = "conf"` becomes `""` (opens `sys`). No `"conf"` in `order` or `hidden`. |
| 0.2.0, never accepted | Same as 0.1.4. Keep `widgetIntervalSec`, `widgetWakeLock`, `notifyMetrics`. `readoutLock` from `widgetLockHide`. |
| 0.2.0, accepted, widgets on | `backgroundAccepted = true`, `consentVersion = 1` (D2), `consentAt = widgetsConsentAt`, `consentAcceptedMs = 0` (the row shows "Accepted"). `widgetsEnabled = true`, `readoutOn = true`, `notifyMetrics` kept, `statusOn = false`. `readoutLock`: `widgetLockHide = true` gives `HIDE`, false gives `NO_VALUES`. |
| 0.2.0, accepted, widgets off | Accepted as above. `widgetsEnabled = false`, `readoutOn = false`. |
| 0.2.0 debug state: `widgetsEnabled = true`, not accepted | `widgetsEnabled` kept, but `serviceWanted = false`. Nothing runs. |
| Any version, restored to another phone, or reinstalled (`consentAt != firstInstallTime`) | `forInstall` clears the consent and all three features. The widget map is cleared (existing `widgetMapStale` rule). |
| Consent accepted by 0.2.0 builds without the install time (`widgetsConsentAt = 0`) | Treated as another install. Consent cleared (existing rule, kept). |

Other stored data:

- Widget map (`widgets` key): no change.
- History files: no change in format.
- Notification channel `widgets`: same id. Only the name and the description change, so the user's channel settings stay. New channels `status_value` and `service`.
- Phase 4 writes the new prefs on the first change. Until then, the old keys stay in the file and are ignored once `consentVersion` exists. `toJson` does not write the old keys.

---

## 6. Risks and how to test them on the emulator

Emulator: emulator-5554, Android 14, Shizuku running and granted. Package `com.sysreadoutmonitor.app`. Classes are under `com.asnidev.sysreadoutmonitor`. Never use `input tap` or `input swipe`.

| Risk | What can go wrong | Test without taps |
|---|---|---|
| Status-bar icon: OEM behaviour | Some OEM skins tint, hide or limit icons. A silent channel can hide icons in some skins. The bitmap may be hard to read at 24 dp. | `--es status mem`, then screenshots at `wm density 300`, `420` and `560`, light and dark (`cmd uimode night yes/no`). Demo mode for a clean bar: `settings put global sysui_demo_allowed 1`, then `am broadcast -a com.android.systemui.demo -e command enter`. `dumpsys notification --noredact` shows `icon=Icon(typ=BITMAP ...)`. Debug extra `--es icon_dump 37` writes the PNG to `files/debug/`. Pull it with `adb exec-out run-as com.sysreadoutmonitor.app cat files/debug/icon-37.png`. Check 8, 37, 99, 100, `--` and inverted. The owner checks the Xperia by hand. Write in the changelog that Samsung and Xiaomi were not tested. |
| `service` channel raised from MIN to LOW | The widgets-only notification shows an icon (spec error, section 2). | `--es widgets on` with the others off. Then `dumpsys notification --noredact \| grep -A3 "id=service"` shows the importance. Take a status bar screenshot. Write the result in the MANUAL. |
| `startForeground` anchor switch | A notification is left over, a notification is missing, or `ForegroundServiceDidNotStartInTimeException` happens. | Run the debug-extra sequences in phase 6. After each step, check `dumpsys activity services ... foregroundId` and the list of ids in `dumpsys notification`. Also run `adb logcat -d \| grep -E "ForegroundService\|DidNotStart"`. Reinstall with `adb install -r` (this sends `MY_PACKAGE_REPLACED`) while all three are on. Do not reboot the shared AVD unless needed, because a reboot stops Shizuku. |
| Android 14 dismissible notifications | The user swipes a notification away. The service re-posts it, so it comes back, which feels hostile. Or the type stays on with no notification. | `--es simulate_dismiss status`, then `dumpsys notification` shows no status notification, prefs `statusOn = false`, and `--es settings notifications` shows the snackbar. The owner tests a real swipe by hand once for each type, and once on the lock screen (no swipe is possible there). |
| Notification rate limit | Android drops updates above about 5 per second for each app. The icon stops updating. | Interval 2 s, `statusMetric = clock` (it changes often), readout with `net_down`, 3 widgets. Run for 5 minutes, then `adb logcat -d \| grep -iE "shedding\|enqueue rate"` must be empty. Count the posts with `dumpsys notification --noredact \| grep -c "pkg=com.sysreadoutmonitor.app"` over time. Unit tests prove that the icon posts only when the text changes. |
| `POST_NOTIFICATIONS` refused | Types a and b have no meaning. FGS without a notification. | `pm revoke com.sysreadoutmonitor.app android.permission.POST_NOTIFICATIONS`, then `--es settings notifications` shows "Notifications are blocked" and an "Allow" button. Status and readout switch off. Widgets keep running (`dumpsys activity services` shows `isForeground=true`). Grant it again afterwards. |
| R8 | A class used only by reflection or from the manifest is removed. Compose `BackHandler` or `IconCompat` breaks. | The minified debug run in phase 7, with Shizuku connected. All new manifest components are kept by AAPT rules. Check that `ShellService` is still kept. |
| Predictive back at target 36 | Back on a settings sub-route closes the activity. | Unit test `stackFor`. The owner checks the gesture by hand. |
| Deep link back stack | Up from a notification "Settings" action goes to the launcher. | Start the `PendingIntent` path from a debug extra (`--es open_pending notifications`), then `adb shell input keyevent KEYCODE_BACK` twice (a key event, not a tap). `dumpsys activity activities \| grep -A3 sysreadoutmonitor` shows `MainActivity` below `SettingsActivity`. |
| Shizuku value in the status bar | `cpu` shows `--`, or Shizuku stays bound while the screen is off. | `--es status cpu`. Kill `shizuku_server`: the icon shows `--` and the title says "not available". Restart Shizuku: the value comes back in about 2 s. With the screen off (`input keyevent KEYCODE_SLEEP`), `ps -A \| grep :monitor` shows no helper unless `wake_lock` is on. |
| Configure preview cost | The preview keeps a reader or Shizuku after the activity closes. | Open the configure activity, then close it with `KEYCODE_BACK`. `top -b -n 3 -p <pid>` shows no cost from it. `ps -A \| grep :monitor` shows no helper if nothing else needs it. |
| No network at first start | The new screens load a font or an icon from the network. | The throwaway-AVD check in phase 7. |
| `requestPinAppWidget` | The launcher does not start the configure activity, or it does not support pinning. | Only on a launcher that supports pinning, with the owner. The help text is always visible. |

---

## 7. Commands used in many phases

```
export JAVA_HOME=~/.gradle/jdks/eclipse_adoptium-21-amd64-linux.2
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 shell am start -n com.sysreadoutmonitor.app/com.asnidev.sysreadoutmonitor.MainActivity --es settings <route>
adb -s emulator-5554 shell am start -n com.sysreadoutmonitor.app/com.asnidev.sysreadoutmonitor.widget.DebugWidgetHost
adb -s emulator-5554 shell am start -n com.sysreadoutmonitor.app/com.asnidev.sysreadoutmonitor.widget.WidgetConfigActivity --ei appWidgetId <id> --es tab colours
adb -s emulator-5554 shell cmd statusbar expand-notifications ; ... ; adb shell cmd statusbar collapse
adb -s emulator-5554 exec-out screencap -p > <scratchpad>/shot.png
adb -s emulator-5554 shell dumpsys notification --noredact | grep -A25 "pkg=com.sysreadoutmonitor.app"
adb -s emulator-5554 shell dumpsys activity services com.sysreadoutmonitor.app
```

Put screenshots in the session scratchpad, not in the repository.

---

### Critical Files for Implementation

- /home/asni/projects/SysReadoutMonitor/app/src/main/java/com/asnidev/sysreadoutmonitor/data/MonitorPrefs.kt
- /home/asni/projects/SysReadoutMonitor/app/src/main/java/com/asnidev/sysreadoutmonitor/widget/WidgetService.kt
- /home/asni/projects/SysReadoutMonitor/app/src/main/java/com/asnidev/sysreadoutmonitor/widget/Widgets.kt
- /home/asni/projects/SysReadoutMonitor/app/src/main/java/com/asnidev/sysreadoutmonitor/widget/WidgetRender.kt
- /home/asni/projects/SysReadoutMonitor/app/src/main/java/com/asnidev/sysreadoutmonitor/MainActivity.kt

---

## Follow-ups

- Store a per-minute min and max in `MinuteRing` (file format version 2). This gives the true extremes for the 1 h, 6 h and 24 h graph windows. The phase 0 fix only adds the current value to the range. It does not recover a dip or a spike that the per-minute average hides.

- "Delete history" has two timing gaps of a few milliseconds (a service that starts or stops at the same moment can save old rings back). Close them with a process-wide clear generation counter: `clear()` increments it, each `History` keeps the value from when it loaded, and `save()` does nothing when the value changed.

## To-do added by the owner (2026-12-01), part of phase 7

1. Update the GitHub page documentation: `README.md` (features, screenshots, settings, widgets,
   notifications, permissions) and the repository "About" description and topics on GitHub.
   Changing the GitHub repository settings (`gh repo edit`) is outward-facing: show the new text
   to the owner and get approval first.
2. Update the in-app About section (`ui/settings/AboutScreen.kt`): version, what is new in 0.2.0,
   links (repository, manual, launcher), licences.

- L10 (low): with lock mode "Hide", some OEM lock screens or always-on displays may still show the status-bar icon with its number. Test on a real phone with a lock. If the number shows, draw an icon with no value while the screen is locked, or add a note to the setting.
