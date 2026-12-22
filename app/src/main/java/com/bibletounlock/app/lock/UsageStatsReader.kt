package com.bibletounlock.app.lock

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.bibletounlock.app.domain.AppUsage
import com.bibletounlock.app.domain.Clock
import com.bibletounlock.app.domain.InstalledApp
import com.bibletounlock.app.domain.UsageReader
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class UsageStatsReader(context: Context, private val clock: Clock) : UsageReader {
    private val context = context.applicationContext
    private val stats = this.context.getSystemService(UsageStatsManager::class.java)
    private val events = SystemUsageEvents(this.context)
    private val protectedApps = ProtectedApps(this.context)

    override fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val op = AppOpsManager.OPSTR_GET_USAGE_STATS
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(op, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(op, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT &&
            context.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Sums daily buckets rather than events, because Android keeps events only for a few days. A bucket is about
     * a day long and need not start at midnight, so the period can be up to half a day longer or shorter than 7 days.
     * queryAndAggregateUsageStats is avoided: it may pick weekly buckets that reach much further back.
     */
    override suspend fun last7Days(): List<AppUsage> = withContext(Dispatchers.IO) {
        if (!hasUsageAccess()) return@withContext emptyList()
        val now = clock.now()
        val from = now - WEEK_MILLIS
        val buckets = stats.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, from, now).orEmpty().map {
            UsageBucket(it.packageName, it.firstTimeStamp, it.lastTimeStamp, it.totalTimeInForeground)
        }
        val totals = sumBuckets(buckets, from)
        val launchers = protectedApps.launchers()
        launchableApps().filter { it.packageName !in launchers }.mapNotNull { app ->
            totals[app.packageName]?.let { AppUsage(app.packageName, app.label, it) }
        }.sortedByDescending { it.totalMillisLast7Days }
    }

    override suspend fun lockableApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val excluded = protectedApps.find()
        launchableApps().filter { it.packageName !in excluded }.sortedBy { it.label.lowercase() }
    }

    override suspend fun opensToday(packageName: String): Int = withContext(Dispatchers.IO) {
        val now = clock.now()
        val zone = ZoneId.systemDefault()
        val midnight = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        countOpens(events.between(midnight, now + 1), packageName)
    }

    private fun launchableApps(): List<InstalledApp> {
        val packages = context.packageManager
        return packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .map { InstalledApp(it.packageName, it.loadLabel(packages).toString()) }
    }

    private companion object { const val WEEK_MILLIS = 7 * 24 * 60 * 60_000L }
}

/** Reads the system's event log; blocking, so call it off the main thread. Returns nothing without usage access. */
class SystemUsageEvents(context: Context) : UsageEventSource {
    private val stats = context.getSystemService(UsageStatsManager::class.java)

    override fun between(from: Long, until: Long): List<UsageEvent> {
        // Null or an IllegalStateException while the user's storage is still locked after a restart.
        val log: UsageEvents = try {
            stats.queryEvents(from, until)
        } catch (_: IllegalStateException) {
            null
        } catch (_: SecurityException) {
            null
        } ?: return emptyList()
        val event = UsageEvents.Event()
        return buildList {
            while (log.getNextEvent(event)) {
                val type = event.eventType.toType() ?: continue
                add(UsageEvent(event.timeStamp, type, event.packageName, event.className))
            }
        }
    }

    /** Types missing on older Android versions are simply never reported there. */
    private fun Int.toType(): UsageEventType? = when (this) {
        UsageEvents.Event.ACTIVITY_RESUMED -> UsageEventType.RESUMED
        UsageEvents.Event.ACTIVITY_PAUSED -> UsageEventType.PAUSED
        UsageEvents.Event.ACTIVITY_STOPPED -> UsageEventType.STOPPED
        UsageEvents.Event.SCREEN_NON_INTERACTIVE -> UsageEventType.SCREEN_OFF
        UsageEvents.Event.KEYGUARD_SHOWN -> UsageEventType.KEYGUARD_SHOWN
        UsageEvents.Event.DEVICE_SHUTDOWN -> UsageEventType.SHUTDOWN
        else -> null
    }
}
