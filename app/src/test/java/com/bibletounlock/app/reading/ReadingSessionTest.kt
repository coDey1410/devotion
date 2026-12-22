package com.bibletounlock.app.reading

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingSessionTest {
    private val minute = 60_000L

    @Test fun `needs both the time and every page`() {
        val session = ReadingSession(pageCount = 2, wordCount = 400)
        session.resume(0)
        session.finishPage(0, 10_000)
        assertEquals(ReadingGate(50, listOf(1)), session.gate(10_000))
        session.finishPage(1, 20_000)
        assertFalse(session.gate(59_000).isMet)
        assertTrue(session.gate(60_000).isMet)
    }

    @Test fun `time while paused does not count`() {
        val session = ReadingSession(1, 400)
        session.resume(0)
        session.pause(10_000)
        session.resume(500_000)
        assertEquals(15_000, session.snapshot(505_000).activeMillis)
    }

    @Test fun `idle time stops counting after two minutes`() {
        val session = ReadingSession(1, 4000)
        session.resume(0)
        assertEquals(2 * minute, session.snapshot(10 * minute).activeMillis)
        session.interact(10 * minute)
        assertEquals(3 * minute, session.snapshot(11 * minute).activeMillis)
    }

    @Test fun `frequent ticks do not extend the idle limit`() {
        val session = ReadingSession(1, 4000)
        session.resume(0)
        for (second in 1..600) session.gate(second * 1000L)
        assertEquals(2 * minute, session.snapshot(10 * minute).activeMillis)
    }

    @Test fun `snapshot restores time and pages but not the running clock`() {
        val first = ReadingSession(2, 400)
        first.resume(1_000_000)
        first.finishPage(0, 1_030_000)
        val restored = ReadingSession(2, 400, first.snapshot(1_030_000))
        assertEquals(ReadingGate(30, listOf(1)), restored.gate(5))
        restored.resume(10)
        assertEquals(20, restored.gate(10_010).remainingSeconds)
    }

    @Test fun `clock going backwards and unknown pages are harmless`() {
        val session = ReadingSession(1, 400)
        session.resume(5_000)
        session.interact(1_000)
        session.finishPage(7, 2_000)
        assertEquals(ReadingSession.Snapshot(0, emptySet()), session.snapshot(3_000))
    }
}
