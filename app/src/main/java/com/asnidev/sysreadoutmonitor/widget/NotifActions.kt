package com.asnidev.sysreadoutmonitor.widget

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.asnidev.sysreadoutmonitor.SrmApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The notifications' delete intent and "Switch off" action (spec 4.6). Not exported: only our
 * own PendingIntents reach it. A broadcast, not a service intent: a service start from the
 * background is not allowed on Android 12 and newer.
 */
class NotifActions : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val kind = NotifKind.byTag(intent.getStringExtra(EXTRA_KIND)) ?: return
        val action = intent.action
        if (action != ACTION_DISMISSED && action != ACTION_SWITCH_OFF) return
        val pending = goAsync()
        val app = SrmApp.of(context)
        app.scope.launch {
            try {
                // A cold start by the broadcast: the settings must be loaded before they change.
                withTimeoutOrNull(LOAD_MS) { app.loadedPrefs() } ?: return@launch
                if (action == ACTION_DISMISSED) Background.dismissed(context, kind) else Background.switchOff(context, kind)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DISMISSED = "com.asnidev.sysreadoutmonitor.widget.NOTIF_DISMISSED"
        const val ACTION_SWITCH_OFF = "com.asnidev.sysreadoutmonitor.widget.NOTIF_SWITCH_OFF"
        const val EXTRA_KIND = "kind"
        private const val LOAD_MS = 5_000L

        /** The explicit broadcast for [action] and [kind]; the debug extra `simulate_dismiss` sends it too. */
        fun intent(context: Context, action: String, kind: NotifKind): Intent =
            Intent(context, NotifActions::class.java)
                .setAction(action)
                // One data URI per action and kind, so the PendingIntents never replace each other.
                .setData(Uri.parse("srm-notif://${action.substringAfterLast('.').lowercase()}/${kind.tag}"))
                .putExtra(EXTRA_KIND, kind.tag)

        fun pendingIntent(context: Context, action: String, kind: NotifKind): PendingIntent =
            PendingIntent.getBroadcast(
                context, kind.id, intent(context, action, kind),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
