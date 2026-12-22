package com.bibletounlock.app.data.repo

import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Clock
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.Verification
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class RoomReadingRepositoryTest {
    private val start = Instant.parse("2026-12-22T23:00:00Z").toEpochMilli()
    private val dao = FakeReadingDao()
    private val settings = FakeSettings(Settings(dailyMinutes = 10))
    private val mark1 = ChapterRef("MRK", 1)

    private fun TestScope.repository(zone: String = "UTC"): RoomReadingRepository {
        val bibleDao = FakeBibleDao()
        return RoomReadingRepository(
            dao, RoomBibleRepository(bibleDao), bibleDao, settings, Clock { start + currentTime }, { ZoneId.of(zone) },
        )
    }

    private suspend fun RoomReadingRepository.finish(ref: ChapterRef, takeaway: String? = null) =
        complete(ref, 1000, 300, Verification.TAKEAWAY, takeaway)

    @Test fun `saving a position keeps the chapter completed`() = runTest {
        val repo = repository()
        repo.savePosition(mark1, 12, 1000)
        assertEquals(emptySet<ChapterRef>(), repo.completedChapters.first())
        repo.finish(mark1)
        assertEquals(12, repo.lastReadVerse(mark1))
        repo.savePosition(mark1, 3, 1000)
        assertEquals(3, repo.lastReadVerse(mark1))
        assertEquals(setOf(mark1), repo.completedChapters.first())
        assertEquals(0, repo.lastReadVerse(ChapterRef("MRK", 2)))
    }

    @Test fun `completion is dated in the local zone and cleans the takeaway`() = runTest {
        repository("Asia/Kolkata").finish(mark1, "  follow him now ")
        repository("UTC").finish(mark1, "  ")
        assertEquals(listOf("2026-12-23", "2026-12-22"), dao.completions.value.map { it.localDate })
        assertEquals("follow him now", dao.completions.value[0].takeaway)
        assertNull(dao.completions.value[1].takeaway)
    }

    @Test fun `streak updates on completion and when days pass`() = runTest {
        val repo = repository()
        val seen = mutableListOf<Int>()
        val job = launch { repo.streakDays.toList(seen) }
        runCurrent()
        repo.finish(mark1)
        runCurrent()
        advanceTimeBy(2 * 3_600_000L) // past midnight: yesterday still counts
        repo.finish(ChapterRef("MRK", 2))
        runCurrent()
        advanceTimeBy(48 * 3_600_000L) // a whole day missed
        assertEquals(listOf(0, 1, 2, 0), seen)
        job.cancel()
    }

    @Test fun `plan status follows progress`() = runTest {
        val repo = repository()
        repo.finish(mark1)
        repo.finish(ChapterRef("MRK", 3))
        val status = repo.planStatus.first()
        assertEquals(2, status.completedChapters)
        assertEquals(ChapterRef("MRK", 2), status.next)
        assertEquals("Mark 2", status.nextLabel)
        assertEquals(7, status.estimatedDaysLeft)
    }

    @Test fun `finished plan has nothing next`() = runTest {
        val repo = repository()
        (1..16).forEach { repo.finish(ChapterRef("MRK", it)) }
        val status = repo.planStatus.first()
        assertEquals(16, status.completedChapters)
        assertNull(status.next)
        assertNull(status.nextLabel)
        assertEquals(0, status.estimatedDaysLeft)
    }

    @Test fun `unknown plan falls back to Mark`() = runTest {
        settings.update { it.copy(planId = "gone") }
        assertEquals("mark", repository().planStatus.first().plan.id)
    }

    @Test fun `plans list whole books in order`() = runTest {
        val repo = repository()
        val plans = repo.plans()
        assertEquals(listOf("mark", "proverbs", "john", "psalms", "newtestament"), plans.map { it.id })
        assertEquals(listOf(16, 31, 21, 150, 16 + 21 + 22), plans.map { it.chapters.size })
        assertEquals(8, repo.estimateDays(plans[0], 10))
        assertEquals(16, repo.estimateDays(plans[0], 5))
    }
}
