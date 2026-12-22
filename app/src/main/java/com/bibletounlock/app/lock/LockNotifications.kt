package com.bibletounlock.app.lock

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bibletounlock.app.MainActivity
import com.bibletounlock.app.R

enum class StopReason { USAGE_ACCESS_MISSING, OVERLAY_MISSING, NOT_ALLOWED }

class LockNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    init {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(STATUS_CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(context.getString(R.string.lock_channel_status))
                    .setShowBadge(false)
                    .build(),
                NotificationChannelCompat.Builder(ALERT_CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.lock_channel_alerts))
                    .build(),
            ),
        )
    }

    /** [balanceSeconds] is null until the bank has been read. */
    fun status(balanceSeconds: Long?): Notification = NotificationCompat.Builder(context, STATUS_CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(context.getString(R.string.lock_status_title))
        .setContentText(balanceSeconds?.let(::balanceText))
        .setContentIntent(openApp())
        .addAction(0, context.getString(R.string.lock_action_open), openApp())
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setShowWhen(false)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .build()

    fun updateStatus(balanceSeconds: Long?) = notify(STATUS_ID, status(balanceSeconds))

    fun showStopped(reason: StopReason) {
        val text = context.getString(
            when (reason) {
                StopReason.USAGE_ACCESS_MISSING -> R.string.lock_stopped_usage
                StopReason.OVERLAY_MISSING -> R.string.lock_stopped_overlay
                StopReason.NOT_ALLOWED -> R.string.lock_stopped_system
            },
        )
        notify(
            STOPPED_ID,
            NotificationCompat.Builder(context, ALERT_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.lock_stopped_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .build(),
        )
    }

    fun clearStopped() = manager.cancel(STOPPED_ID)

    /** Without the notification permission the system drops this silently; the service itself still runs. */
    @SuppressLint("MissingPermission")
    private fun notify(id: Int, notification: Notification) {
        if (manager.areNotificationsEnabled()) manager.notify(id, notification)
    }

    private fun balanceText(seconds: Long): String {
        val minutes = (seconds / 60).toInt()
        return when {
            seconds <= 0 -> context.getString(R.string.lock_status_empty)
            minutes == 0 -> context.getString(R.string.lock_status_under_minute)
            else -> context.resources.getQuantityString(R.plurals.lock_status_minutes, minutes, minutes)
        }
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val STATUS_ID = 1
        private const val STOPPED_ID = 2
        private const val STATUS_CHANNEL = "lock_status"
        private const val ALERT_CHANNEL = "lock_alerts"
    }
}
