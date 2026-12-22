package com.bibletounlock.app.ui.home

import com.bibletounlock.app.domain.LedgerEntry
import com.bibletounlock.app.domain.LedgerType
import com.bibletounlock.app.domain.WindowMode
import com.bibletounlock.app.ui.checklist.PermissionStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLogicTest {
    private val granted = PermissionStatus(usageAccess = true, overlay = true)

    @Test fun durationsRoundDown() {
        assertEquals(DurationParts(0, 0), durationParts(-5))
        assertEquals(DurationParts(0, 0), durationParts(59))
        assertEquals(DurationParts(0, 59), durationParts(3_599))
        assertEquals(DurationParts(2, 5), durationParts(2 * 3_600 + 5 * 60 + 30))
    }

    @Test fun lockStateFollowsDecisionOrder() {
        val both = setOf(WindowMode.QUIET, WindowMode.FREE)
        assertEquals(AppLockState.LOCKING_OFF, appLockState(false, true, both, 600))
        assertEquals(AppLockState.NOT_WORKING, appLockState(true, false, both, 600))
        assertEquals(AppLockState.QUIET, appLockState(true, true, both, 600))
        assertEquals(AppLockState.FREE, appLockState(true, true, setOf(WindowMode.FREE), 0))
        assertEquals(AppLockState.OPEN, appLockState(true, true, emptySet(), 1))
        assertEquals(AppLockState.LOCKED_EMPTY, appLockState(true, true, emptySet(), 0))
    }

    @Test fun noticeNamesTheMissingPermission() {
        fun notice(p: PermissionStatus) = homeNotice(true, true, p, running = true, serviceSettled = true)
        assertEquals(HomeNotice.NONE, notice(granted))
        assertEquals(HomeNotice.USAGE_MISSING, notice(granted.copy(usageAccess = false)))
        assertEquals(HomeNotice.OVERLAY_MISSING, notice(granted.copy(overlay = false)))
        assertEquals(HomeNotice.BOTH_MISSING, notice(PermissionStatus()))
    }

    @Test fun stoppedServiceIsReportedOnlyOnceSettledAndNeeded() {
        assertEquals(HomeNotice.NONE, homeNotice(true, true, granted, running = false, serviceSettled = false))
        assertEquals(HomeNotice.NOT_RUNNING, homeNotice(true, true, granted, running = false, serviceSettled = true))
        assertEquals(HomeNotice.NONE, homeNotice(true, false, granted, running = false, serviceSettled = true))
    }

    @Test fun lockingOffIsMentionedOnlyWithAppsChosen() {
        assertEquals(HomeNotice.LOCKING_OFF, homeNotice(false, true, granted, false, true))
        assertEquals(HomeNotice.NONE, homeNotice(false, false, granted, false, true))
    }

    private fun spend(minute: Int, app: String, seconds: Long = 30) =
        LedgerEntry(minute * 60_000L, LedgerType.SPEND_APP, -seconds, app)

    private fun earn(minute: Int, seconds: Long = 900) =
        LedgerEntry(minute * 60_000L, LedgerType.EARN_READING, seconds, null)

    @Test fun joinsNeighbouringSpendsOfOneApp() {
        val rows = summariseActivity(listOf(spend(62, "a"), spend(61, "a"), spend(60, "b"), earn(50), spend(5, "a")), 10)
        assertEquals(listOf("a", "b", null, "a"), rows.map { it.packageName })
        assertEquals(listOf(60L, 30L, 900L, 30L), rows.map { it.seconds })
        assertEquals(62 * 60_000L, rows.first().timestamp)
    }

    @Test fun splitsSessionsByGapNotByTotalLength() {
        val long = (40 downTo 0 step 8).map { spend(it, "a") }
        assertEquals(1, summariseActivity(long, 10).size)
        assertEquals(2, summariseActivity(listOf(spend(30, "a"), spend(10, "a")), 10).size)
    }

    @Test fun keepsRewardsSeparateSkipsZeroAndHonoursLimit() {
        val entries = listOf(earn(3), earn(2, 0), earn(2), earn(1))
        assertEquals(3, summariseActivity(entries, 10).size)
        assertEquals(2, summariseActivity(entries, 2).size)
    }

    @Test fun lastRowIsCompleteWhenLimitIsHit() {
        val rows = summariseActivity(listOf(spend(3, "a"), spend(2, "a"), earn(1)), 1)
        assertEquals(60L, rows.single().seconds)
    }
}
