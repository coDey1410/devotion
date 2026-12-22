package com.bibletounlock.app.data.repo

import com.bibletounlock.app.domain.ChapterRef
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingMathTest {
    private val today = LocalDate.parse("2026-03-01")
    private fun daysAgo(vararg days: Long) = days.map { today.minusDays(it) }.toSet()

    @Test fun `streak counts back from today across a month end`() = assertEquals(3, streakDays(daysAgo(0, 1, 2), today))
    @Test fun `streak survives while today is unread`() = assertEquals(2, streakDays(daysAgo(1, 2), today))
    @Test fun `gap ends the streak`() = assertEquals(1, streakDays(daysAgo(0, 2, 3), today))
    @Test fun `two missed days reset the streak`() = assertEquals(0, streakDays(daysAgo(2, 3), today))
    @Test fun `no reading is no streak`() = assertEquals(0, streakDays(emptySet(), today))
    @Test fun `a date ahead of today is ignored after flying west`() =
        assertEquals(2, streakDays(daysAgo(-1, 0, 1), today))

    @Test fun `days round up and never divide by zero`() {
        assertEquals(0, daysToRead(0, 10))
        assertEquals(1, daysToRead(1, 10))
        assertEquals(1, daysToRead(2000, 10))
        assertEquals(2, daysToRead(2001, 10))
        assertEquals(5, daysToRead(1000, 0))
    }

    @Test fun `next unread skips finished chapters`() {
        val chapters = (1..3).map { ChapterRef("MRK", it) }
        assertEquals(chapters[1], nextUnread(chapters, setOf(chapters[0], chapters[2])))
        assertNull(nextUnread(chapters, chapters.toSet()))
    }

    @Test fun `local date depends on the zone`() {
        val time = Instant.parse("2026-03-01T20:00:00Z").toEpochMilli()
        assertEquals("2026-03-01", localDate(time, ZoneId.of("UTC")).toString())
        assertEquals("2026-03-02", localDate(time, ZoneId.of("Asia/Kolkata")).toString())
    }

    @Test fun `midnight respects daylight saving`() {
        val zone = ZoneId.of("America/New_York")
        val start = LocalDate.parse("2026-03-08").atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals(23 * 3_600_000L, millisToNextMidnight(start, zone))
    }

    @Test fun `date ticks exactly at midnight`() = runTest {
        val start = Instant.parse("2026-03-01T23:55:00Z").toEpochMilli()
        val dates = localDates({ start + currentTime }, { ZoneId.of("UTC") }).take(2).toList()
        assertEquals(listOf("2026-03-01", "2026-03-02"), dates.map { it.toString() })
        assertEquals(5 * 60_000L, currentTime)
    }
}
