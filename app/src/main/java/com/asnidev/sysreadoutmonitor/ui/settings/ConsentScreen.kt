package com.asnidev.sysreadoutmonitor.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.widget.Background

/** The texts of the consent screen (spec 5.2). Pure. */
object ConsentText {
    const val TITLE = "Run SR Monitor in the background?"
    const val INTRO = "If you switch this on, SR Monitor:"

    fun points(intervalSec: Int): List<String> = listOf(
        "runs a foreground service with a silent notification;",
        "reads your chosen values every $intervalSec s while the screen is on, and once a minute while it is off;",
        "keeps 24 hours of history on this phone only and sends nothing;",
        "uses some battery.",
    )

    const val OFF_AT_ANY_TIME = "You can switch it off at any time in settings or from the notification."
    const val NOTIFICATIONS_NEXT = "Android asks next if SR Monitor may show notifications."

    /** The one block for the feature that asked; null for none. */
    fun block(f: Feature?): String? = when (f) {
        Feature.WIDGETS -> "For widgets: your widgets update live. A widget shows -- when its value is not available."
        Feature.STATUS -> "For the status-bar value: a number in the status bar shows your chosen value. Anyone who sees your screen can read it."
        Feature.READOUT -> "For the permanent readout: a notification shows your chosen values. You decide what the lock screen shows."
        null -> null
    }
}

/**
 * `background/consent` (spec 5.2): the one screen that stores the background consent. Back,
 * Up and Cancel change nothing. "Accept, switch on" stores the consent and switches [feature]
 * on; for the status-bar value and the readout on Android 13 and newer, Android then asks for
 * the notification permission, and a refusal switches the feature off again (see
 * [SettingsViewModel.notificationsAnswered]). Works; plain look.
 */
@Composable
fun ConsentScreen(vm: SettingsViewModel, feature: Feature?, onDone: () -> Unit) {
    val grants = LocalGrants.current
    val prefs = vm.prefs.collectAsState().value
    val interval = prefs?.widgetIntervalSec ?: 2
    val touch = rememberTouchGuard()
    val asksNotifications = feature != null && feature != Feature.WIDGETS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    SettingsScaffold(
        Route.BACKGROUND.title,
        onUp = onDone,
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = SidePadding, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
                    // A consent tap that came through another app's window does nothing (L9).
                    Button(
                        onClick = touch.guard {
                            vm.accept(feature)
                            if (feature != null && vm.needsNotificationPermission(feature)) {
                                vm.waitForNotifications(feature)
                                grants.askNotificationPermission()
                            }
                            onDone()
                        },
                        enabled = prefs != null,
                        modifier = Modifier.heightIn(min = 48.dp).then(touch.modifier),
                    ) { Text("Accept, switch on") }
                }
            }
        },
    ) {
        Text(
            ConsentText.TITLE,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = SidePadding, vertical = 16.dp).semantics { heading() },
        )
        Body(ConsentText.INTRO)
        ConsentText.points(interval).forEach { Bullet(it) }
        // The cost and the one feature block stand out as cards: they are what the user decides on.
        SettingsCard(Modifier.padding(top = 12.dp)) {
            Text(
                Background.BATTERY_COST,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(SidePadding),
            )
        }
        ConsentText.block(feature)?.let { block ->
            SettingsCard {
                Text(block, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(SidePadding))
            }
        }
        Body(ConsentText.OFF_AT_ANY_TIME, top = 16.dp)
        if (asksNotifications) HelperText(ConsentText.NOTIFICATIONS_NEXT)
    }
}

/** A bullet with a hanging indent: the text wraps under the text, not under the dot. The dot is decorative. */
@Composable
private fun Bullet(text: String) {
    Row(Modifier.padding(start = SidePadding, end = SidePadding, top = 4.dp, bottom = 4.dp)) {
        Text("•", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(24.dp).clearAndSetSemantics {})
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Body(text: String, top: Dp = 6.dp) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = SidePadding, end = SidePadding, top = top, bottom = 6.dp),
    )
}
