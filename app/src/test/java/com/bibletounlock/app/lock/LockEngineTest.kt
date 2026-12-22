package com.bibletounlock.app.lock

import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.WindowMode
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val IG = "ig"
private const val YT = "yt"
private const val HOME = "home"

@OptIn(ExperimentalCoroutinesApi::class)
class LockEngineTest {
    private val scope = TestScope()
    private val ledger = FakeLedgerDao()
    private val peekDao = FakePeekDao()
    private val peekStore = FakePeekStore()
    private val settings = FakeSettings()
    private val rules = FakeRules(IG, YT)
    private val usage = FakeUsage()
    private val events = FakeEvents()
    private val guard = FakeGuard()
    private val interactive = MutableStateFlow(true)
    private var startWall = Instant.parse("2026-12-22T12:00:00Z").toEpochMilli()

    /** Sleep: both clocks move on while timers stand still. */
    private var slept = 0L
    private var frontApp: String? = null

    private fun wall() = startWall + slept + scope.testScheduler.currentTime
    private val bank = MinuteBankManager(ledger, peekDao, settings, { wall() }, { ZoneOffset.UTC })

    private fun engine() = LockEngine(
        bank, rules, settings, usage, events, peekStore, guard, { wall() },
        { 5_000_000 + slept + scope.testScheduler.currentTime }, { ZoneOffset.UTC },
    )

    private fun start(engine: LockEngine): Job =
        scope.backgroundScope.launch { engine.run(interactive) }.also { scope.runCurrent() }

    private fun open(app: String) {
        frontApp?.let { events.log += UsageEvent(wall(), UsageEventType.PAUSED, it, "Main") }
        events.log += UsageEvent(wall(), UsageEventType.RESUMED, app, "Main")
        frontApp = app
    }

    private fun seconds(count: Int) {
        scope.advanceTimeBy(count * 1000L)
        scope.runCurrent()
    }

    private val LockEngine.shown get() = shield.value as? ShieldState.Visible

    /** Engine running, home screen in front, then IG opened and the pause passed. */
    private suspend fun inInstagram(balance: Long): LockEngine {
        ledger.seed(balance)
        val engine = engine()
        open(HOME)
        start(engine)
        open(IG)
        seconds(1)
        assertEquals(ShieldReason.CONSCIOUS_PAUSE, engine.shown?.reason)
        engine.continueFromPause()
        assertEquals(ShieldState.Hidden, engine.shield.value)
        return engine
    }

    @Test fun pauseShowsRealNumbersAndIsNotCharged() = scope.runTest {
        ledger.seed(750)
        val engine = engine()
        open(HOME)
        start(engine)
        open(IG)
        seconds(30)
        val shown = engine.shown!!
        assertEquals(ShieldReason.CONSCIOUS_PAUSE, shown.reason)
        assertEquals("Label ig", shown.label)
        assertEquals(11, shown.opensToday)
        assertEquals(750, shown.balanceSeconds)
        assertEquals(750, ledger.sum)
        assertEquals(750L, engine.balanceSeconds.value)
    }

    @Test fun bankDrainsToZeroMidSession() = scope.runTest {
        val engine = inInstagram(40)
        seconds(20)
        assertEquals(20L, engine.balanceSeconds.value)
        seconds(19)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        seconds(2)
        assertEquals(ShieldReason.BANK_EMPTY, engine.shown?.reason)
        assertEquals(3, engine.shown?.peeksLeft)
        assertEquals(0, ledger.sum)
        seconds(60)
        assertEquals(0, ledger.sum)
    }

    @Test fun writesAreBatchedAndFlushedOnLeaving() = scope.runTest {
        val engine = inInstagram(600)
        seconds(60)
        assertEquals(540L, engine.balanceSeconds.value)
        assertTrue("${ledger.spends.size}", ledger.spends.size in 3..5)
        open(HOME)
        seconds(2)
        assertEquals(engine.balanceSeconds.value, ledger.sum)
        assertTrue("${ledger.sum}", ledger.sum in 539..541)
        val after = ledger.sum
        seconds(120)
        assertEquals(after, ledger.sum)
        assertTrue(ledger.spends.all { it.packageName == IG })
    }

    @Test fun returningWithinAMinuteSkipsThePause() = scope.runTest {
        val engine = inInstagram(600)
        seconds(5)
        open(HOME)
        seconds(50)
        open(IG)
        seconds(2)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        open(HOME)
        seconds(70)
        open(IG)
        seconds(2)
        assertEquals(ShieldReason.CONSCIOUS_PAUSE, engine.shown?.reason)
    }

    @Test fun leavingAtThePauseMeansItAppearsAgain() = scope.runTest {
        ledger.seed(600)
        val engine = engine()
        open(HOME)
        start(engine)
        open(IG)
        seconds(1)
        engine.leave()
        assertEquals(ShieldState.Hidden, engine.shield.value)
        open(HOME)
        seconds(5)
        open(IG)
        seconds(2)
        assertEquals(ShieldReason.CONSCIOUS_PAUSE, engine.shown?.reason)
        assertEquals(600, ledger.sum)
    }

    @Test fun leaveWithoutActuallyLeavingBringsTheShieldBack() = scope.runTest {
        val engine = engine()
        open(IG)
        start(engine)
        assertEquals(ShieldReason.BANK_EMPTY, engine.shown?.reason)
        engine.leave()
        seconds(1)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        seconds(4)
        assertEquals(ShieldReason.BANK_EMPTY, engine.shown?.reason)
    }

    @Test fun switchingBetweenLockedAppsChargesEach() = scope.runTest {
        val engine = inInstagram(600)
        seconds(10)
        open(YT)
        seconds(1)
        assertEquals(YT, engine.shown?.packageName)
        engine.continueFromPause()
        seconds(10)
        open(HOME)
        seconds(2)
        val byApp = ledger.spends.groupBy { it.packageName }.mapValues { (_, rows) -> -rows.sumOf { it.deltaSeconds } }
        assertTrue("$byApp", byApp.getValue(IG) in 9..11 && byApp.getValue(YT) in 9..11)
    }

    @Test fun peekWorksIsFreeAndExpiresMidSession() = scope.runTest {
        val engine = engine()
        open(HOME)
        start(engine)
        open(IG)
        seconds(1)
        assertEquals(ShieldReason.BANK_EMPTY, engine.shown?.reason)
        assertTrue(engine.usePeek())
        assertFalse("a double tap must not use a second peek", engine.usePeek())
        seconds(178)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        seconds(4)
        assertEquals(2, engine.shown?.peeksLeft)
        assertEquals(1, peekDao.rows.value.size)
        assertEquals(0, ledger.spends.size)
    }

    @Test fun peekIsForOneAppOnly() = scope.runTest {
        val engine = engine()
        open(IG)
        start(engine)
        engine.usePeek()
        open(YT)
        seconds(2)
        assertEquals(YT, engine.shown?.packageName)
    }

    @Test fun peekIsRefusedWhenNoneAreLeft() = scope.runTest {
        settings.update { it.copy(peeksPerDay = 1) }
        val engine = engine()
        open(IG)
        start(engine)
        bank.tryPeek(YT)
        assertFalse(engine.usePeek())
        assertEquals(0, engine.shown?.peeksLeft)
    }

    @Test fun peekSurvivesAProcessRestartButNotLonger() = scope.runTest {
        val first = engine()
        open(IG)
        val job = start(first)
        first.usePeek()
        seconds(60)
        job.cancel()
        scope.runCurrent()
        val second = engine()
        start(second)
        assertEquals(ShieldState.Hidden, second.shield.value)
        seconds(118)
        assertEquals(ShieldState.Hidden, second.shield.value)
        seconds(4)
        assertEquals(ShieldReason.BANK_EMPTY, second.shown?.reason)
    }

    @Test fun storedPeekFromBeforeARebootUsesTheWallClock() = scope.runTest {
        peekStore.saved = listOf(ActivePeek(IG, 900_000_000, wall() - 1), ActivePeek(YT, 900_000_000, wall() + 30_000))
        val engine = engine()
        open(IG)
        start(engine)
        assertEquals(IG, engine.shown?.packageName)
        open(YT)
        seconds(2)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        seconds(35)
        assertEquals(YT, engine.shown?.packageName)
    }

    @Test fun sleepGapDoesNotDrainTheBank() = scope.runTest {
        val engine = inInstagram(600)
        seconds(5)
        slept += 3_600_000
        seconds(2)
        assertTrue("${engine.balanceSeconds.value}", engine.balanceSeconds.value!! >= 589)
    }

    @Test fun screenOffFlushesHidesAndStopsAllPolling() = scope.runTest {
        val engine = inInstagram(600)
        seconds(5)
        interactive.value = false
        scope.runCurrent()
        assertEquals(595, ledger.sum)
        val queries = events.queries
        seconds(3600)
        assertEquals(queries, events.queries)
        assertEquals(595, ledger.sum)
        interactive.value = true
        scope.runCurrent()
        assertEquals("a new visit after an hour", ShieldReason.CONSCIOUS_PAUSE, engine.shown?.reason)
        interactive.value = false
        scope.runCurrent()
        assertEquals(ShieldState.Hidden, engine.shield.value)
    }

    @Test fun nothingIsPolledWithoutLockedAppsOrWithLockingOff() = scope.runTest {
        val locked = rules.lockedApps.value
        rules.lockedApps.value = locked.map { it.copy(enabled = false) }
        start(engine())
        seconds(60)
        assertEquals(0, events.queries)
        settings.update { it.copy(lockingEnabled = false) }
        rules.lockedApps.value = locked
        seconds(60)
        assertEquals(0, events.queries)
        settings.update { it.copy(lockingEnabled = true) }
        seconds(2)
        assertTrue(events.queries > 0)
    }

    @Test fun pollsLessOftenOnceAnotherAppHasSettled() = scope.runTest {
        open(HOME)
        start(engine())
        seconds(20)
        val before = events.queries
        seconds(60)
        assertEquals(30, events.queries - before)
    }

    @Test fun minutesEarnedDuringUseAreNotLostOrOverwritten() = scope.runTest {
        val engine = inInstagram(100)
        seconds(8)
        assertEquals(900, bank.creditReading(ChapterRef("MRK", 1), 600))
        scope.runCurrent()
        assertEquals(992L, engine.balanceSeconds.value)
        seconds(100)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        assertEquals(892L, engine.balanceSeconds.value)
        open(HOME)
        seconds(2)
        assertTrue("${ledger.sum}", ledger.sum in 890..892)
    }

    @Test fun earningAfterAShieldOpensTheAppAfterAPause() = scope.runTest {
        val engine = engine()
        open(HOME)
        start(engine)
        open(IG)
        seconds(1)
        engine.leave()
        open("reader")
        seconds(5)
        bank.creditReading(ChapterRef("MRK", 1), 600)
        open(IG)
        seconds(2)
        assertEquals(ShieldReason.CONSCIOUS_PAUSE, engine.shown?.reason)
        assertEquals(900L, engine.shown?.balanceSeconds)
    }

    @Test fun quietWindowStartingMidSessionShieldsDespiteMinutes() = scope.runTest {
        rules.windows.value = listOf(ScheduleWindow(name = "q", mode = WindowMode.QUIET, startMinute = 721, endMinute = 780))
        val engine = inInstagram(600)
        seconds(50)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        seconds(12)
        assertEquals(ShieldReason.QUIET_WINDOW, engine.shown?.reason)
        val left = ledger.sum
        assertTrue("$left", left in 539..543)
        assertTrue(engine.usePeek())
        seconds(30)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        assertEquals(left, ledger.sum)
    }

    @Test fun freeWindowNeitherPausesNorCharges() = scope.runTest {
        ledger.seed(600)
        rules.windows.value = listOf(ScheduleWindow(name = "f", mode = WindowMode.FREE, startMinute = 0, endMinute = 1440))
        val engine = engine()
        open(HOME)
        start(engine)
        open(IG)
        seconds(100)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        assertEquals(600, ledger.sum)
    }

    @Test fun shieldNumbersRollOverAtMidnightWithoutRestarting() = scope.runTest {
        startWall = Instant.parse("2026-12-22T23:59:30Z").toEpochMilli()
        val engine = engine()
        open(IG)
        start(engine)
        repeat(3) { bank.tryPeek(YT) }
        open(YT)
        seconds(2)
        val before = engine.shown!!
        assertEquals(0, before.peeksLeft)
        usage.opens = 0
        seconds(35)
        val after = engine.shown!!
        assertEquals(before.id, after.id)
        assertEquals(3, after.peeksLeft)
        assertEquals(0, after.opensToday)
    }

    @Test fun processRestartReadsTheLedgerAndDoesNotPauseAnOpenApp() = scope.runTest {
        ledger.seed(300)
        open(IG)
        seconds(100)
        val engine = engine()
        val job = start(engine)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        seconds(10)
        job.cancel()
        scope.runCurrent()
        assertEquals("stopping writes what is pending", 290, ledger.sum)
    }

    @Test fun protectedAppsAndCallsAreNeverCovered() = scope.runTest {
        guard.protected += IG
        val engine = engine()
        open(IG)
        start(engine)
        seconds(5)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        open(YT)
        seconds(2)
        assertEquals(YT, engine.shown?.packageName)
        guard.call = true
        seconds(1)
        assertEquals(ShieldState.Hidden, engine.shield.value)
        guard.call = false
        seconds(1)
        assertEquals(YT, engine.shown?.packageName)
    }

    @Test fun removingTheRuleLiftsTheShield() = scope.runTest {
        val engine = engine()
        open(IG)
        start(engine)
        assertEquals(IG, engine.shown?.packageName)
        rules.removeApp(IG)
        seconds(2)
        assertEquals(ShieldState.Hidden, engine.shield.value)
    }
}
