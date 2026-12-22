package com.bibletounlock.app.ui.home

import com.bibletounlock.app.domain.LedgerEntry
import com.bibletounlock.app.domain.LedgerType
import com.bibletounlock.app.domain.WindowMode
import com.bibletounlock.app.ui.checklist.PermissionStatus

enum class AppLockState { LOCKING_OFF, NOT_WORKING, QUIET, FREE, OPEN, LOCKED_EMPTY }

/** Mirrors the decision order in docs/ARCHITECTURE.md, for display only. */
fun appLockState(
    lockingEnabled: Boolean,
    working: Boolean,
    activeModes: Set<WindowMode>,
    balanceSeconds: Long,
): AppLockState = when {
    !lockingEnabled -> AppLockState.LOCKING_OFF
    !working -> AppLockState.NOT_WORKING
    WindowMode.QUIET in activeModes -> AppLockState.QUIET
    WindowMode.FREE in activeModes -> AppLockState.FREE
    balanceSeconds > 0 -> AppLockState.OPEN
    else -> AppLockState.LOCKED_EMPTY
}

enum class HomeNotice { NONE, LOCKING_OFF, USAGE_MISSING, OVERLAY_MISSING, BOTH_MISSING, NOT_RUNNING }

/** [serviceSettled] is false while the service may still be starting, to avoid a false alarm. */
fun homeNotice(
    lockingEnabled: Boolean,
    hasLockedApps: Boolean,
    permissions: PermissionStatus,
    running: Boolean,
    serviceSettled: Boolean,
): HomeNotice = when {
    !lockingEnabled -> if (hasLockedApps) HomeNotice.LOCKING_OFF else HomeNotice.NONE
    !permissions.usageAccess && !permissions.overlay -> HomeNotice.BOTH_MISSING
    !permissions.usageAccess -> HomeNotice.USAGE_MISSING
    !permissions.overlay -> HomeNotice.OVERLAY_MISSING
    hasLockedApps && serviceSettled && !running -> HomeNotice.NOT_RUNNING
    else -> HomeNotice.NONE
}

data class ActivityRow(val timestamp: Long, val type: LedgerType, val seconds: Long, val packageName: String?)

private const val SESSION_GAP_MILLIS = 10 * 60_000L

/**
 * Spending is recorded in small ticks, so neighbouring entries for the same app are joined into one row.
 * [entries] are newest first, as is the result.
 */
fun summariseActivity(entries: List<LedgerEntry>, limit: Int): List<ActivityRow> {
    val rows = mutableListOf<ActivityRow>()
    var oldestInRow = 0L
    for (entry in entries) {
        val seconds = kotlin.math.abs(entry.deltaSeconds)
        if (seconds == 0L) continue
        val last = rows.lastOrNull()
        val joins = last != null && entry.type == LedgerType.SPEND_APP && last.type == entry.type &&
            last.packageName == entry.packageName && oldestInRow - entry.timestamp <= SESSION_GAP_MILLIS
        if (joins) {
            rows[rows.lastIndex] = last.copy(seconds = last.seconds + seconds)
        } else {
            if (rows.size == limit) break
            rows += ActivityRow(entry.timestamp, entry.type, seconds, entry.packageName)
        }
        oldestInRow = entry.timestamp
    }
    return rows
}
