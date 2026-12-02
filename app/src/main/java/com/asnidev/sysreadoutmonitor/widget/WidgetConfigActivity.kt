package com.asnidev.sysreadoutmonitor.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import com.asnidev.sysreadoutmonitor.BuildConfig
import com.asnidev.sysreadoutmonitor.SrmApp
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.monitor.ShizukuBridge
import com.asnidev.sysreadoutmonitor.monitor.ShizukuState
import com.asnidev.sysreadoutmonitor.ui.Grants
import com.asnidev.sysreadoutmonitor.ui.settings.LocalGrants
import com.asnidev.sysreadoutmonitor.ui.settings.SettingsTheme
import com.asnidev.sysreadoutmonitor.ui.settings.SettingsViewModel
import com.asnidev.sysreadoutmonitor.ui.settings.missing
import com.asnidev.sysreadoutmonitor.ui.settings.shizukuAction
import com.asnidev.sysreadoutmonitor.ui.settings.specialAccessMissing
import com.asnidev.sysreadoutmonitor.ui.widgetconfig.ConfigTab
import com.asnidev.sysreadoutmonitor.ui.widgetconfig.ConfirmStep
import com.asnidev.sysreadoutmonitor.ui.widgetconfig.PreviewData
import com.asnidev.sysreadoutmonitor.ui.widgetconfig.ShizukuSheetState
import com.asnidev.sysreadoutmonitor.ui.widgetconfig.WidgetConfigScreen
import com.asnidev.sysreadoutmonitor.ui.widgetconfig.WidgetConfigState
import com.asnidev.sysreadoutmonitor.ui.widgetconfig.WidgetConfigText
import com.asnidev.sysreadoutmonitor.ui.widgetconfig.WidgetPreviewSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The settings of one widget (spec part B): values, colours, layout, with a live preview.
 * Opened by the launcher when the widget is placed (and on Android 12 and newer when it is
 * reconfigured), or from "Edit" in Settings › Live widgets.
 *
 * Exported (the launcher starts it), so:
 * - the result is RESULT_CANCELED until the user saves: back, close or a crash leave a new
 *   widget unplaced;
 * - only an id of one of our own widgets is accepted ([Widgets.kindOf]); any other finishes at once;
 * - touches through an overlay window are dropped (filterTouchesWhenObscured).
 *
 * Shizuku is held only while a Shizuku value is selected (or its setup sheet is open), and let
 * go in onDestroy. [ShizukuBridge.allowedNow] runs off the main thread.
 */
class WidgetConfigActivity : ComponentActivity() {

    /** The settings screens' model: prefs, the Shizuku bridge and state, the access states, the consent. */
    private val vm: SettingsViewModel by viewModels()

    private val grants = Grants(
        this,
        onChanged = { vm.accessChanged() },
        onShizuku = { config?.shizukuSheet = true },
        onNotificationsAnswered = { granted -> vm.notificationsAnswered(granted) },
    )

    private var id = AppWidgetManager.INVALID_APPWIDGET_ID
    /** The id is one of our widgets; false for a foreign id, which finishes before anything else is made. */
    private var ours = false
    private var config by mutableStateOf<WidgetConfigState?>(null)
    private var preview: PreviewData? = null
    /** [ShizukuBridge.allowedNow], read on IO on each resume and when the bridge changes; null until known. */
    private var shizukuAllowed by mutableStateOf<Boolean?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Back or cancel leaves a newly placed widget unplaced, as Android expects.
        setResult(Activity.RESULT_CANCELED)
        id = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Only our own widgets: the activity is exported, so the id comes from outside.
        val kind = Widgets.kindOf(this, id)
        if (kind == null) {
            finish()
            return
        }
        ours = true
        // A screen drawn over this one (tapjacking) can't pass taps through to the settings.
        window.decorView.filterTouchesWhenObscured = true
        val data = PreviewData(this).also { preview = it }
        data.attach(this)
        val tab = if (BuildConfig.DEBUG) ConfigTab.byExtra(intent?.getStringExtra(EXTRA_TAB)) else ConfigTab.VALUES
        val app = SrmApp.of(this)
        lifecycleScope.launch {
            val stored = app.loadedWidgets()
            val start = stored[id]?.takeIf { it.kind == kind } ?: WidgetPrefs(kind)
            // getAppWidgetOptions is a binder call.
            val size = WidgetPreviewSize.of(kind, withContext(Dispatchers.IO) { Widgets.sizeDp(applicationContext, id) })
            val state = WidgetConfigState(id, kind, isNew = id !in stored, start, tab)
            config = state
            setContent {
                SettingsTheme {
                    CompositionLocalProvider(LocalGrants provides grants) {
                        Content(state, data, size)
                    }
                }
            }
        }
    }

    @Composable
    private fun Content(state: WidgetConfigState, data: PreviewData, size: SizeDp) {
        val context = LocalContext.current
        val prefs by vm.prefs.collectAsState()
        val resumes by vm.resumes.collectAsState()
        val shizukuState by vm.shizukuState.collectAsState()
        val frame by data.frame.collectAsState()
        val rows = remember(resumes) { grants.rows() }

        LaunchedEffect(state.prefs) { data.show(Placed(id, state.prefs), size) }
        val needShizuku = state.chosen.any { it.needsShizuku } || state.shizukuSheet
        LaunchedEffect(needShizuku) {
            holdShizuku(needShizuku)
            checkShizuku()
        }

        // Held bridge: its live state decides; else (or while it connects) the binder check.
        val allowed = when (shizukuState) {
            ShizukuState.READY -> true
            null, ShizukuState.OFF, ShizukuState.CONNECTING -> shizukuAllowed
            else -> false
        }
        WidgetConfigScreen(
            state = state,
            frame = frame,
            previewSize = size,
            consentReady = prefs != null,
            intervalSec = prefs?.widgetIntervalSec ?: 2,
            missing = { m -> missing(m, rows, allowed) },
            onFix = { need -> if (need == Access.SHIZUKU) state.shizukuSheet = true else grants.grant(need) },
            shizuku = ShizukuSheetState(shizukuState, vm.shizukuIsSui, specialAccessMissing(rows)) { action ->
                shizukuAction(context, vm, action)
            },
            onConfirm = {
                val p = prefs ?: return@WidgetConfigScreen
                when (WidgetConfigText.confirmStep(state.isNew, p.consentCurrent)) {
                    ConfirmStep.SAVE -> save(state.prefs)
                    ConfirmStep.ASK_CONSENT -> state.consentSheet = true
                }
            },
            onAccept = {
                // The user accepted the consent text in the sheet: the same call as the consent
                // screen's "Accept, switch on" (SettingsViewModel.accept → Background.accept).
                vm.accept(Feature.WIDGETS)
                save(state.prefs)
            },
            onPlaceOff = { save(state.prefs) },
            onCancel = ::finish,
        )
    }

    override fun onResume() {
        super.onResume()
        if (!ours) return
        vm.resumed()
        checkShizuku()
    }

    /** Binder calls: never on the main thread, never per recomposition. */
    private fun checkShizuku() {
        lifecycleScope.launch {
            shizukuAllowed = withContext(Dispatchers.IO) { ShizukuBridge.allowedNow() }
        }
    }

    override fun onDestroy() {
        if (ours) holdShizuku(false)
        super.onDestroy()
    }

    /** One acquire at most while needed; the release here and in onDestroy (the view model's onCleared too). */
    private fun holdShizuku(need: Boolean) {
        vm.holdShizuku(need)
        preview?.shizuku = vm.shizuku
    }

    private fun save(prefs: WidgetPrefs) {
        val app = SrmApp.of(this)
        app.updateWidgets { it + (id to prefs.normalized()) }
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        app.scope.launch { Widgets.refresh(applicationContext) }
        finish()
    }

    companion object {
        /** Debug builds: `--es tab values|colours|layout` opens that tab. */
        const val EXTRA_TAB = "tab"
    }
}
