package com.bibletounlock.app.speech

import com.bibletounlock.app.domain.Block
import com.bibletounlock.app.domain.BlockType
import com.bibletounlock.app.reading.Page
import com.bibletounlock.app.reading.TextPoint
import com.bibletounlock.app.reading.clip
import com.bibletounlock.app.reading.isHeading
import com.bibletounlock.app.reading.plainText

/** Where a block sits in the reader: page index, then block index within that page. */
data class BlockPosition(val page: Int, val block: Int)

/**
 * A chapter as one string to be spoken, without verse numbers or footnotes. Positions are character offsets into [text].
 * It is spoken in [chunks], because engines limit the length of one request and pause naturally between them.
 * With an [excerpt] only that part is spoken.
 */
class NarrationScript(pages: List<Page>, excerpt: Excerpt? = null) {
    data class Excerpt(val page: Int, val from: TextPoint, val to: TextPoint)

    val text: String
    val chunks: List<IntRange>
    private val starts: List<Pair<Int, BlockPosition>>

    init {
        val builder = StringBuilder()
        val blockStarts = mutableListOf<Pair<Int, BlockPosition>>()
        val breaks = mutableListOf<Int>()
        var previous: Block? = null
        pages.forEachIndexed { pageIndex, page ->
            page.blocks.forEachIndexed { blockIndex, block ->
                val spoken = when {
                    excerpt == null -> block.plainText
                    pageIndex != excerpt.page || blockIndex !in excerpt.from.block..excerpt.to.block -> ""
                    else -> block.plainText.clip(blockIndex, excerpt.from, excerpt.to)
                }.trim()
                if (spoken.isNotEmpty()) {
                    if (builder.isNotEmpty()) builder.append(' ')
                    if (startsChunk(previous, block)) breaks += builder.length
                    blockStarts += builder.length to BlockPosition(pageIndex, blockIndex)
                    builder.append(spoken)
                    previous = block
                }
            }
        }
        text = builder.toString()
        starts = blockStarts
        chunks = breaks.flatMapIndexed { index, start -> split(start, breaks.getOrElse(index + 1) { text.length }) }
    }

    fun blockAt(position: Int): BlockPosition? = starts.lastOrNull { it.first <= position }?.second ?: starts.firstOrNull()?.second

    /** Start of the given block, or of the next one that is spoken. */
    fun positionOf(target: BlockPosition): Int =
        starts.firstOrNull { (_, at) -> at.page > target.page || at.page == target.page && at.block >= target.block }?.first ?: 0

    fun chunkIndexAt(position: Int): Int = chunks.indexOfLast { it.first <= position }.coerceAtLeast(0)

    /** Moves back to the start of the word at [position], so speech never begins mid-word. */
    fun wordStart(position: Int): Int {
        var at = position.coerceIn(0, text.length)
        while (at > 0 && !text[at - 1].isWhitespace()) at--
        return at
    }

    /** Lines of one poetic sentence stay together; otherwise the voice drops at the end of every line. */
    private fun startsChunk(previous: Block?, block: Block): Boolean =
        previous == null || previous.isHeading || block.type != BlockType.POETRY || previous.type != BlockType.POETRY ||
            block.spaceBefore || previous.plainText.trimEnd().trimEnd('”', '’', '"').lastOrNull() in SENTENCE_ENDS

    private fun split(start: Int, end: Int): List<IntRange> {
        val parts = mutableListOf<IntRange>()
        var from = start
        while (end - from > MAX_CHUNK) {
            val limit = from + MAX_CHUNK
            val sentence = (limit downTo from + MAX_CHUNK / 4).firstOrNull {
                text[it] == ' ' && text.substring(from, it).trimEnd('”', '’', '"').last() in SENTENCE_ENDS
            }
            val cut = (sentence ?: text.lastIndexOf(' ', limit).takeIf { it > from } ?: (limit - 1)) + 1
            parts += from until cut
            from = cut
        }
        if (from < end) parts += from until end
        return parts
    }

    private companion object {
        const val MAX_CHUNK = 600
        val SENTENCE_ENDS = setOf('.', '?', '!')
    }
}
