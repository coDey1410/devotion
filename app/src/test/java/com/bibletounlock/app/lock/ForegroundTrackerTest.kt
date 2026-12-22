package com.bibletounlock.app.lock

import com.bibletounlock.app.lock.UsageEventType.KEYGUARD_SHOWN
import com.bibletounlock.app.lock.UsageEventType.PAUSED
import com.bibletounlock.app.lock.UsageEventType.RESUMED
import com.bibletounlock.app.lock.UsageEventType.SCREEN_OFF
import com.bibletounlock.app.lock.UsageEventType.SHUTDOWN
import com.bibletounlock.app.lock.UsageEventType.STOPPED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForegroundTrackerTest {
    private val tracker = ForegroundTracker()
    private val base = 100_000_000L
    private fun e(at: Long, type: UsageEventType, pkg: String? = null, cls: String? = "Main") = UsageEvent(base + at, type, pkg, cls)
    private fun update(at: Long, vararg events: UsageEvent) = tracker.update(events.toList(), base + at)

    @Test fun nothingKnownMeansNothingInFront() { assertNull(update(0)) }

    @Test fun switchingApps() {
        assertEquals("a", update(100, e(0, RESUMED, "a")))
        assertEquals("b", update(2000, e(1000, PAUSED, "a"), e(1050, RESUMED, "b"), e(1500, STOPPED, "a")))
        assertEquals("b", update(600_000))
    }

    @Test fun nextScreenResumedBeforeTheOldOnePauses() {
        update(100, e(0, RESUMED, "a", "A"))
        assertEquals("a", update(1000, e(900, RESUMED, "a", "B")))
        assertEquals("a", update(5000, e(1100, PAUSED, "a", "A"), e(1200, STOPPED, "a", "A")))
        assertNull(update(9000, e(6000, PAUSED, "a", "B")))
    }

    @Test fun stopOfAnOlderInstanceOfTheSameScreen() {
        assertEquals("a", update(5000, e(0, RESUMED, "a"), e(1000, PAUSED, "a"), e(1050, RESUMED, "a"), e(1800, STOPPED, "a")))
    }

    @Test fun stopWithoutPauseAfterACrash() {
        update(100, e(0, RESUMED, "a"))
        assertNull(update(5000, e(4000, STOPPED, "a")))
    }

    @Test fun shortGapBetweenTwoScreensIsNotLeaving() {
        update(100, e(0, RESUMED, "a", "Splash"))
        assertEquals("a", update(1050, e(1000, PAUSED, "a", "Splash")))
        assertEquals("a", update(2050, e(1100, RESUMED, "a", "Home")))
        assertEquals("a", update(9000))
    }

    @Test fun duplicatedAndOverlappingBatches() {
        val events = arrayOf(e(0, RESUMED, "a"), e(1000, PAUSED, "a"), e(1050, RESUMED, "b"))
        assertEquals("b", update(2000, *events, *events))
        assertEquals("b", update(3000, *events))
        assertEquals("b", update(20_000))
    }

    @Test fun lateEventIsPlacedInTimeOrder() {
        assertEquals("b", update(2000, e(0, RESUMED, "a"), e(1500, RESUMED, "b")))
        // Arrives after b was seen, but happened before it.
        assertEquals("b", update(3000, e(1400, RESUMED, "c"), e(1450, PAUSED, "c")))
    }

    @Test fun lateResumeWithinTheMarginIsStillSeen() {
        update(1000, e(0, RESUMED, "a"))
        update(4000)
        assertEquals("b", update(5000, e(900, PAUSED, "a"), e(950, RESUMED, "b")))
    }

    @Test fun screenOffKeyguardAndShutdownClearEverything() {
        for (type in listOf(SCREEN_OFF, KEYGUARD_SHOWN, SHUTDOWN)) {
            val tracker = ForegroundTracker()
            assertNull(tracker.update(listOf(e(0, RESUMED, "a"), e(1000, type)), base + 1100))
            assertEquals("a", tracker.update(listOf(e(3000, RESUMED, "a")), base + 3100))
        }
    }

    @Test fun queriesOverlapByTheMargin() {
        assertEquals(base - 12 * 3_600_000L, tracker.queryFrom(base))
        update(0)
        assertEquals(base - 5000, tracker.queryFrom(base + 60_000))
    }

    @Test fun clockSetBackKeepsTheCurrentApp() {
        update(100, e(0, RESUMED, "a"))
        assertEquals("a", update(-3_600_000))
        assertEquals("b", update(-3_590_000, e(-3_595_000, PAUSED, "a"), e(-3_594_000, RESUMED, "b")))
    }

    @Test fun afterAVeryLongGapOldStateIsForgotten() {
        update(100, e(0, RESUMED, "a"))
        assertNull(update(13 * 3_600_000L))
    }
}
