package com.bibletounlock.app.data.repo

import com.bibletounlock.app.data.bible.BibleDao
import com.bibletounlock.app.data.bible.BlockEntity
import com.bibletounlock.app.data.bible.BookEntity
import com.bibletounlock.app.data.bible.FootnoteEntity
import com.bibletounlock.app.domain.BibleRepository
import com.bibletounlock.app.domain.Block
import com.bibletounlock.app.domain.BlockType
import com.bibletounlock.app.domain.Book
import com.bibletounlock.app.domain.ChapterContent
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.DailyVerse
import com.bibletounlock.app.domain.Footnote
import com.bibletounlock.app.domain.Segment
import com.bibletounlock.app.domain.VerseRef
import kotlinx.serialization.json.Json
import java.time.LocalDate

class RoomBibleRepository(private val dao: BibleDao) : BibleRepository {
    private val json = Json { ignoreUnknownKeys = true }

    /** bible.db never changes while the app runs. */
    @Volatile
    private var cachedBooks: List<Book>? = null

    override suspend fun books(): List<Book> =
        cachedBooks ?: dao.books().map { it.toDomain() }.also { cachedBooks = it }

    override suspend fun chapter(ref: ChapterRef): ChapterContent? {
        val chapter = dao.chapter(ref.bookId, ref.chapter) ?: return null
        return ChapterContent(
            ref = ref,
            bookName = book(ref.bookId)?.name ?: ref.bookId,
            verseCount = chapter.verseCount,
            wordCount = chapter.wordCount,
            blocks = dao.blocks(ref.bookId, ref.chapter).map { it.toDomain() },
            footnotes = dao.footnotes(ref.bookId, ref.chapter).map { it.toDomain() },
        )
    }

    override suspend fun next(ref: ChapterRef): ChapterRef? {
        val books = books()
        val index = books.indexOfFirst { it.id == ref.bookId }
        if (index < 0) return null
        if (ref.chapter < books[index].chapterCount) return ref.copy(chapter = ref.chapter + 1)
        return books.getOrNull(index + 1)?.let { ChapterRef(it.id, 1) }
    }

    override suspend fun verseText(ref: VerseRef): String? = dao.verse(ref.bookId, ref.chapter, ref.verse)?.text

    override suspend fun dailyVerse(localDate: String): DailyVerse {
        val ref = DailyVerses.forDate(LocalDate.parse(localDate))
        return DailyVerse(ref, label(ref.bookId, ref.chapter, ref.verse), verseText(ref).orEmpty())
    }

    override suspend fun label(bookId: String, chapter: Int, verse: Int?): String {
        // The book is "Psalms", but one of them is a "Psalm".
        val name = if (bookId == "PSA") "Psalm" else book(bookId)?.name ?: bookId
        return if (verse == null) "$name $chapter" else "$name $chapter:$verse"
    }

    private suspend fun book(id: String): Book? = books().find { it.id == id }

    private fun BlockEntity.toDomain() =
        Block(BlockType.valueOf(type), indent, spaceBefore, json.decodeFromString<List<Segment>>(segmentsJson))
}

private fun BookEntity.toDomain() =
    Book(id, name, testament == "OT", chapterCount, introWho, introWhat, introWhy)

private fun FootnoteEntity.toDomain() = Footnote(noteId, verse, text)
