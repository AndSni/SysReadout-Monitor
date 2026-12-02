package com.asnidev.sysreadoutmonitor.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.asnidev.sysreadoutmonitor.SrmApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Brings the widget service back after a reboot or an app update, and only when the user
 * has accepted the consent and a background feature is on. Also takes the `wake_lock` alarm.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val pending = goAsync()
                SrmApp.of(context).scope.launch {
                    try {
                        val prefs = withTimeoutOrNull(LOAD_MS) { SrmApp.of(context).loadedPrefs() }
                        if (prefs?.serviceWanted == true) WidgetService.start(context)
                    } finally {
                        pending.finish()
                    }
                }
            }
            ACTION_TICK -> WidgetService.tick(context)
        }
    }

    companion object {
        const val ACTION_TICK = "com.asnidev.sysreadoutmonitor.widget.TICK"
        private const val LOAD_MS = 5_000L
    }
}
