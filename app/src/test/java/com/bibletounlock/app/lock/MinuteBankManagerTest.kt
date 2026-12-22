package com.bibletounlock.app.lock

import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Settings
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MinuteBankManagerTest {
    private val ledger = FakeLedgerDao()
    private val peeks = FakePeekDao()
    private val settings = FakeSettings()
    private val zone = ZoneId.of("Asia/Kolkata")
    private var now = Instant.parse("2026-12-22T10:00:00Z").toEpochMilli()
    private val bank = MinuteBankManager(ledger, peeks, settings, { now }, { zone })
    private val mark1 = ChapterRef("MRK", 1)

    @Test fun rewardScalesWithLengthWithinLimits() = runTest {
        assertEquals(900, bank.rewardFor(600)) // 3 minutes of reading bank 15
        assertEquals(450, bank.rewardFor(300))
        assertEquals(900, bank.rewardFor(5000))
        assertEquals(60, bank.rewardFor(28)) // about Psalm 117
        assertEquals(0, bank.rewardFor(0))
        settings.update { it.copy(rewardMinutes = 20) }
        assertEquals(1200, bank.rewardFor(5000))
    }

    @Test fun chapterIsCreditedOncePerLocalDay() = runTest {
        assertEquals(900, bank.creditReading(mark1, 600))
        assertEquals(0, bank.creditReading(mark1, 600))
        assertEquals("read:MRK:1:2026-12-22", ledger.rows.value.single().sourceKey)
        assertEquals(900, bank.creditReading(ChapterRef("MRK", 2), 600))
        now = Instant.parse("2026-12-22T18:31:00Z").toEpochMilli() // 00:01 on the 23rd in Kolkata
        assertEquals(900, bank.creditReading(mark1, 600))
    }

    @Test fun fullBankKeepsTheChapterCredit() = runTest {
        ledger.seed(3600)
        assertEquals(0, bank.creditReading(mark1, 600))
        assertEquals(1, ledger.rows.value.size)
        bank.charge("a", 1200)
        assertEquals(900, bank.creditReading(mark1, 600))
        assertEquals(3300, ledger.sum)
    }

    @Test fun rewardIsTrimmedAtTheCap() = runTest {
        ledger.seed(3500)
        assertEquals(100, bank.creditReading(mark1, 600))
        assertEquals(3600, bank.balanceNow())
    }

    @Test fun chargeNeverGoesBelowZero() = runTest {
        ledger.seed(10)
        assertEquals(6, bank.charge("a", 4))
        assertEquals(0, bank.charge("a", 40))
        assertEquals(0, bank.charge("a", 40))
        assertEquals(0, bank.charge("a", -5))
        assertEquals(0, ledger.sum)
        assertEquals(2, ledger.spends.size)
    }

    @Test fun concurrentWritesNeitherOverdrawNorExceedTheCap() = runTest {
        withContext(Dispatchers.Default) {
            repeat(40) { i ->
                launch { bank.creditReading(ChapterRef("PSA", i), 600) }
                launch { bank.creditReading(mark1, 600) }
                launch { bank.charge("a", 100) }
            }
        }
        val running = ledger.rows.value.runningFold(0L) { sum, row -> sum + row.deltaSeconds }
        assertTrue(running.toString(), running.all { it in 0..3600 })
        assertTrue(ledger.rows.value.count { it.sourceKey?.startsWith("read:MRK") == true } <= 1)
    }

    @Test fun peeksAreLimitedPerDay() = runTest {
        repeat(3) { assertTrue(bank.tryPeek("a")) }
        assertFalse(bank.tryPeek("b"))
        assertEquals(0, bank.peeksLeftNow())
        now += 24 * 60 * 60_000L
        assertEquals(3, bank.peeksLeftNow())
        assertTrue(bank.tryPeek("a"))
    }

    @Test fun simultaneousPeeksRespectTheLimit() = runTest {
        withContext(Dispatchers.Default) { repeat(30) { launch { bank.tryPeek("a") } } }
        assertEquals(3, peeks.rows.value.size)
    }

    @Test fun peeksLeftRollsOverAtLocalMidnightWhileCollected() = runTest {
        val start = Instant.parse("2026-12-22T18:28:30Z").toEpochMilli() // 23:58:30 in Kolkata
        val bank = MinuteBankManager(ledger, peeks, settings, { start + testScheduler.currentTime }, { zone })
        val seen = mutableListOf<Int>()
        bank.peeksLeftToday.onEach { seen += it }.launchIn(backgroundScope)
        runCurrent()
        bank.tryPeek("a")
        runCurrent()
        assertEquals(listOf(3, 2), seen)
        advanceTimeBy(89_000)
        runCurrent()
        assertEquals(listOf(3, 2), seen)
        advanceTimeBy(1_500)
        runCurrent()
        assertEquals(listOf(3, 2, 3), seen)
        settings.update { Settings(peeksPerDay = 1) }
        runCurrent()
        assertEquals(1, seen.last())
    }

    @Test fun recentIsNewestFirst() = runTest {
        bank.creditReading(mark1, 600)
        now += 1000
        bank.charge("a", 5)
        assertEquals(listOf(-5L, 900L), bank.recent(10).first().map { it.deltaSeconds })
    }
}
