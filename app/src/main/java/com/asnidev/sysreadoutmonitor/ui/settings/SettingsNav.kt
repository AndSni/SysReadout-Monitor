package com.asnidev.sysreadoutmonitor.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.asnidev.sysreadoutmonitor.data.Feature

/**
 * The settings back stack: a list of routes, the category list first. No navigation library
 * (plan section 0); about 15 screens with no arguments but the consent screen's [feature].
 */
@Stable
class SettingsNav(stack: List<Route>, feature: Feature?) {

    /** Never empty; [Route.ROOT] is always first. */
    var stack: List<Route> by mutableStateOf(stack.ifEmpty { listOf(Route.ROOT) })
        private set

    /** The feature a deep link asked for (the consent screen switches it on after "Accept"). */
    var feature: Feature? by mutableStateOf(feature)
        private set

    val current: Route get() = stack.last()

    /** Opens [route] on top of the current screen. */
    fun push(route: Route) {
        if (route != current) stack = stack + route
    }

    /** The consent screen for [feature], on top of the current screen (a switch without the consent). */
    fun pushConsent(feature: Feature) {
        this.feature = feature
        push(Route.BACKGROUND_CONSENT)
    }

    /** One level up. False on the category list: the caller then closes the activity. */
    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack = stack.dropLast(1)
        return true
    }

    /** A deep link (a new intent): the stack from the category list down to [route]. */
    fun open(route: Route, feature: Feature?) {
        stack = Route.stackFor(route)
        this.feature = feature
    }

    companion object {
        /** Saved as paths, the feature first ("" for none). */
        val Saver = listSaver<SettingsNav, String>(
            save = { nav -> listOf(nav.feature?.name.orEmpty()) + nav.stack.map { it.path } },
            restore = { saved ->
                val routes = saved.drop(1).mapNotNull(Route::byPath)
                SettingsNav(routes.ifEmpty { listOf(Route.ROOT) }, Route.feature(saved.firstOrNull()))
            },
        )
    }
}

/** The nav state, kept across rotation and process death; [start] and [feature] are used only the first time. */
@Composable
fun rememberSettingsNav(start: Route, feature: Feature?): SettingsNav =
    rememberSaveable(saver = SettingsNav.Saver) { SettingsNav(Route.stackFor(start), feature) }

/**
 * Shows the screen on top of [nav]. Back and the Up arrow go one level up; on the category
 * list, back is left to the system (it closes the activity, with the predictive-back animation
 * to the pages) and Up calls [onFinish].
 */
@Composable
fun SettingsHost(vm: SettingsViewModel, nav: SettingsNav, onFinish: () -> Unit) {
    // Each screen keeps its scroll position while it is on the stack; a popped one starts fresh next time.
    val holder = rememberSaveableStateHolder()
    val up: () -> Unit = {
        val leaving = nav.current
        if (nav.pop()) holder.removeState(leaving.path) else onFinish()
    }
    BackHandler(enabled = nav.stack.size > 1, onBack = up)

    val route = nav.current
    // Shizuku listeners and its helper only while a screen shows its state (security review I3).
    SideEffect { vm.holdShizuku(route.needsShizuku) }
    holder.SaveableStateProvider(route.path) {
        when (route) {
            Route.ROOT -> CategoryList(vm, onOpen = nav::push, onUp = up)
            Route.DISPLAY -> DisplayScreen(vm, onOpen = nav::push, onUp = up)
            Route.DISPLAY_PAGES -> PagesScreen(vm, onUp = up)
            Route.ABOUT -> AboutScreen(vm, onOpen = nav::push, onUp = up)
            Route.ABOUT_FONT -> FontLicenceScreen(onUp = up)
            Route.ACCESS -> AccessScreen(vm, onOpen = nav::push, onUp = up)
            Route.ACCESS_SHIZUKU -> ShizukuScreen(vm, onUp = up)
            Route.DNS -> DnsScreen(vm, onOpen = nav::push, onUp = up)
            Route.JOURNAL -> JournalScreen(vm, onOpen = nav::push, onUp = up)
            Route.WIDGETS -> WidgetsScreen(vm, onConsent = nav::pushConsent, onUp = up)
            Route.BACKGROUND -> BackgroundScreen(vm, onUp = up)
            Route.BACKGROUND_CONSENT -> ConsentScreen(vm, nav.feature, onDone = up)
            Route.NOTIFICATIONS, Route.NOTIFICATIONS_READOUT ->
                NotificationsScreen(vm, onOpen = nav::push, onConsent = nav::pushConsent, onUp = up)
            Route.NOTIFICATIONS_READOUT_VALUES -> ReadoutValuesScreen(vm, onOpen = nav::push, onUp = up)
            // The status-bar value comes in phase 6.
            else -> LaterScreen(route, onUp = up)
        }
    }
    NoticeHost(vm)
}

/**
 * The view model's one-time notices ("Notifications are blocked." after a refusal) as a
 * snackbar over whatever screen is on top: the screen that asked may be gone by then.
 */
@Composable
private fun NoticeHost(vm: SettingsViewModel) {
    val grants = LocalGrants.current
    val notice by vm.notice.collectAsState()
    val host = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        val n = notice ?: return@LaunchedEffect
        val result = host.showSnackbar(n.text, actionLabel = n.action?.label, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed && n.action == NoticeAction.NOTIFICATION_SETTINGS) grants.appNotificationSettings()
        vm.noticeShown()
    }
    Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
        SnackbarHost(host)
    }
}
