package com.bibletounlock.app.data.repo

import com.bibletounlock.app.domain.ChapterRef
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal const val READING_WORDS_PER_MINUTE = 200

/** Consecutive days in [dates] ending today or, if today has none yet, yesterday. */
internal fun streakDays(dates: Set<LocalDate>, today: LocalDate): Int {
    val last = if (today in dates) today else today.minusDays(1)
    return generateSequence(last) { it.minusDays(1) }.takeWhile { it in dates }.count()
}

internal fun nextUnread(chapters: List<ChapterRef>, completed: Set<ChapterRef>): ChapterRef? =
    chapters.firstOrNull { it !in completed }

/** Whole days needed to read [words] at [READING_WORDS_PER_MINUTE], rounded up. */
internal fun daysToRead(words: Int, dailyMinutes: Int): Int {
    val perDay = READING_WORDS_PER_MINUTE * dailyMinutes.coerceAtLeast(1)
    return (words + perDay - 1) / perDay
}

internal fun localDate(epochMillis: Long, zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

internal fun millisToNextMidnight(epochMillis: Long, zone: ZoneId): Long {
    val midnight = localDate(epochMillis, zone).plusDays(1).atStartOfDay(zone).toInstant()
    return Duration.between(Instant.ofEpochMilli(epochMillis), midnight).toMillis()
}

/**
 * Emits the local date now and whenever it changes. Delays do not advance while the device sleeps and the
 * time zone can change, so the date is also checked every [recheckMillis].
 */
internal fun localDates(
    now: () -> Long,
    zone: () -> ZoneId,
    recheckMillis: Long = 10 * 60_000L,
): Flow<LocalDate> = flow {
    while (true) {
        val time = now()
        emit(localDate(time, zone()))
        delay(millisToNextMidnight(time, zone()).coerceIn(1, recheckMillis))
    }
}.distinctUntilChanged()
