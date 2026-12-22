package com.bibletounlock.app.reading

import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.VerseRef

/**
 * In-memory hand-offs between reader visits, used from the main thread only. Unfinished sessions stay here so that
 * leaving a chapter to check something else does not discard the time already read.
 */
class ReadingMemory {
    private val unfinished = mutableMapOf<ChapterRef, ReadingSession.Snapshot>()
    private var requestedVerse: VerseRef? = null

    fun remember(ref: ChapterRef, snapshot: ReadingSession.Snapshot) { unfinished[ref] = snapshot }
    fun recall(ref: ChapterRef): ReadingSession.Snapshot? = unfinished[ref]
    fun forget(ref: ChapterRef) { unfinished -= ref }

    /** Asks the next reader opened on this chapter to start at [verse]. */
    fun requestVerse(verse: VerseRef) { requestedVerse = verse }

    fun takeRequestedVerse(ref: ChapterRef): Int? {
        val verse = requestedVerse
        requestedVerse = null
        return verse?.takeIf { it.bookId == ref.bookId && it.chapter == ref.chapter }?.verse
    }

    companion object { val shared = ReadingMemory() }
}
