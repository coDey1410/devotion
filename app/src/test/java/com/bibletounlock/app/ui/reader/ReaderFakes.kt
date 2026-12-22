package com.bibletounlock.app.ui.reader

import com.bibletounlock.app.domain.Annotation
import com.bibletounlock.app.domain.AnnotationRepository
import com.bibletounlock.app.domain.BibleRepository
import com.bibletounlock.app.domain.Book
import com.bibletounlock.app.domain.ChapterContent
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.DailyVerse
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.domain.LedgerEntry
import com.bibletounlock.app.domain.MinuteBank
import com.bibletounlock.app.domain.PlanStatus
import com.bibletounlock.app.domain.ReadingPlan
import com.bibletounlock.app.domain.ReadingRepository
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.Verification
import com.bibletounlock.app.domain.VerseRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class FakeBible(private val chapters: List<ChapterContent>) : BibleRepository {
    override suspend fun books() = listOf(Book("PSA", "Psalms", true, 150, "who", "what", "why"))
    override suspend fun chapter(ref: ChapterRef) = chapters.find { it.ref == ref }
    override suspend fun next(ref: ChapterRef) =
        chapters.getOrNull(chapters.indexOfFirst { it.ref == ref } + 1)?.ref
    override suspend fun verseText(ref: VerseRef): String? = null
    override suspend fun dailyVerse(localDate: String): DailyVerse = error("unused")
    override suspend fun label(bookId: String, chapter: Int, verse: Int?) =
        "$bookId $chapter" + verse?.let { ":$it" }.orEmpty()
}

class FakeReading(var lastVerse: Int = 0) : ReadingRepository {
    val completions = mutableListOf<Pair<Verification, String?>>()
    var failNext = false
    override suspend fun savePosition(ref: ChapterRef, lastReadVerse: Int, wordCount: Int) { lastVerse = lastReadVerse }
    override suspend fun lastReadVerse(ref: ChapterRef) = lastVerse
    override suspend fun complete(
        ref: ChapterRef, wordCount: Int, activeSeconds: Long, verification: Verification, takeaway: String?,
    ) {
        if (failNext) { failNext = false; error("disk full") }
        completions += verification to takeaway
    }
    override val completedChapters: Flow<Set<ChapterRef>> = flowOf(emptySet())
    override val streakDays: Flow<Int> = flowOf(0)
    override val planStatus: Flow<PlanStatus> = emptyFlow()
    override suspend fun plans(): List<ReadingPlan> = emptyList()
    override suspend fun estimateDays(plan: ReadingPlan, dailyMinutes: Int) = 0
}

class FakeAnnotations : AnnotationRepository {
    private val stored = MutableStateFlow(emptyMap<VerseRef, Annotation>())
    override val all: Flow<List<Annotation>> = stored.map { it.values.toList() }
    override fun forChapter(ref: ChapterRef) =
        all.map { list -> list.filter { it.ref.bookId == ref.bookId && it.ref.chapter == ref.chapter } }
    override suspend fun save(ref: VerseRef, color: HighlightColor?, note: String?) =
        stored.update { if (color == null && note.isNullOrBlank()) it - ref else it + (ref to Annotation(ref, color, note, 0)) }
}

class FakeSettings : SettingsRepository {
    override val settings = MutableStateFlow(Settings())
    override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
}

class FakeBank(balance: Long = 0) : MinuteBank {
    override val balanceSeconds = MutableStateFlow(balance)
    override val peeksLeftToday: Flow<Int> = flowOf(3)
    var credits = 0
    var failNext = false
    private var countedToday = false
    override fun recent(limit: Int): Flow<List<LedgerEntry>> = flowOf(emptyList())
    override suspend fun rewardFor(wordCount: Int) = 600L
    override suspend fun creditReading(ref: ChapterRef, wordCount: Int): Long {
        if (failNext) { failNext = false; error("locked") }
        credits++
        if (countedToday) return 0
        val granted = minOf(600L, 3600L - balanceSeconds.value)
        if (granted > 0) countedToday = true
        balanceSeconds.value += granted
        return granted
    }
}
