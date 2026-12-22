package com.bibletounlock.app.reading

import com.bibletounlock.app.domain.Block
import com.bibletounlock.app.domain.BlockType
import com.bibletounlock.app.domain.ChapterContent

private val whitespace = Regex("\\s+")

/** Whether two adjacent runs need a space, in case the stored runs were trimmed. */
fun needsSpace(before: CharSequence, after: CharSequence): Boolean {
    if (before.isEmpty() || after.isEmpty()) return false
    val left = before.last()
    val right = after.first()
    return !left.isWhitespace() && !right.isWhitespace() && left !in "([“‘" && right !in ",.;:!?)]”’"
}

fun joinRuns(runs: List<String>): String = buildString {
    runs.forEach { run ->
        if (needsSpace(this, run)) append(' ')
        append(run)
    }
}.trim()

fun wordCount(text: String): Int = text.split(whitespace).count { word -> word.any(Char::isLetterOrDigit) }

val Block.isHeading: Boolean get() = type == BlockType.HEADING || type == BlockType.SUBTITLE
val Block.plainText: String get() = joinRuns(segments.map { it.text })
val Block.verses: List<Int> get() = segments.map { it.verse }.filter { it > 0 }.distinct()

/** Text of one verse without headings. Psalm titles are included only when there is nothing else. */
fun ChapterContent.verseText(verse: Int): String {
    fun text(accept: (BlockType) -> Boolean) = joinRuns(
        blocks.filter { accept(it.type) }.flatMap { it.segments }.filter { it.verse == verse }.map { it.text },
    )
    return text { it == BlockType.PARAGRAPH || it == BlockType.POETRY }
        .ifEmpty { text { it == BlockType.DESCRIPTIVE } }
}

/** Number of the final verse. Not the same as verseCount: Mark 9 has 48 verses in this text but ends at verse 50. */
val ChapterContent.lastVerse: Int get() = blocks.flatMap { it.verses }.lastOrNull() ?: 0
