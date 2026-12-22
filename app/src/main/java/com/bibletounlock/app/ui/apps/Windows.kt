package com.bibletounlock.app.ui.apps

import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.WindowMode
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

const val EVERY_DAY_MASK = 0b1111111
private const val WEEKDAY_MASK = 0b0011111
private const val WEEKEND_MASK = 0b1100000

/** Bit 0 is Monday, as in [ScheduleWindow.daysMask]. */
fun DayOfWeek.bit(): Int = 1 shl ordinal

fun toggleDay(mask: Int, day: DayOfWeek): Int = mask xor day.bit()

/** An end at or before the start belongs to the next day. */
fun crossesMidnight(startMinute: Int, endMinute: Int): Boolean = endMinute <= startMinute

/** Days refer to the day the window starts. */
fun ScheduleWindow.isActiveAt(day: DayOfWeek, minuteOfDay: Int): Boolean {
    if (!enabled) return false
    val startsToday = daysMask and day.bit() != 0
    if (!crossesMidnight(startMinute, endMinute)) return startsToday && minuteOfDay in startMinute until endMinute
    val startedYesterday = daysMask and day.minus(1).bit() != 0
    return (startsToday && minuteOfDay >= startMinute) || (startedYesterday && minuteOfDay < endMinute)
}

fun activeModes(windows: List<ScheduleWindow>, day: DayOfWeek, minuteOfDay: Int): Set<WindowMode> =
    windows.filter { it.isActiveAt(day, minuteOfDay) }.mapTo(mutableSetOf()) { it.mode }

sealed interface DaysSummary {
    data object EveryDay : DaysSummary
    data object Weekdays : DaysSummary
    data object Weekends : DaysSummary
    data object None : DaysSummary
    data class Some(val days: List<DayOfWeek>) : DaysSummary
}

fun daysSummary(mask: Int, locale: Locale): DaysSummary = when (mask and EVERY_DAY_MASK) {
    EVERY_DAY_MASK -> DaysSummary.EveryDay
    WEEKDAY_MASK -> DaysSummary.Weekdays
    WEEKEND_MASK -> DaysSummary.Weekends
    0 -> DaysSummary.None
    else -> DaysSummary.Some(weekFor(locale).filter { mask and it.bit() != 0 })
}

/** The week in the order the locale starts it. */
fun weekFor(locale: Locale): List<DayOfWeek> {
    val first = WeekFields.of(locale).firstDayOfWeek
    return List(7) { first.plus(it.toLong()) }
}

fun formatMinuteOfDay(minute: Int, is24Hour: Boolean, locale: Locale): String =
    LocalTime.of(minute / 60 % 24, minute % 60)
        .format(DateTimeFormatter.ofPattern(if (is24Hour) "H:mm" else "h:mm a", locale))

data class WindowTemplate(val nameRes: Int, val startMinute: Int, val endMinute: Int) {
    fun matches(window: ScheduleWindow) =
        window.mode == WindowMode.QUIET && window.startMinute == startMinute && window.endMinute == endMinute
}
