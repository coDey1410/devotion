package com.bibletounlock.app.data.bible

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Dao
interface BibleDao {
    @Query("SELECT * FROM books ORDER BY sort_order")
    suspend fun books(): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :bookId")
    suspend fun book(bookId: String): BookEntity?

    @Query("SELECT * FROM chapters WHERE book_id = :bookId ORDER BY chapter")
    suspend fun chapters(bookId: String): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE book_id = :bookId AND chapter = :chapter")
    suspend fun chapter(bookId: String, chapter: Int): ChapterEntity?

    @Query("SELECT * FROM blocks WHERE book_id = :bookId AND chapter = :chapter ORDER BY ordinal")
    suspend fun blocks(bookId: String, chapter: Int): List<BlockEntity>

    @Query("SELECT * FROM footnotes WHERE book_id = :bookId AND chapter = :chapter ORDER BY note_id")
    suspend fun footnotes(bookId: String, chapter: Int): List<FootnoteEntity>

    @Query("SELECT * FROM verses WHERE book_id = :bookId AND chapter = :chapter AND verse = :verse")
    suspend fun verse(bookId: String, chapter: Int, verse: Int): VerseEntity?

    @Query(
        "SELECT * FROM cross_references WHERE from_book = :bookId AND from_chapter = :chapter " +
            "AND from_verse = :verse ORDER BY votes DESC LIMIT :limit",
    )
    suspend fun crossReferences(bookId: String, chapter: Int, verse: Int, limit: Int): List<CrossReferenceEntity>
}

@Database(
    entities = [
        BookEntity::class, ChapterEntity::class, BlockEntity::class,
        VerseEntity::class, FootnoteEntity::class, CrossReferenceEntity::class,
    ],
    version = 1,
)
abstract class BibleDatabase : RoomDatabase() {
    abstract fun bibleDao(): BibleDao

    companion object {
        fun create(context: Context): BibleDatabase =
            Room.databaseBuilder(context, BibleDatabase::class.java, "bible.db")
                .createFromAsset("bible.db")
                // Safe here only: this database holds no user data, so a new version is re-copied from assets.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
