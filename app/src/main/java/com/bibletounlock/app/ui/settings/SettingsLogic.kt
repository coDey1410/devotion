package com.bibletounlock.app.ui.settings

import com.bibletounlock.app.domain.Settings
import kotlin.math.roundToInt

object SettingChoices {
    val dailyMinutes = listOf(5, 10, 15, 20)
    val rewardMinutes = listOf(5, 10, 15, 20, 30)
    val bankCapMinutes = listOf(30, 60, 90, 120)
    val peeksPerDay = listOf(0, 1, 2, 3, 5)
    val pauseSeconds = listOf(3, 4, 5)
}

/** Keeps a stored value visible even if a later version stops offering it. */
fun choicesWith(choices: List<Int>, current: Int): List<Int> = (choices + current).distinct().sorted()

/** Snaps slider positions to whole tenths within the supported range. */
fun snapTextScale(value: Float): Float = ((value * 10).roundToInt() / 10f).coerceIn(0.8f, 1.6f)

enum class LockingSummary { OFF, NO_APPS, BLOCKED, ON }

fun lockingSummary(settings: Settings, canLock: Boolean, hasApps: Boolean): LockingSummary = when {
    !settings.lockingEnabled -> LockingSummary.OFF
    !canLock -> LockingSummary.BLOCKED
    !hasApps -> LockingSummary.NO_APPS
    else -> LockingSummary.ON
}
