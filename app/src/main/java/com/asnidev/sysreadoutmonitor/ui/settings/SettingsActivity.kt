package com.asnidev.sysreadoutmonitor.ui.settings

import android.app.PendingIntent
import android.app.TaskStackBuilder
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.ui.Grants

/**
 * The native settings (spec part A). Not exported: other apps can't open it, and our own
 * deep links (notifications, widgets, page links) use [intent] or [pendingIntent]. It follows the
 * system theme and font size by restarting (no configChanges in the manifest).
 */
class SettingsActivity : ComponentActivity() {

    private val vm: SettingsViewModel by viewModels()

    /** The grant flows; the same as the pages use. Shizuku has its own card on the access screen. */
    private val grants = Grants(
        this,
        onChanged = { vm.accessChanged() },
        onDnsMonitor = { on -> vm.setDnsMonitor(on) },
        onNotificationsAnswered = { granted -> vm.notificationsAnswered(granted) },
    )

    /** A deep link that arrived while the activity was open; the nav takes it, then it is cleared. */
    private var link by mutableStateOf<Link?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // After a restore the saved stack wins; the intent's route was already applied once.
        val start = Link.of(intent)
        setContent {
            SettingsTheme {
                val nav = rememberSettingsNav(start.route, start.feature)
                val pending = link
                LaunchedEffect(pending) {
                    if (pending != null) {
                        nav.open(pending.route, pending.feature)
                        link = null
                    }
                }
                CompositionLocalProvider(LocalGrants provides grants) {
                    SettingsHost(vm, nav, onFinish = ::finish)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        link = Link.of(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.resumed()
    }

    /** The screen an intent asks for; anything unknown is the category list. */
    private data class Link(val route: Route, val feature: Feature?) {
        companion object {
            fun of(intent: Intent?) = Link(
                Route.parse(intent?.getStringExtra(EXTRA_SETTINGS_ROUTE)),
                Route.feature(intent?.getStringExtra(EXTRA_FEATURE)),
            )
        }
    }

    companion object {
        /** A [Route.path], for example `notifications/status`. */
        const val EXTRA_SETTINGS_ROUTE = "com.asnidev.sysreadoutmonitor.SETTINGS_ROUTE"

        /** A [Feature] name (`widgets`, `status`, `readout`), for the consent screen. */
        const val EXTRA_FEATURE = "com.asnidev.sysreadoutmonitor.FEATURE"

        /** Opens settings at [route] from inside the app (the gear, a page link). */
        fun intent(context: Context, route: Route = Route.ROOT, feature: Feature? = null): Intent =
            Intent(context, SettingsActivity::class.java)
                // One data URI per route and feature, so PendingIntents for different screens never merge.
                .setData(Uri.parse(Route.linkUri(route, feature)))
                .putExtra(EXTRA_SETTINGS_ROUTE, route.path)
                .apply { if (feature != null) putExtra(EXTRA_FEATURE, feature.name.lowercase()) }

        /**
         * For a notification or a widget: opens settings at [route] directly (no trampoline,
         * which Android 12 and newer block), with the pages below it, so back and Up from the
         * deep link lead to the pages and not to the home screen. Immutable.
         */
        fun pendingIntent(context: Context, requestCode: Int, route: Route, feature: Feature? = null): PendingIntent =
            TaskStackBuilder.create(context)
                .addNextIntentWithParentStack(intent(context, route, feature))
                .getPendingIntent(requestCode, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

/** The grant flows of the settings activity (and of the widget configure activity), for the screens that ask for access. */
val LocalGrants = staticCompositionLocalOf<Grants> { error("LocalGrants: only inside SettingsActivity or WidgetConfigActivity") }
