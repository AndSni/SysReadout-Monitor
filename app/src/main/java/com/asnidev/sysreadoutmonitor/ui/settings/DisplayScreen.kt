package com.asnidev.sysreadoutmonitor.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.page.PageOrder
import com.asnidev.sysreadoutmonitor.ui.Hack

/** Pages and display (spec 2.6 category 1, mockup 6.3). */
@Composable
fun DisplayScreen(vm: SettingsViewModel, onOpen: (Route) -> Unit, onUp: () -> Unit) {
    val prefs = vm.prefs.collectAsState().value
    SettingsScaffold(Route.DISPLAY.title, onUp) {
        if (prefs == null) return@SettingsScaffold

        SegmentedRow(
            title = "Refresh interval",
            options = MonitorPrefs.INTERVALS,
            selected = prefs.intervalSec,
            label = { "$it s" },
            onSelect = vm::setInterval,
        )
        HelperText("Shell tables refresh every ${MonitorPrefs.SHELL_MIN_SEC} s at most.")

        // The slider moves a local value; the setting is saved when the finger lifts.
        var sp by remember(prefs.textSp) { mutableFloatStateOf(prefs.textSp) }
        SliderRow(
            title = "Text size",
            valueText = spText(sp),
            value = sp,
            range = MonitorPrefs.MIN_SP..MonitorPrefs.MAX_SP,
            steps = TEXT_STEPS,
            onChange = { sp = it },
            onChangeFinished = { vm.setTextSize(sp) },
        )
        // The sample is decoration for the slider; its text is not read as a setting.
        Text(
            "[user@phone ~]$ cat /proc/meminfo",
            style = TextStyle(fontFamily = Hack, fontSize = sp.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(horizontal = SidePadding)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
                .padding(12.dp),
        )
        TextButton(
            onClick = { vm.setTextSize(MonitorPrefs.DEFAULT_SP) },
            enabled = prefs.textSp != MonitorPrefs.DEFAULT_SP || sp != MonitorPrefs.DEFAULT_SP,
            modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
        ) { Text("Reset to 12") }

        SwitchRow("Banner on the sys page", "Show the SYSTEM READOUT MONITOR lines at the top.", prefs.banner, { on -> vm.update { it.copy(banner = on) } })
        SwitchRow("Open on the last page", "Start on the page you used last.", prefs.rememberPage, { on -> vm.update { it.copy(rememberPage = on) } })

        val shown = PageOrder.shown(prefs).size
        val all = PageOrder.order(prefs).size
        CategoryRow(Route.DISPLAY_PAGES.title, "$shown shown, ${all - shown} hidden", onClick = { onOpen(Route.DISPLAY_PAGES) })
    }
}

/** 8 to 20 sp in 0.5 steps: 25 values, so 23 steps between the ends. */
private val TEXT_STEPS = ((MonitorPrefs.MAX_SP - MonitorPrefs.MIN_SP) * 2).toInt() - 1
