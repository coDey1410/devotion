package com.bibletounlock.app.data.bible

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Read-only scripture database, shipped as assets/bible.db.
 * It is separate from user.db so that a new text release can replace it
 * without touching the reader's highlights, progress or minute bank.
 * tools/build_bible_db.py creates the tables from Room's exported schema JSON.
 */

@Entity(tableName = "books")
data class BookEntity(
    /** USFM id, e.g. "GEN", "PSA", "MRK". */
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    /** "OT" or "NT". */
    val testament: String,
    @ColumnInfo(name = "chapter_count") val chapterCount: Int,
    /** Original short orientation text (not scripture): who is speaking, what is happening, why it matters. */
    @ColumnInfo(name = "intro_who") val introWho: String,
    @ColumnInfo(name = "intro_what") val introWhat: String,
    @ColumnInfo(name = "intro_why") val introWhy: String,
)

@Entity(tableName = "chapters", primaryKeys = ["book_id", "chapter"])
data class ChapterEntity(
    @ColumnInfo(name = "book_id") val bookId: String,
    val chapter: Int,
    @ColumnInfo(name = "verse_count") val verseCount: Int,
    @ColumnInfo(name = "word_count") val wordCount: Int,
)

/** One display unit: a heading, a paragraph (possibly several verses) or a single line of poetry. */
@Entity(tableName = "blocks", primaryKeys = ["book_id", "chapter", "ordinal"])
data class BlockEntity(
    @ColumnInfo(name = "book_id") val bookId: String,
    val chapter: Int,
    val ordinal: Int,
    /** Name of a [com.bibletounlock.app.domain.BlockType]. */
    val type: String,
    /** Poetry indent level: 0 for prose, 1.. for poetry. */
    val indent: Int,
    /** True when extra vertical space (stanza break) precedes this block. */
    @ColumnInfo(name = "space_before") val spaceBefore: Boolean,
    /** JSON array of [com.bibletounlock.app.domain.Segment]. */
    @ColumnInfo(name = "segments_json") val segmentsJson: String,
)

/** Plain verse text for the daily verse, widget, notes and search. */
@Entity(tableName = "verses", primaryKeys = ["book_id", "chapter", "verse"])
data class VerseEntity(
    @ColumnInfo(name = "book_id") val bookId: String,
    val chapter: Int,
    val verse: Int,
    val text: String,
)

@Entity(tableName = "footnotes", primaryKeys = ["book_id", "chapter", "note_id"])
data class FootnoteEntity(
    @ColumnInfo(name = "book_id") val bookId: String,
    val chapter: Int,
    @ColumnInfo(name = "note_id") val noteId: Int,
    val verse: Int,
    val text: String,
)

/** Schema is in place for v1.5; the table ships empty in v1.0. */
@Entity(
    tableName = "cross_references",
    indices = [Index(value = ["from_book", "from_chapter", "from_verse"])],
)
data class CrossReferenceEntity(
    @PrimaryKey val id: Long,
    @ColumnInfo(name = "from_book") val fromBook: String,
    @ColumnInfo(name = "from_chapter") val fromChapter: Int,
    @ColumnInfo(name = "from_verse") val fromVerse: Int,
    @ColumnInfo(name = "to_book") val toBook: String,
    @ColumnInfo(name = "to_chapter") val toChapter: Int,
    @ColumnInfo(name = "to_verse_start") val toVerseStart: Int,
    @ColumnInfo(name = "to_verse_end") val toVerseEnd: Int,
    val votes: Int,
)
