package com.bibletounlock.app.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface BibleRepository {
    suspend fun books(): List<Book>
    suspend fun chapter(ref: ChapterRef): ChapterContent?
    /** Next chapter in canonical order, or null after Revelation 22. */
    suspend fun next(ref: ChapterRef): ChapterRef?
    suspend fun verseText(ref: VerseRef): String?
    /** Deterministic for a given date (ISO yyyy-MM-dd). */
    suspend fun dailyVerse(localDate: String): DailyVerse
    /** e.g. "Mark 4" or "Mark 4:9". */
    suspend fun label(bookId: String, chapter: Int, verse: Int? = null): String
}

interface ReadingRepository {
    suspend fun savePosition(ref: ChapterRef, lastReadVerse: Int, wordCount: Int)
    suspend fun lastReadVerse(ref: ChapterRef): Int
    /** Records a verified completion. Does NOT credit the bank. */
    suspend fun complete(ref: ChapterRef, wordCount: Int, activeSeconds: Long, verification: Verification, takeaway: String?)
    val completedChapters: Flow<Set<ChapterRef>>
    /** Consecutive days with a completion, counting back from today or, if none yet today, yesterday. */
    val streakDays: Flow<Int>
    val planStatus: Flow<PlanStatus>
    /** Plans offered in onboarding and settings. */
    suspend fun plans(): List<ReadingPlan>
    /** Estimated days to finish [plan] from scratch at [dailyMinutes]. */
    suspend fun estimateDays(plan: ReadingPlan, dailyMinutes: Int): Int
}

interface AnnotationRepository {
    fun forChapter(ref: ChapterRef): Flow<List<Annotation>>
    val all: Flow<List<Annotation>>
    /** Null colour and blank note removes the annotation. */
    suspend fun save(ref: VerseRef, color: HighlightColor?, note: String?)
}

sealed interface AddAppResult {
    data object Added : AddAppResult
    data object LimitReached : AddAppResult
}

interface RulesRepository {
    val lockedApps: Flow<List<LockedApp>>
    val windows: Flow<List<ScheduleWindow>>
    suspend fun addApp(packageName: String, label: String): AddAppResult
    suspend fun removeApp(packageName: String)
    suspend fun saveWindow(window: ScheduleWindow)
    suspend fun deleteWindow(id: Long)
}

interface SettingsRepository {
    val settings: Flow<Settings>
    suspend fun update(transform: (Settings) -> Settings)
}

/** Time banking. All amounts are in seconds. */
interface MinuteBank {
    val balanceSeconds: Flow<Long>
    val peeksLeftToday: Flow<Int>
    fun recent(limit: Int): Flow<List<LedgerEntry>>
    /**
     * Credits a verified chapter once per chapter per local day; returns seconds actually granted
     * (0 if already credited today or the bank is full).
     */
    suspend fun creditReading(ref: ChapterRef, wordCount: Int): Long
    /** What [creditReading] would offer for this length, before the cap. */
    suspend fun rewardFor(wordCount: Int): Long
}

data class InstalledApp(val packageName: String, val label: String)

/** Wraps UsageStatsManager and PackageManager. */
interface UsageReader {
    fun hasUsageAccess(): Boolean
    /** Real totals for the last 7 days, largest first; empty without permission. */
    suspend fun last7Days(): List<AppUsage>
    /** Launchable apps that may be locked: excludes this app, launchers, dialer, settings and system UI. */
    suspend fun lockableApps(): List<InstalledApp>
    /** Times the app was brought to the foreground since local midnight. */
    suspend fun opensToday(packageName: String): Int
}

interface LockController {
    /** True while the monitor service is running. */
    val running: StateFlow<Boolean>
    /** Starts or stops the service to match settings and permissions. Safe to call often. */
    suspend fun sync()
}

fun interface Clock { fun now(): Long }
