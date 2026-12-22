package com.bibletounlock.app.lock

import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.WindowMode
import java.time.LocalDateTime

enum class BlockReason { BANK_EMPTY, QUIET_WINDOW }

sealed interface LockDecision {
    data class Allow(val charge: Boolean) : LockDecision
    data class Shield(val reason: BlockReason) : LockDecision
}

/** The rules of docs/ARCHITECTURE.md, "Lock decision, in order". */
object LockDecider {
    /** Coming back to an app within this time is the same visit: no second conscious pause. */
    const val SAME_VISIT_MILLIS = 60_000L

    fun decide(
        isLockedApp: Boolean,
        lockingEnabled: Boolean,
        peekActive: Boolean,
        windows: List<ScheduleWindow>,
        now: LocalDateTime,
        hasBalance: Boolean,
    ): LockDecision {
        if (!isLockedApp || !lockingEnabled || peekActive) return LockDecision.Allow(charge = false)
        return when (activeMode(windows, now)) {
            WindowMode.QUIET -> LockDecision.Shield(BlockReason.QUIET_WINDOW)
            WindowMode.FREE -> LockDecision.Allow(charge = false)
            null -> if (hasBalance) LockDecision.Allow(charge = true) else LockDecision.Shield(BlockReason.BANK_EMPTY)
        }
    }

    /** True when a charged visit starts: [sinceLastUseMillis] is null if the app was not used since the service started. */
    fun needsConsciousPause(decision: LockDecision, sinceLastUseMillis: Long?): Boolean =
        decision == LockDecision.Allow(charge = true) &&
            (sinceLastUseMillis == null || sinceLastUseMillis > SAME_VISIT_MILLIS)

    /** QUIET wins over FREE when both apply. */
    fun activeMode(windows: List<ScheduleWindow>, now: LocalDateTime): WindowMode? {
        val modes = windows.filter { it.contains(now) }.map { it.mode }
        return if (WindowMode.QUIET in modes) WindowMode.QUIET else modes.firstOrNull()
    }

    private fun ScheduleWindow.contains(now: LocalDateTime): Boolean {
        if (!enabled) return false
        val minute = now.hour * 60 + now.minute
        val today = now.dayOfWeek.value - 1
        if (endMinute > startMinute) return startsOn(today) && minute in startMinute until endMinute
        val yesterday = (today + 6) % 7
        return (startsOn(today) && minute >= startMinute) || (startsOn(yesterday) && minute < endMinute)
    }

    private fun ScheduleWindow.startsOn(day: Int) = daysMask and (1 shl day) != 0
}
