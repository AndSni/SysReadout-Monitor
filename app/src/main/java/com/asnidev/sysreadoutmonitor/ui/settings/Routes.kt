package com.asnidev.sysreadoutmonitor.ui.settings

import com.asnidev.sysreadoutmonitor.data.Feature

/**
 * The screens of the settings activity. [path] is the deep-link name (`EXTRA_SETTINGS_ROUTE`):
 * its parent is the path without the last segment, and a top-level screen's parent is the
 * category list ([ROOT]). Pure, so the stack rules have JVM tests.
 */
enum class Route(val path: String, val title: String) {
    ROOT("", "Settings"),
    DISPLAY("display", "Pages and display"),
    DISPLAY_PAGES("display/pages", "Pages"),
    WIDGETS("widgets", "Live widgets"),
    NOTIFICATIONS("notifications", "Notifications"),
    NOTIFICATIONS_STATUS("notifications/status", "Status-bar value"),
    NOTIFICATIONS_STATUS_VALUE("notifications/status/value", "Value"),
    NOTIFICATIONS_READOUT("notifications/readout", "Permanent readout"),
    NOTIFICATIONS_READOUT_VALUES("notifications/readout/values", "Values"),
    BACKGROUND("background", "Background activity"),
    BACKGROUND_CONSENT("background/consent", "Background consent"),
    ACCESS("access", "Permissions and Shizuku"),
    ACCESS_SHIZUKU("access/shizuku", "Shizuku"),
    DNS("dns", "DNS and names"),
    JOURNAL("journal", "Event journal"),
    ABOUT("about", "About"),
    ABOUT_FONT("about/font", "Font licence");

    /** One level up; null only for [ROOT]. */
    val parent: Route?
        get() = if (this == ROOT) null else byPath(path.substringBeforeLast('/', "")) ?: ROOT

    companion object {
        /** Longer extras are not a route; they are not even looked at. */
        private const val MAX_PATH = 64

        fun byPath(path: String): Route? = entries.firstOrNull { it.path == path }

        /**
         * The route of a deep-link extra. Null, empty, too long or unknown (an extra from an
         * older version, or a typo in a debug command) gives the category list.
         */
        fun parse(s: String?): Route {
            val path = s?.takeIf { it.length <= MAX_PATH }?.trim()?.trim('/')?.lowercase() ?: return ROOT
            return byPath(path) ?: ROOT
        }

        /** The back stack for a deep link: the category list first, [route] last. */
        fun stackFor(route: Route): List<Route> = generateSequence(route) { it.parent }.toList().asReversed()

        /** The feature of `EXTRA_FEATURE` (`widgets`, `status`, `readout`); anything else is none. */
        fun feature(s: String?): Feature? = Feature.entries.firstOrNull { it.name.equals(s?.trim(), ignoreCase = true) }
    }
}
