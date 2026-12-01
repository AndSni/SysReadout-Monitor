package com.asnidev.sysreadoutmonitor.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.asnidev.sysreadoutmonitor.SrmApp
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.monitor.ShizukuBridge
import com.asnidev.sysreadoutmonitor.monitor.ShizukuState
import com.asnidev.sysreadoutmonitor.monitor.UsageSource
import com.asnidev.sysreadoutmonitor.term.Prompt
import com.asnidev.sysreadoutmonitor.ui.Breeze
import com.asnidev.sysreadoutmonitor.ui.Hack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The settings of one widget, as `nano` on a config file like the conf page: which values,
 * colours and transparency, graph window, labels. Opened by the launcher when the widget is
 * placed (and on Android 12+ when it is reconfigured), or from conf › [widgets].
 */
class WidgetConfigActivity : ComponentActivity() {

    private var id = AppWidgetManager.INVALID_APPWIDGET_ID
    /** Held only while a Shizuku value is selected; each acquire has one release. */
    private var bridge by mutableStateOf<ShizukuBridge?>(null)
    /** [ShizukuBridge.allowedNow], read off the main thread on resume and when the selection changes. */
    private var shizukuAllowed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(AndroidColor.TRANSPARENT), SystemBarStyle.dark(AndroidColor.TRANSPARENT))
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
        val app = SrmApp.of(this)
        val usage = UsageSource(this)
        val host = Prompt.host(Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME), android.os.Build.MODEL)
        lifecycleScope.launch {
            val start = app.loadedWidgets()[id]?.takeIf { it.kind == kind } ?: WidgetPrefs(kind)
            setContent {
                val held = bridge
                val state = held?.state?.collectAsState()?.value
                ConfigScreen(
                    prompt = Prompt.text(host),
                    id = id,
                    start = start,
                    missing = { m ->
                        when (m.access) {
                            Access.NONE -> null
                            Access.SHIZUKU -> when {
                                held == null -> if (shizukuAllowed) null else "needs shizuku"
                                state == ShizukuState.READY -> null
                                state == ShizukuState.CONNECTING -> "connecting to shizuku…"
                                else -> "needs shizuku"
                            }
                            Access.USAGE -> if (usage.hasAccess()) null else "needs usage access (conf)"
                            else -> if (m.access.runtimeGranted(this@WidgetConfigActivity)) null else "needs ${m.access.tag} permission (conf)"
                        }
                    },
                    onMetrics = { chosen ->
                        holdShizuku(chosen.any { it.needsShizuku })
                        checkShizuku()
                    },
                    onSave = ::save,
                    onCancel = ::finish,
                )
            }
            // A screen drawn over this one (tapjacking) can't pass taps through to the settings.
            window.decorView.filterTouchesWhenObscured = true
        }
    }

    override fun onResume() {
        super.onResume()
        checkShizuku()
    }

    /** Binder calls: never on the main thread, never per recomposition. */
    private fun checkShizuku() {
        lifecycleScope.launch {
            shizukuAllowed = withContext(Dispatchers.IO) { ShizukuBridge.allowedNow() }
        }
    }

    override fun onDestroy() {
        holdShizuku(false)
        super.onDestroy()
    }

    private fun holdShizuku(need: Boolean) {
        if (need == (bridge != null)) return
        bridge = if (need) {
            SrmApp.of(this).acquireShizuku()
        } else {
            SrmApp.of(this).releaseShizuku()
            null
        }
    }

    private fun save(prefs: WidgetPrefs) {
        val app = SrmApp.of(this)
        app.updateWidgets { it + (id to prefs.normalized()) }
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        app.scope.launch { Widgets.refresh(applicationContext) }
        finish()
    }
}

private val bg = Breeze.background

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConfigScreen(
    prompt: String,
    id: Int,
    start: WidgetPrefs,
    missing: (Metric) -> String?,
    onMetrics: (List<Metric>) -> Unit,
    onSave: (WidgetPrefs) -> Unit,
    onCancel: () -> Unit,
) {
    var p by remember { mutableStateOf(start) }
    val style = remember {
        TextStyle(fontFamily = Hack, fontSize = 13.sp, color = Breeze.foreground, platformStyle = PlatformTextStyle(includeFontPadding = false))
    }
    val key = style.copy(color = Breeze.foregroundIntense, fontWeight = FontWeight.Bold)
    val dim = style.copy(color = Breeze.blackIntense)
    val link = style.copy(color = Breeze.cyan, textDecoration = TextDecoration.Underline)

    @Composable
    fun Text(s: String, st: TextStyle = style, onClick: (() -> Unit)? = null) =
        BasicText(s, style = st, modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

    @Composable
    fun Setting(name: String, content: @Composable () -> Unit) = Row {
        Text(name.padEnd(KEY_WIDTH), key)
        Text("= ")
        content()
    }

    Column(
        Modifier.fillMaxSize().background(bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(6.dp),
    ) {
        Text(prompt + "nano ~/.config/srm-widget-$id.conf")
        Text("# ${p.kind.id} widget · tap a value to change it", dim)
        Text("")
        Text("[values]", key)
        Text(
            when (p.kind) {
                WidgetKind.DIGITS -> "# up to 6, shown in this order; tap to add or remove, ↑ moves up"
                WidgetKind.GAUGE -> "# one value; tap to choose it"
                WidgetKind.GRAPH -> "# one or two lines; tap to add or remove, ↑ moves up"
            },
            dim,
        )
        val chosen = Metric.of(p.metrics)
        LaunchedEffect(chosen) { onMetrics(chosen) }
        (chosen + Metric.entries.filter { it !in chosen }).forEach { m ->
            val on = m in chosen
            Row {
                Text(if (on) "[x] " else "[ ] ", link) { p = p.copy(metrics = toggle(p, m)) }
                Text(m.id.padEnd(9), if (on) style else dim) { p = p.copy(metrics = toggle(p, m)) }
                if (on && chosen.indexOf(m) > 0) Text("↑ ", link) { p = p.copy(metrics = moveUp(p.metrics, m.id)) } else Text("  ")
                Text(m.title + (missing(m)?.let { "  ! $it" } ?: ""), dim)
            }
        }
        if (chosen.any { it.needsShizuku }) Text("# shizuku values show -- while shizuku isn't connected", dim)

        Text("")
        Text("[look]", key)
        Text("# the phone's own font. colours: the konsole palette, or type a hex value", dim)
        ColourSetting("background", p.background, style, key, link) { p = p.copy(background = it) }
        Setting("transparency") {
            Text("${p.transparency}%", link) {
                val all = WidgetPrefs.TRANSPARENCIES
                p = p.copy(transparency = all[(all.indexOf(p.transparency) + 1).mod(all.size)])
            }
        }
        ColourSetting("text", p.text, style, key, link) { p = p.copy(text = it) }
        Setting("colour_by") {
            Text(if (p.byState) "state" else "accent", link) { p = p.copy(byState = !p.byState) }
            Text("  # state: green, yellow, red as on the pages", dim)
        }
        ColourSetting("accent", p.accent, style, key, link) { p = p.copy(accent = it) }
        if (p.kind == WidgetKind.GRAPH) {
            Setting("window") {
                Text(RenderMath.windowLabel(p.windowMin), link) {
                    val all = WidgetPrefs.WINDOWS
                    p = p.copy(windowMin = all[(all.indexOf(p.windowMin) + 1).mod(all.size)])
                }
                Text("  # 15m, 1h, 6h or 24h", dim)
            }
        }
        Setting("labels") { Text(if (p.labels) "on" else "off", link) { p = p.copy(labels = !p.labels) } }

        Text("")
        FlowRow {
            Text("[ save ]", link) { onSave(p) }
            Text("   ")
            Text("[ cancel ]", link, onCancel)
        }
    }
}

/** A colour line: the hex value (editable), then the palette as coloured blocks to tap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColourSetting(
    name: String,
    rgb: Int,
    style: TextStyle,
    key: TextStyle,
    link: TextStyle,
    onChange: (Int) -> Unit,
) {
    var text by remember(rgb) { mutableStateOf(WidgetPrefs.hex(rgb)) }
    Row {
        BasicText(name.padEnd(KEY_WIDTH), style = key)
        BasicText("= ", style = style)
        BasicText("██ ", style = style.copy(color = Color(0xFF000000 or rgb.toLong())))
        BasicTextField(
            value = text,
            onValueChange = { s ->
                text = s.take(7)
                WidgetPrefs.parseHex(text)?.let(onChange)
            },
            singleLine = true,
            textStyle = link,
            cursorBrush = SolidColor(Breeze.foreground),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        )
    }
    FlowRow(Modifier.padding(start = 16.dp)) {
        WidgetPrefs.PALETTE.forEach { c ->
            BasicText(
                if (c == rgb) "[█]" else " █ ",
                style = style.copy(color = Color(0xFF000000 or c.toLong())),
                modifier = Modifier.clickable { onChange(c) },
            )
        }
    }
}

/** Adds or removes [m]; a gauge just takes it, a full list ignores more. */
private fun toggle(p: WidgetPrefs, m: Metric): List<String> = when {
    m.id in p.metrics -> (p.metrics - m.id).ifEmpty { p.metrics }
    p.kind.maxMetrics == 1 -> listOf(m.id)
    p.metrics.size >= p.kind.maxMetrics -> p.metrics
    else -> p.metrics + m.id
}

private fun moveUp(list: List<String>, id: String): List<String> {
    val i = list.indexOf(id)
    if (i <= 0) return list
    return list.toMutableList().apply { add(i - 1, removeAt(i)) }
}

private const val KEY_WIDTH = 14
