package com.bibletounlock.app.reading

import kotlin.math.ceil

/** What still stands between the reader and a counted chapter. */
data class ReadingGate(val remainingSeconds: Long, val unreadPages: List<Int>) {
    val isMet: Boolean get() = remainingSeconds == 0L && unreadPages.isEmpty()
}

/**
 * Anti-skim gate. All timestamps are monotonic milliseconds supplied by the caller. Time counts only while the
 * reader is resumed and for at most [IDLE_LIMIT_MS] after the last interaction.
 */
class ReadingSession(private val pageCount: Int, wordCount: Int, restored: Snapshot = Snapshot()) {

    /** Safe to persist: holds no timestamps, which would be meaningless after a reboot. */
    data class Snapshot(val activeMillis: Long = 0, val finishedPages: Set<Int> = emptySet())

    val requiredMillis: Long = ceil(wordCount.coerceAtLeast(0) * 60_000.0 / MAX_WORDS_PER_MINUTE).toLong()

    private var activeMillis = restored.activeMillis
    private val finishedPages = restored.finishedPages.filterTo(mutableSetOf()) { it in 0 until pageCount }
    private var resumed = false
    private var settledAt = 0L
    private var lastInteraction = 0L

    fun resume(now: Long) {
        if (resumed) return
        resumed = true
        settledAt = now
        lastInteraction = now
    }

    fun pause(now: Long) {
        settle(now)
        resumed = false
    }

    fun interact(now: Long) {
        settle(now)
        lastInteraction = maxOf(lastInteraction, now)
    }

    fun finishPage(page: Int, now: Long) {
        interact(now)
        if (page in 0 until pageCount) finishedPages += page
    }

    fun gate(now: Long): ReadingGate {
        settle(now)
        val left = (requiredMillis - activeMillis).coerceAtLeast(0)
        return ReadingGate((left + 999) / 1000, (0 until pageCount).filter { it !in finishedPages })
    }

    fun snapshot(now: Long): Snapshot {
        settle(now)
        return Snapshot(activeMillis, finishedPages.toSet())
    }

    private fun settle(now: Long) {
        if (!resumed || now <= settledAt) return
        val countUntil = minOf(now, lastInteraction + IDLE_LIMIT_MS)
        activeMillis += (countUntil - settledAt).coerceAtLeast(0)
        settledAt = now
    }

    companion object {
        const val MAX_WORDS_PER_MINUTE = 400
        const val IDLE_LIMIT_MS = 2 * 60_000L
    }
}
