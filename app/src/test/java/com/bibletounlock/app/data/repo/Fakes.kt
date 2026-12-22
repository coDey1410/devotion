package com.bibletounlock.app.data.repo

import com.bibletounlock.app.data.bible.BibleDao
import com.bibletounlock.app.data.bible.BlockEntity
import com.bibletounlock.app.data.bible.BookEntity
import com.bibletounlock.app.data.bible.ChapterEntity
import com.bibletounlock.app.data.bible.CrossReferenceEntity
import com.bibletounlock.app.data.bible.FootnoteEntity
import com.bibletounlock.app.data.bible.VerseEntity
import com.bibletounlock.app.data.user.AnnotationDao
import com.bibletounlock.app.data.user.AnnotationEntity
import com.bibletounlock.app.data.user.LockedAppEntity
import com.bibletounlock.app.data.user.ReadProgressEntity
import com.bibletounlock.app.data.user.ReadingCompletionEntity
import com.bibletounlock.app.data.user.ReadingDao
import com.bibletounlock.app.data.user.RulesDao
import com.bibletounlock.app.data.user.ScheduleWindowEntity
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.yield

/** Every chapter has 1,000 words. */
class FakeBibleDao(
    private val blocks: List<BlockEntity> = emptyList(),
    private val footnotes: List<FootnoteEntity> = emptyList(),
) : BibleDao {
    private val books = listOf(
        Triple("PSA", "Psalms", 150), Triple("PRO", "Proverbs", 31), Triple("MRK", "Mark", 16),
        Triple("JHN", "John", 21), Triple("REV", "Revelation", 22),
    ).mapIndexed { i, (id, name, count) -> BookEntity(id, name, i, if (i < 2) "OT" else "NT", count, "who", "what", "why") }

    override suspend fun books() = books
    override suspend fun book(bookId: String) = books.find { it.id == bookId }
    override suspend fun chapters(bookId: String) =
        (1..(book(bookId)?.chapterCount ?: 0)).map { ChapterEntity(bookId, it, 20, 1000) }
    override suspend fun chapter(bookId: String, chapter: Int) = chapters(bookId).find { it.chapter == chapter }
    override suspend fun blocks(bookId: String, chapter: Int) = blocks
    override suspend fun footnotes(bookId: String, chapter: Int) = footnotes
    override suspend fun verse(bookId: String, chapter: Int, verse: Int) =
        VerseEntity(bookId, chapter, verse, "text of $bookId $chapter:$verse")
    override suspend fun crossReferences(bookId: String, chapter: Int, verse: Int, limit: Int) =
        emptyList<CrossReferenceEntity>()
}

class FakeReadingDao : ReadingDao {
    val progress = MutableStateFlow(emptyList<ReadProgressEntity>())
    val completions = MutableStateFlow(emptyList<ReadingCompletionEntity>())

    override suspend fun upsertProgress(progress: ReadProgressEntity) = this.progress.update { rows ->
        rows.filterNot { it.bookId == progress.bookId && it.chapter == progress.chapter } + progress
    }
    override suspend fun progress(bookId: String, chapter: Int) =
        progress.value.find { it.bookId == bookId && it.chapter == chapter }
    override fun allProgress(): Flow<List<ReadProgressEntity>> = progress
    override suspend fun insertCompletion(completion: ReadingCompletionEntity): Long {
        completions.update { it + completion }
        return completions.value.size.toLong()
    }
    override fun completionDates() = completions.map { rows -> rows.map { it.localDate }.distinct().sortedDescending() }
    override fun recentCompletions(limit: Int) = completions.map { it.takeLast(limit).reversed() }
}

class FakeAnnotationDao : AnnotationDao {
    val rows = MutableStateFlow(emptyList<AnnotationEntity>())

    override suspend fun upsert(annotation: AnnotationEntity) = rows.update { rows ->
        val id = if (annotation.id == 0L) (rows.maxOfOrNull { it.id } ?: 0) + 1 else annotation.id
        rows.filterNot { it.id == id } + annotation.copy(id = id)
    }
    override fun forChapter(bookId: String, chapter: Int) =
        rows.map { rows -> rows.filter { it.bookId == bookId && it.chapter == chapter } }
    override suspend fun find(bookId: String, chapter: Int, verse: Int) =
        rows.value.find { it.bookId == bookId && it.chapter == chapter && it.verse == verse }
    override fun all(): Flow<List<AnnotationEntity>> = rows
    override suspend fun delete(bookId: String, chapter: Int, verse: Int) =
        rows.update { rows -> rows.filterNot { it.bookId == bookId && it.chapter == chapter && it.verse == verse } }
}

class FakeRulesDao : RulesDao {
    val apps = MutableStateFlow(emptyList<LockedAppEntity>())
    val windowRows = MutableStateFlow(emptyList<ScheduleWindowEntity>())

    override fun lockedApps(): Flow<List<LockedAppEntity>> = apps
    override suspend fun upsertApp(app: LockedAppEntity) {
        yield() // lets a concurrent addApp interleave, as real I/O would
        apps.update { rows -> rows.filterNot { it.packageName == app.packageName } + app }
    }
    override suspend fun deleteApp(packageName: String) =
        apps.update { rows -> rows.filterNot { it.packageName == packageName } }
    override fun windows(): Flow<List<ScheduleWindowEntity>> = windowRows
    override suspend fun upsertWindow(window: ScheduleWindowEntity) = windowRows.update { it + window }
    override suspend fun deleteWindow(id: Long) = windowRows.update { rows -> rows.filterNot { it.id == id } }
}

class FakeSettings(initial: Settings = Settings()) : SettingsRepository {
    override val settings = MutableStateFlow(initial)
    override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
}
