package com.asnidev.sysreadoutmonitor.widget

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.asnidev.sysreadoutmonitor.R

/** What Android does with one of our channels now (spec 4.2). */
enum class ChannelState {
    OK,

    /** All notifications of the app are off (or POST_NOTIFICATIONS is refused). */
    APP_BLOCKED,

    /** The channel is "None" or "Min" in Android settings: no status-bar icon, or nothing at all. */
    HIDDEN,

    /** The channel does not exist yet (the service has not run since the install). */
    MISSING;

    companion object {
        /** Pure: from the app switch and the channel importance (null: no channel). */
        fun of(appEnabled: Boolean, importance: Int?): ChannelState = when {
            !appEnabled -> APP_BLOCKED
            importance == null -> MISSING
            importance <= NotificationManager.IMPORTANCE_MIN -> HIDDEN
            else -> OK
        }
    }
}

/**
 * The three notification channels (spec 4.2). All silent: no sound, no vibration, no badge, no
 * lights. The importance is only the start value: the user can change it in Android settings.
 */
object Channels {
    /** Type a, the status-bar value. */
    const val STATUS = "status_value"

    /** Type b, the permanent readout. The id of 0.2.0's one channel, so the user's settings for it stay. */
    const val READOUT = "widgets"

    /**
     * The anchor while only widgets are on. LOW, not MIN as spec 4.2 says: Android raises a MIN
     * channel of a foreground-service notification to LOW anyway (plan section 2).
     */
    const val SERVICE = "service"

    /** Creates or updates the channels; only the name and the description of an existing one change. */
    fun ensure(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        listOf(
            Triple(STATUS, R.string.channel_status, R.string.channel_status_desc),
            Triple(READOUT, R.string.channel_readout, R.string.channel_readout_desc),
            Triple(SERVICE, R.string.channel_service, R.string.channel_service_desc),
        ).forEach { (id, name, desc) ->
            val ch = NotificationChannel(id, context.getString(name), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(desc)
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(false)
            }
            runCatching { nm.createNotificationChannel(ch) }
        }
    }

    /** The state of channel [id] now. A binder call: not per recomposition. */
    fun state(context: Context, id: String): ChannelState {
        val enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val importance = runCatching { context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(id)?.importance }.getOrNull()
        return ChannelState.of(enabled, importance)
    }
}
