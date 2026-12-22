package com.bibletounlock.app.data.user

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface RulesDao {
    @Query("SELECT * FROM locked_apps ORDER BY added_at")
    fun lockedApps(): Flow<List<LockedAppEntity>>

    @Upsert
    suspend fun upsertApp(app: LockedAppEntity)

    @Query("DELETE FROM locked_apps WHERE package_name = :packageName")
    suspend fun deleteApp(packageName: String)

    @Query("SELECT * FROM schedule_windows ORDER BY start_minute")
    fun windows(): Flow<List<ScheduleWindowEntity>>

    @Upsert
    suspend fun upsertWindow(window: ScheduleWindowEntity)

    @Query("DELETE FROM schedule_windows WHERE id = :id")
    suspend fun deleteWindow(id: Long)
}

@Dao
abstract class LedgerDao {
    @Query("SELECT COALESCE(SUM(delta_seconds), 0) FROM bank_ledger")
    abstract fun balance(): Flow<Long>

    @Query("SELECT COALESCE(SUM(delta_seconds), 0) FROM bank_ledger")
    abstract suspend fun balanceNow(): Long

    /** Returns -1 when source_key already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(entry: LedgerEntryEntity): Long

    @Query("SELECT * FROM bank_ledger ORDER BY timestamp DESC, id DESC LIMIT :limit")
    abstract fun recent(limit: Int): Flow<List<LedgerEntryEntity>>

    /** Adds a reward, trimmed so the balance never exceeds [capSeconds]. Returns seconds added; 0 if already rewarded. */
    @Transaction
    open suspend fun earn(entry: LedgerEntryEntity, capSeconds: Long): Long {
        val room = (capSeconds - balanceNow()).coerceAtLeast(0)
        val granted = entry.deltaSeconds.coerceIn(0, room)
        val id = insert(entry.copy(deltaSeconds = granted))
        return if (id == -1L) 0 else granted
    }

    /** Charges at most the remaining balance. Returns the new balance, never negative. */
    @Transaction
    open suspend fun spend(entry: LedgerEntryEntity): Long {
        val before = balanceNow().coerceAtLeast(0)
        val charge = (-entry.deltaSeconds).coerceIn(0, before)
        if (charge > 0) insert(entry.copy(deltaSeconds = -charge))
        return before - charge
    }
}

@Dao
abstract class PeekDao {
    @Query("SELECT COUNT(*) FROM utility_peeks WHERE local_date = :localDate")
    abstract fun usedOn(localDate: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM utility_peeks WHERE local_date = :localDate")
    abstract suspend fun usedOnNow(localDate: String): Int

    @Insert
    abstract suspend fun insert(peek: UtilityPeekEntity): Long

    /** Records a peek only if the daily limit allows it. */
    @Transaction
    open suspend fun tryUse(peek: UtilityPeekEntity, dailyLimit: Int): Boolean {
        if (usedOnNow(peek.localDate) >= dailyLimit) return false
        insert(peek)
        return true
    }
}

@Dao
interface ReadingDao {
    @Upsert
    suspend fun upsertProgress(progress: ReadProgressEntity)

    @Query("SELECT * FROM read_progress WHERE book_id = :bookId AND chapter = :chapter")
    suspend fun progress(bookId: String, chapter: Int): ReadProgressEntity?

    @Query("SELECT * FROM read_progress")
    fun allProgress(): Flow<List<ReadProgressEntity>>

    @Insert
    suspend fun insertCompletion(completion: ReadingCompletionEntity): Long

    @Query("SELECT DISTINCT local_date FROM reading_completions ORDER BY local_date DESC")
    fun completionDates(): Flow<List<String>>

    @Query("SELECT * FROM reading_completions ORDER BY completed_at DESC LIMIT :limit")
    fun recentCompletions(limit: Int): Flow<List<ReadingCompletionEntity>>
}

@Dao
interface AnnotationDao {
    @Upsert
    suspend fun upsert(annotation: AnnotationEntity)

    @Query("SELECT * FROM annotations WHERE book_id = :bookId AND chapter = :chapter")
    fun forChapter(bookId: String, chapter: Int): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations WHERE book_id = :bookId AND chapter = :chapter AND verse = :verse")
    suspend fun find(bookId: String, chapter: Int, verse: Int): AnnotationEntity?

    @Query("SELECT * FROM annotations ORDER BY updated_at DESC")
    fun all(): Flow<List<AnnotationEntity>>

    @Query("DELETE FROM annotations WHERE book_id = :bookId AND chapter = :chapter AND verse = :verse")
    suspend fun delete(bookId: String, chapter: Int, verse: Int)
}

@Database(
    entities = [
        LockedAppEntity::class, ScheduleWindowEntity::class, LedgerEntryEntity::class,
        UtilityPeekEntity::class, ReadProgressEntity::class, ReadingCompletionEntity::class,
        AnnotationEntity::class,
    ],
    version = 1,
)
abstract class UserDatabase : RoomDatabase() {
    abstract fun rulesDao(): RulesDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun peekDao(): PeekDao
    abstract fun readingDao(): ReadingDao
    abstract fun annotationDao(): AnnotationDao

    companion object {
        /** Never add destructive migration here: this is the reader's own data. */
        fun create(context: Context): UserDatabase =
            Room.databaseBuilder(context, UserDatabase::class.java, "user.db").build()
    }
}
