package com.bibletounlock.app.data.user

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "locked_apps")
data class LockedAppEntity(
    @PrimaryKey @ColumnInfo(name = "package_name") val packageName: String,
    val label: String,
    val enabled: Boolean,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

@Entity(tableName = "schedule_windows")
data class ScheduleWindowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Name of a [com.bibletounlock.app.domain.WindowMode]. */
    val mode: String,
    /** Minutes after local midnight. An end at or before the start means the window crosses midnight. */
    @ColumnInfo(name = "start_minute") val startMinute: Int,
    @ColumnInfo(name = "end_minute") val endMinute: Int,
    /** Bit 0 = Monday ... bit 6 = Sunday; refers to the day the window starts. */
    @ColumnInfo(name = "days_mask") val daysMask: Int,
    val enabled: Boolean,
)

/** Append-only. The balance is always SUM(delta_seconds), so it can be audited and never drifts. */
@Entity(
    tableName = "bank_ledger",
    indices = [Index(value = ["source_key"], unique = true), Index("timestamp")],
)
data class LedgerEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    /** Name of a [com.bibletounlock.app.domain.LedgerType]. */
    val type: String,
    @ColumnInfo(name = "delta_seconds") val deltaSeconds: Long,
    /** App charged, for spends. */
    @ColumnInfo(name = "package_name") val packageName: String?,
    /** Idempotency key for rewards, e.g. "read:MRK:1:2026-12-22"; null for spends (SQLite allows many nulls). */
    @ColumnInfo(name = "source_key") val sourceKey: String?,
)

@Entity(tableName = "utility_peeks", indices = [Index("local_date")])
data class UtilityPeekEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    /** ISO yyyy-MM-dd. */
    @ColumnInfo(name = "local_date") val localDate: String,
)

/** Resume position and completion state, one row per chapter. */
@Entity(tableName = "read_progress", primaryKeys = ["book_id", "chapter"])
data class ReadProgressEntity(
    @ColumnInfo(name = "book_id") val bookId: String,
    val chapter: Int,
    @ColumnInfo(name = "last_read_verse") val lastReadVerse: Int,
    @ColumnInfo(name = "word_count") val wordCount: Int,
    val timestamp: Long,
    @ColumnInfo(name = "completed_at") val completedAt: Long?,
)

/** One row per verified completion, used for streaks and daily totals. */
@Entity(tableName = "reading_completions", indices = [Index("local_date")])
data class ReadingCompletionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "book_id") val bookId: String,
    val chapter: Int,
    @ColumnInfo(name = "word_count") val wordCount: Int,
    @ColumnInfo(name = "active_seconds") val activeSeconds: Long,
    @ColumnInfo(name = "verification") val verification: String,
    @ColumnInfo(name = "takeaway") val takeaway: String?,
    @ColumnInfo(name = "completed_at") val completedAt: Long,
    @ColumnInfo(name = "local_date") val localDate: String,
)

@Entity(tableName = "annotations", indices = [Index(value = ["book_id", "chapter", "verse"], unique = true)])
data class AnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "book_id") val bookId: String,
    val chapter: Int,
    val verse: Int,
    /** Name of a [com.bibletounlock.app.domain.HighlightColor], or null for a note without a highlight. */
    val color: String?,
    val note: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)
