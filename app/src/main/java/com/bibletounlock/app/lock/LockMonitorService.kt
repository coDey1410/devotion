package com.bibletounlock.app.lock

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.bibletounlock.app.AppContainer
import com.bibletounlock.app.MainActivity
import com.bibletounlock.app.appContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Hosts [LockEngine] and shows its state. Holds no wake lock; all polling stops while the screen is off or locked. */
class LockMonitorService : LifecycleService() {
    private val container: AppContainer by lazy { appContainer }
    private val engine: LockEngine by lazy { container.lockEngine }
    private val notifications by lazy { LockNotifications(this) }
    private val overlay by lazy { ShieldOverlay(this, ShieldActions()) { stop(StopReason.OVERLAY_MISSING) } }
    private val interactive = MutableStateFlow(false)
    private var started = false
    private var stopping = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            interactive.value = when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> false
                Intent.ACTION_USER_PRESENT -> true
                else -> isUnlocked()
            }
            if (interactive.value) checkPermissions()
        }
    }

    /** Called on a binder thread as soon as a permission changes, so nothing has to poll for it. */
    private val permissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        lifecycleScope.launch { checkPermissions() }
    }

    override fun onCreate() {
        super.onCreate()
        // First of all: the system allows only a few seconds between the start request and this call.
        if (!enterForeground()) return
        started = true
        _running.value = true
        notifications.clearStopped()

        interactive.value = isUnlocked()
        val screenEvents = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, screenEvents, ContextCompat.RECEIVER_NOT_EXPORTED)
        val ops = getSystemService(AppOpsManager::class.java)
        ops.startWatchingMode(AppOpsManager.OPSTR_GET_USAGE_STATS, packageName, permissionListener)
        ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, permissionListener)
        if (!checkPermissions()) return

        lifecycleScope.launch(Dispatchers.Default) { engine.run(interactive) }
        lifecycleScope.launch {
            combine(engine.shield, container.settings.settings, ::Pair).collect { (shield, settings) ->
                overlay.render(shield, settings)
            }
        }
        lifecycleScope.launch {
            engine.balanceSeconds.distinctUntilChangedBy { if (it == null || it <= 0) it else it / 60 + 1 }
                .collect { if (!stopping) notifications.updateStatus(it) }
        }
        lifecycleScope.launch {
            combine(container.settings.settings, container.rules.lockedApps) { settings, apps ->
                settings.lockingEnabled && apps.any { it.enabled }
            }.first { needed -> !needed }
            stop(null)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // Every startForegroundService call has to be answered, also when the service already runs.
        if (!enterForeground() || stopping) return START_NOT_STICKY
        return START_STICKY
    }

    override fun onDestroy() {
        if (started) {
            unregisterReceiver(screenReceiver)
            getSystemService(AppOpsManager::class.java).stopWatchingMode(permissionListener)
            overlay.hide()
        }
        _running.value = false
        // Cancels the engine, which writes uncharged seconds before it finishes.
        super.onDestroy()
    }

    private fun enterForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        val notification = notifications.status(if (started) engine.balanceSeconds.value else null)
        ServiceCompat.startForeground(this, LockNotifications.STATUS_ID, notification, type)
        true
    } catch (_: IllegalStateException) {
        // ForegroundServiceStartNotAllowedException, for example when Android restarts us in the background.
        stop(StopReason.NOT_ALLOWED)
        false
    }

    private fun checkPermissions(): Boolean {
        val missing = when {
            !container.usage.hasUsageAccess() -> StopReason.USAGE_ACCESS_MISSING
            !Settings.canDrawOverlays(this) -> StopReason.OVERLAY_MISSING
            else -> return true
        }
        stop(missing)
        return false
    }

    private fun stop(reason: StopReason?) {
        if (stopping) return
        stopping = true
        _running.value = false
        reason?.let(notifications::showStopped)
        stopSelf()
    }

    private fun isUnlocked() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private inner class ShieldActions : ShieldOverlay.Actions {
        override fun read() = open(
            Intent(this@LockMonitorService, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_READER, true),
        )

        override fun goHome() = open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))

        override fun peek() {
            lifecycleScope.launch { engine.usePeek() }
        }

        override fun continueUse() {
            lifecycleScope.launch { engine.continueFromPause() }
        }

        /** Starts the next screen while our window is still visible: Android requires that for a background start. */
        private fun open(intent: Intent) {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            lifecycleScope.launch { engine.leave() }
        }
    }

    companion object {
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }
}
