package com.bibletounlock.app.data.repo

import com.bibletounlock.app.data.bible.BibleDao
import com.bibletounlock.app.data.user.ReadProgressEntity
import com.bibletounlock.app.data.user.ReadingCompletionEntity
import com.bibletounlock.app.data.user.ReadingDao
import com.bibletounlock.app.domain.BibleRepository
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Clock
import com.bibletounlock.app.domain.PlanStatus
import com.bibletounlock.app.domain.ReadingPlan
import com.bibletounlock.app.domain.ReadingRepository
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.Verification
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

class RoomReadingRepository(
    private val dao: ReadingDao,
    private val bible: BibleRepository,
    private val bibleDao: BibleDao,
    settings: SettingsRepository,
    private val clock: Clock,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ReadingRepository {
    /** Keeps a late position save from overwriting a completion. */
    private val progressLock = Mutex()
    private val wordCounts = ConcurrentHashMap<String, Map<Int, Int>>()

    override suspend fun savePosition(ref: ChapterRef, lastReadVerse: Int, wordCount: Int) = progressLock.withLock {
        val completedAt = dao.progress(ref.bookId, ref.chapter)?.completedAt
        dao.upsertProgress(
            ReadProgressEntity(ref.bookId, ref.chapter, lastReadVerse, wordCount, clock.now(), completedAt),
        )
    }

    override suspend fun lastReadVerse(ref: ChapterRef): Int =
        dao.progress(ref.bookId, ref.chapter)?.lastReadVerse ?: 0

    override suspend fun complete(
        ref: ChapterRef,
        wordCount: Int,
        activeSeconds: Long,
        verification: Verification,
        takeaway: String?,
    ) = progressLock.withLock {
        val now = clock.now()
        dao.insertCompletion(
            ReadingCompletionEntity(
                bookId = ref.bookId,
                chapter = ref.chapter,
                wordCount = wordCount,
                activeSeconds = activeSeconds,
                verification = verification.name,
                takeaway = takeaway?.trim()?.ifEmpty { null },
                completedAt = now,
                localDate = localDate(now, zone()).toString(),
            ),
        )
        val lastReadVerse = dao.progress(ref.bookId, ref.chapter)?.lastReadVerse ?: 0
        dao.upsertProgress(ReadProgressEntity(ref.bookId, ref.chapter, lastReadVerse, wordCount, now, now))
    }

    override val completedChapters: Flow<Set<ChapterRef>> = dao.allProgress()
        .map { rows -> rows.filter { it.completedAt != null }.mapTo(mutableSetOf()) { ChapterRef(it.bookId, it.chapter) } }
        .distinctUntilChanged()

    override val streakDays: Flow<Int> =
        combine(dao.completionDates(), localDates(clock::now, zone)) { dates, _ ->
            // Read the clock again: a completion just after midnight can arrive before the date tick.
            streakDays(dates.mapTo(mutableSetOf()) { LocalDate.parse(it) }, localDate(clock.now(), zone()))
        }.distinctUntilChanged()

    override val planStatus: Flow<PlanStatus> = combine(
        settings.settings.map { it.planId to it.dailyMinutes }.distinctUntilChanged(),
        completedChapters,
    ) { (planId, dailyMinutes), completed ->
        val plans = plans()
        val plan = plans.find { it.id == planId } ?: plans.first { it.id == ReadingPlans.DEFAULT_ID }
        val remaining = plan.chapters.filterNot { it in completed }
        val next = nextUnread(plan.chapters, completed)
        PlanStatus(
            plan = plan,
            completedChapters = plan.chapters.size - remaining.size,
            next = next,
            nextLabel = next?.let { bible.label(it.bookId, it.chapter) },
            estimatedDaysLeft = daysToRead(words(remaining), dailyMinutes),
        )
    }.distinctUntilChanged()

    override suspend fun plans(): List<ReadingPlan> = ReadingPlans.from(bible.books())

    override suspend fun estimateDays(plan: ReadingPlan, dailyMinutes: Int): Int =
        daysToRead(words(plan.chapters), dailyMinutes)

    private suspend fun words(chapters: List<ChapterRef>): Int = chapters.sumOf { ref ->
        val counts = wordCounts[ref.bookId]
            ?: bibleDao.chapters(ref.bookId).associate { it.chapter to it.wordCount }.also { wordCounts[ref.bookId] = it }
        counts[ref.chapter] ?: 0
    }
}
