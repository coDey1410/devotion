package com.bibletounlock.app.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

data class ChapterRef(val bookId: String, val chapter: Int)
data class VerseRef(val bookId: String, val chapter: Int, val verse: Int)

data class Book(
    val id: String,
    val name: String,
    val isOldTestament: Boolean,
    val chapterCount: Int,
    val introWho: String,
    val introWhat: String,
    val introWhy: String,
)

enum class BlockType { HEADING, SUBTITLE, DESCRIPTIVE, PARAGRAPH, POETRY }

/** A run of text inside a block. Short JSON names keep bible.db small. */
@Serializable
data class Segment(
    /** Verse this run belongs to; 0 for headings. */
    @SerialName("v") val verse: Int = 0,
    /** True on the first run of a verse: draw the verse number before it. */
    @SerialName("s") val startsVerse: Boolean = false,
    @SerialName("t") val text: String = "",
    @SerialName("j") val wordsOfJesus: Boolean = false,
    /** Footnote marker to draw after the text, or null. */
    @SerialName("n") val noteId: Int? = null,
)

data class Block(val type: BlockType, val indent: Int, val spaceBefore: Boolean, val segments: List<Segment>)
data class Footnote(val noteId: Int, val verse: Int, val text: String)

data class ChapterContent(
    val ref: ChapterRef,
    val bookName: String,
    val verseCount: Int,
    val wordCount: Int,
    val blocks: List<Block>,
    val footnotes: List<Footnote>,
)

data class DailyVerse(val ref: VerseRef, val reference: String, val text: String)

enum class HighlightColor { AMBER, SAGE, SKY, ROSE }
data class Annotation(val ref: VerseRef, val color: HighlightColor?, val note: String?, val updatedAt: Long)

enum class Verification { KEY_PHRASE, RECAP, TAKEAWAY }

data class LockedApp(val packageName: String, val label: String, val enabled: Boolean)

enum class WindowMode {
    /** Locked apps stay locked even with minutes banked (morning quiet time, late night). Peek still works. */
    QUIET,
    /** Locking is off during the window. */
    FREE,
}

data class ScheduleWindow(
    val id: Long = 0,
    val name: String,
    val mode: WindowMode,
    val startMinute: Int,
    val endMinute: Int,
    val daysMask: Int = 0b1111111,
    val enabled: Boolean = true,
)

enum class LedgerType { EARN_READING, SPEND_APP }
data class LedgerEntry(val timestamp: Long, val type: LedgerType, val deltaSeconds: Long, val packageName: String?)

enum class Familiarity { STARTING, BASICS, FAIRLY, WELL }
enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

data class Settings(
    val onboardingDone: Boolean = false,
    val familiarity: Familiarity = Familiarity.STARTING,
    val dailyMinutes: Int = 10,
    /** Id of a [ReadingPlan]. */
    val planId: String = "mark",
    val lockingEnabled: Boolean = false,
    val rewardMinutes: Int = 15,
    val bankCapMinutes: Int = 60,
    val peekMinutes: Int = 3,
    val peeksPerDay: Int = 3,
    val pauseSeconds: Int = 4,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    /** Reader text scale, 0.8..1.6. */
    val textScale: Float = 1f,
    /** Read-aloud speed, 0.75..2. */
    val speechRate: Float = 1f,
    /** The spotlight tours of the main screen and of the reader have been seen or skipped. */
    val homeTourDone: Boolean = false,
    val readerTourDone: Boolean = false,
)

/** An ordered list of whole chapters. */
data class ReadingPlan(val id: String, val title: String, val chapters: List<ChapterRef>)

data class PlanStatus(
    val plan: ReadingPlan,
    val completedChapters: Int,
    /** Next unread chapter, or null when the plan is finished. */
    val next: ChapterRef?,
    val nextLabel: String?,
    /** Honest estimate from remaining word count, 200 wpm and the daily budget. */
    val estimatedDaysLeft: Int,
)

data class AppUsage(val packageName: String, val label: String, val totalMillisLast7Days: Long)

object FreeTier { const val MAX_LOCKED_APPS = 2 }
