package com.bibletounlock.app.ui.checklist

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.bibletounlock.app.domain.UsageReader

data class PermissionStatus(
    val usageAccess: Boolean = false,
    val overlay: Boolean = false,
    val notifications: Boolean = false,
    val batteryUnrestricted: Boolean = false,
) {
    val canLock get() = usageAccess && overlay
}

fun interface PermissionReader { fun read(): PermissionStatus }

class AndroidPermissionReader(private val context: Context, private val usage: UsageReader) : PermissionReader {
    override fun read() = PermissionStatus(
        usageAccess = usage.hasUsageAccess(),
        overlay = Settings.canDrawOverlays(context),
        notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
        batteryUnrestricted = context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true,
    )
}
