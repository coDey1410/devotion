package com.bibletounlock.app.lock

import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.WindowMode
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockDeciderTest {
    private val tuesdayNoon = LocalDateTime.parse("2026-12-22T12:00")
    private val allDay = window(WindowMode.QUIET, 0, 1440)
    private val free = LockDecision.Allow(charge = false)

    private fun window(mode: WindowMode, start: Int, end: Int, days: Int = 127, enabled: Boolean = true) =
        ScheduleWindow(name = "w", mode = mode, startMinute = start, endMinute = end, daysMask = days, enabled = enabled)

    private fun decide(
        locked: Boolean = true, on: Boolean = true, peek: Boolean = false,
        windows: List<ScheduleWindow> = emptyList(), balance: Boolean = true,
    ) = LockDecider.decide(locked, on, peek, windows, tuesdayNoon, balance)

    @Test fun followsTheDocumentedOrder() {
        val quiet = listOf(allDay)
        assertEquals(free, decide(locked = false, windows = quiet, balance = false))
        assertEquals(free, decide(on = false, windows = quiet, balance = false))
        assertEquals(free, decide(peek = true, windows = quiet, balance = false))
        assertEquals(LockDecision.Shield(BlockReason.QUIET_WINDOW), decide(windows = quiet))
        assertEquals(free, decide(windows = listOf(allDay.copy(mode = WindowMode.FREE)), balance = false))
        assertEquals(LockDecision.Allow(charge = true), decide())
        assertEquals(LockDecision.Shield(BlockReason.BANK_EMPTY), decide(balance = false))
    }

    @Test fun quietWinsOverFreeInAnyOrder() {
        val both = listOf(allDay.copy(mode = WindowMode.FREE), allDay)
        assertEquals(WindowMode.QUIET, LockDecider.activeMode(both, tuesdayNoon))
        assertEquals(WindowMode.QUIET, LockDecider.activeMode(both.reversed(), tuesdayNoon))
    }

    @Test fun disabledWindowsAreIgnored() {
        assertNull(LockDecider.activeMode(listOf(allDay.copy(enabled = false)), tuesdayNoon))
    }

    @Test fun startIsInclusiveAndEndExclusive() {
        val w = listOf(window(WindowMode.FREE, 12 * 60, 13 * 60))
        assertNull(LockDecider.activeMode(w, tuesdayNoon.minusMinutes(1)))
        assertEquals(WindowMode.FREE, LockDecider.activeMode(w, tuesdayNoon))
        assertEquals(WindowMode.FREE, LockDecider.activeMode(w, tuesdayNoon.plusMinutes(59)))
        assertNull(LockDecider.activeMode(w, tuesdayNoon.plusMinutes(60)))
    }

    @Test fun windowAcrossMidnightBelongsToItsStartDay() {
        val sundayNight = listOf(window(WindowMode.QUIET, 22 * 60, 6 * 60, days = 1 shl 6))
        fun at(time: String) = LockDecider.activeMode(sundayNight, LocalDateTime.parse(time))
        assertNull(at("2026-12-20T05:00")) // Sunday morning belongs to Saturday
        assertNull(at("2026-12-20T21:59"))
        assertEquals(WindowMode.QUIET, at("2026-12-20T22:00"))
        assertEquals(WindowMode.QUIET, at("2026-12-21T05:59")) // Monday morning
        assertNull(at("2026-12-21T06:00"))
        assertNull(at("2026-12-21T23:00"))
    }

    @Test fun equalStartAndEndIsAFullDay() {
        val w = listOf(window(WindowMode.QUIET, 720, 720, days = 1 shl 1)) // Tuesday
        assertNull(LockDecider.activeMode(w, tuesdayNoon.minusMinutes(1)))
        assertEquals(WindowMode.QUIET, LockDecider.activeMode(w, tuesdayNoon))
        assertEquals(WindowMode.QUIET, LockDecider.activeMode(w, tuesdayNoon.plusHours(23)))
        assertNull(LockDecider.activeMode(w, tuesdayNoon.plusHours(24)))
    }

    @Test fun pauseOnlyAtTheStartOfAChargedVisit() {
        val charged = LockDecision.Allow(charge = true)
        assertTrue(LockDecider.needsConsciousPause(charged, null))
        assertTrue(LockDecider.needsConsciousPause(charged, 60_001))
        assertFalse(LockDecider.needsConsciousPause(charged, 60_000))
        assertFalse(LockDecider.needsConsciousPause(free, null))
        assertFalse(LockDecider.needsConsciousPause(LockDecision.Shield(BlockReason.BANK_EMPTY), null))
    }
}
