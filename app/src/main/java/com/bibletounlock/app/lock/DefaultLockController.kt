package com.bibletounlock.app.lock

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.bibletounlock.app.domain.LockController
import com.bibletounlock.app.domain.RulesRepository
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.UsageReader
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DefaultLockController(
    context: Context,
    private val settings: SettingsRepository,
    private val rules: RulesRepository,
    private val usage: UsageReader,
) : LockController {
    private val context = context.applicationContext
    private val mutex = Mutex()

    override val running: StateFlow<Boolean> = LockMonitorService.running

    override suspend fun sync() = mutex.withLock {
        val wanted = settings.settings.first().lockingEnabled && rules.lockedApps.first().any { it.enabled }
        val possible = usage.hasUsageAccess() && Settings.canDrawOverlays(context)
        val service = Intent(context, LockMonitorService::class.java)
        when {
            wanted && possible -> if (!running.value) {
                try {
                    ContextCompat.startForegroundService(context, service)
                } catch (_: IllegalStateException) {
                    // ForegroundServiceStartNotAllowedException (API 31+): we are in the background. The next sync
                    // from an open screen will succeed.
                    LockNotifications(context).showStopped(StopReason.NOT_ALLOWED)
                }
            }
            // If a start is still on its way, the service sees for itself that it is not needed. Stopping it
            // before it reaches startForeground would crash the app.
            running.value -> context.stopService(service)
        }
        Unit
    }
}
