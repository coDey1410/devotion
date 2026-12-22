package com.bibletounlock.app.ui.apps

import com.bibletounlock.app.domain.AppUsage
import com.bibletounlock.app.domain.InstalledApp
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.WindowMode
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppsLogicTest {
    @Test fun ranksByUsageThenName() {
        val apps = rankApps(
            listOf(InstalledApp("z", "zebra"), InstalledApp("a", "Apple"), InstalledApp("m", "Maps")),
            listOf(AppUsage("m", "Maps", 5_000), AppUsage("gone", "Gone", 9_000)),
        )
        assertEquals(listOf("Maps", "Apple", "zebra"), apps.map { it.label })
    }

    @Test fun searchIgnoresCaseAndSpaces() {
        val apps = listOf(RankedApp("i", "Instagram", 0), RankedApp("y", "YouTube", 0))
        assertEquals(listOf("i"), filterApps(apps, " insta ").map { it.packageName })
        assertEquals(apps, filterApps(apps, "  "))
        assertTrue(filterApps(apps, "maps").isEmpty())
    }

    @Test fun selectionStopsAtLimitButAllowsRemoval() {
        assertEquals(SelectionResult(listOf("a", "b"), false), toggleSelection(listOf("a"), "b", 2))
        assertEquals(SelectionResult(listOf("a", "b"), true), toggleSelection(listOf("a", "b"), "c", 2))
        assertEquals(SelectionResult(listOf("b"), false), toggleSelection(listOf("a", "b"), "a", 2))
    }

    private fun window(start: Int, end: Int, days: Int = EVERY_DAY_MASK, mode: WindowMode = WindowMode.QUIET) =
        ScheduleWindow(1, "w", mode, start, end, days)

    @Test fun sameDayWindowExcludesItsEnd() {
        val morning = window(360, 480)
        assertFalse(morning.isActiveAt(MONDAY, 359))
        assertTrue(morning.isActiveAt(MONDAY, 360))
        assertFalse(morning.isActiveAt(MONDAY, 480))
        assertFalse(morning.copy(enabled = false).isActiveAt(MONDAY, 400))
    }

    @Test fun nightWindowBelongsToTheDayItStarts() {
        val fridayNight = window(1350, 360, days = FRIDAY.bit())
        assertTrue(fridayNight.isActiveAt(FRIDAY, 1400))
        assertTrue(fridayNight.isActiveAt(SATURDAY, 100))
        assertFalse(fridayNight.isActiveAt(FRIDAY, 100))
        assertFalse(fridayNight.isActiveAt(SATURDAY, 1400))
    }

    @Test fun nightWindowWrapsFromSundayToMonday() {
        assertTrue(window(1350, 360, days = SUNDAY.bit()).isActiveAt(MONDAY, 10))
    }

    @Test fun equalTimesLastTwentyFourHours() {
        val day = window(600, 600, days = MONDAY.bit())
        assertTrue(day.isActiveAt(MONDAY, 600))
        assertTrue(day.isActiveAt(TUESDAY, 599))
        assertFalse(day.isActiveAt(TUESDAY, 600))
    }

    @Test fun collectsActiveModes() {
        val windows = listOf(window(0, 600), window(300, 700, mode = WindowMode.FREE))
        assertEquals(setOf(WindowMode.QUIET, WindowMode.FREE), activeModes(windows, MONDAY, 400))
        assertEquals(setOf(WindowMode.FREE), activeModes(windows, MONDAY, 650))
    }

    @Test fun summarisesDays() {
        assertEquals(DaysSummary.EveryDay, daysSummary(EVERY_DAY_MASK, Locale.US))
        assertEquals(DaysSummary.Weekdays, daysSummary(0b0011111, Locale.US))
        assertEquals(DaysSummary.Weekends, daysSummary(0b1100000, Locale.US))
        assertEquals(DaysSummary.None, daysSummary(0, Locale.US))
        val mask = toggleDay(toggleDay(0, WEDNESDAY), SUNDAY)
        assertEquals(DaysSummary.Some(listOf(SUNDAY, WEDNESDAY)), daysSummary(mask, Locale.US))
        assertEquals(DaysSummary.Some(listOf(WEDNESDAY, SUNDAY)), daysSummary(mask, Locale.UK))
    }

    @Test fun formatsTimes() {
        assertEquals("22:30", formatMinuteOfDay(1350, true, Locale.US))
        assertEquals("10:30 PM", formatMinuteOfDay(1350, false, Locale.US))
        assertEquals("12:00 AM", formatMinuteOfDay(0, false, Locale.US))
    }
}
