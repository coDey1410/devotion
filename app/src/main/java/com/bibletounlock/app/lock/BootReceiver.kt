package com.bibletounlock.app.lock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.bibletounlock.app.appContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Both broadcasts are exempt from the Android 12 ban on starting foreground services from the background, and
 * specialUse is not among the types Android 14 and 15 forbid at boot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeoutOrNull(TIMEOUT_MILLIS) { context.appContainer.lock.sync() }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object { const val TIMEOUT_MILLIS = 8_000L }
}
