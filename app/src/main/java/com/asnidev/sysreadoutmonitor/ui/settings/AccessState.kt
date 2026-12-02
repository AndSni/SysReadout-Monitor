package com.asnidev.sysreadoutmonitor.ui.settings

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.monitor.UsageSource

/**
 * The 8 rows of "Permissions and Shizuku" (spec 2.6 category 5). [access] is the page access
 * it grants; null for "Show notifications", which no page needs.
 */
enum class AccessItem(val title: String, val usedFor: String, val access: Access?) {
    USAGE("Usage access", "Screen time, traffic, app sizes, app and screen events", Access.USAGE),
    NOTIFICATIONS("Notification access", "Notification counts and events, now playing", Access.NOTIFICATIONS),
    LOCATION("Location", "GPS, satellites, Wi-Fi name and networks, serving cell, sunrise", Access.LOCATION),
    NEARBY("Nearby devices", "Bluetooth devices and their signal on the scan page", Access.NEARBY),
    PHONE("Phone", "5G and LTE-CA link details", Access.PHONE),
    BLUETOOTH("Bluetooth", "Connected Bluetooth devices and their battery", Access.BLUETOOTH),
    ACTIVITY("Physical activity", "Steps", Access.ACTIVITY),
    POST_NOTIFICATIONS("Show notifications", "The notifications of the live widgets and the readout", null),
}

/** What the row's button does. */
enum class GrantAction(val label: String) {
    /** The system dialog (runtime permission) or the matching system screen (special access). */
    GRANT("Grant"),
    /** Android does not show the dialog any more ("Don't ask again", or before Android 13 for notifications). */
    OPEN_SETTINGS("Open Android settings"),
}

/**
 * One row. [blockedForever]: only Android's settings can grant it now (spec 2.6: after "Don't
 * ask again" the button changes to "Open Android settings").
 */
data class AccessRow(val item: AccessItem, val granted: Boolean, val blockedForever: Boolean) {
    val status: String get() = if (granted) "Granted" else "Not granted"
    val action: GrantAction? get() = when {
        granted -> null
        blockedForever -> GrantAction.OPEN_SETTINGS
        else -> GrantAction.GRANT
    }
}

/** The rules of the access rows. Pure: the reader below feeds it what Android says. */
object AccessState {

    /**
     * A runtime permission the app asked for in this process, still refused, and for which
     * Android gives no rationale any more: the dialog will not show again (second refusal or
     * "Don't ask again"). Before the first request the rationale is false too, so "asked" is
     * needed to tell the two apart.
     */
    fun blockedForever(asked: Boolean, granted: Boolean, rationale: Boolean): Boolean = asked && !granted && !rationale

    /** "5 of 8 granted". */
    fun summary(rows: List<AccessRow>): String = "${rows.count { it.granted }} of ${rows.size} granted"

    /**
     * The rows in [AccessItem] order. [dialog]: the item is granted through a runtime dialog
     * (special access opens a system screen, which never blocks).
     */
    fun rows(
        granted: (AccessItem) -> Boolean,
        dialog: (AccessItem) -> Boolean,
        asked: (AccessItem) -> Boolean,
        rationale: (AccessItem) -> Boolean,
    ): List<AccessRow> = AccessItem.entries.map { item ->
        val ok = granted(item)
        AccessRow(item, ok, dialog(item) && blockedForever(asked(item), ok, rationale(item)))
    }
}

/** Reads the access states from Android. Thin: every rule is in [AccessState]. */
object AccessReader {

    fun rows(activity: Activity, asked: Set<AccessItem>): List<AccessRow> {
        val notificationsBelow13 = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        return AccessState.rows(
            granted = { granted(activity, it) },
            dialog = { it.access?.isRuntime == true || (it == AccessItem.POST_NOTIFICATIONS && !notificationsBelow13) },
            asked = { it in asked },
            rationale = { item -> permissions(item).any { activity.shouldShowRequestPermissionRationale(it) } },
        ).map { row ->
            // Before Android 13 there is no dialog: only the app's notification settings switch them on.
            if (row.item == AccessItem.POST_NOTIFICATIONS && notificationsBelow13 && !row.granted) row.copy(blockedForever = true) else row
        }
    }

    fun granted(activity: Activity, item: AccessItem): Boolean = when (item) {
        AccessItem.USAGE -> UsageSource(activity).hasAccess()
        // The grant itself; the listener connects a moment after it.
        AccessItem.NOTIFICATIONS -> activity.packageName in NotificationManagerCompat.getEnabledListenerPackages(activity)
        AccessItem.POST_NOTIFICATIONS -> NotificationManagerCompat.from(activity).areNotificationsEnabled()
        else -> item.access?.runtimeGranted(activity) ?: true
    }

    /** The runtime permissions behind [item]; empty for special access. */
    fun permissions(item: AccessItem): List<String> = when {
        item == AccessItem.POST_NOTIFICATIONS ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
        item.access?.isRuntime == true -> item.access.permissions
        else -> emptyList()
    }

    /** Usage or notification access is missing: step 4 of the Shizuku card can switch them on. */
    fun specialAccessMissing(activity: Activity): Boolean =
        !granted(activity, AccessItem.USAGE) || !granted(activity, AccessItem.NOTIFICATIONS)
}
