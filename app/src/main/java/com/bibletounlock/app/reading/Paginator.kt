package com.bibletounlock.app.reading

import com.bibletounlock.app.domain.Block
import com.bibletounlock.app.domain.BlockType

data class Page(val blocks: List<Block>, val wordCount: Int)

/**
 * Splits a chapter into pages of roughly 200 to 1000 words, only ever between blocks. The set of breaks with
 * the lowest total cost wins, which keeps pages even and avoids a tiny last page.
 */
object Paginator {
    const val MIN_WORDS = 200
    const val MAX_WORDS = 1000
    private const val TARGET_WORDS = 550
    private const val SINGLE_PAGE_WORDS = 800
    private const val OUT_OF_RANGE = 2.0
    private const val OUT_OF_RANGE_SLOPE = 8.0

    fun paginate(blocks: List<Block>): List<Page> {
        if (blocks.isEmpty()) return emptyList()
        val words = blocks.map { wordCount(it.plainText) }
        if (words.sum() <= SINGLE_PAGE_WORDS) return listOf(Page(blocks, words.sum()))

        val cost = DoubleArray(blocks.size + 1) { Double.POSITIVE_INFINITY }
        val previous = IntArray(blocks.size + 1)
        cost[0] = 0.0
        for (end in 1..blocks.size) {
            val breakCost = if (end == blocks.size) 0.0 else breakCost(blocks, end)
            if (breakCost.isInfinite()) continue
            var pageWords = 0
            for (start in end - 1 downTo 0) {
                pageWords += words[start]
                if (pageWords > 2 * MAX_WORDS && cost[end].isFinite()) break
                val total = cost[start] + sizeCost(pageWords) + breakCost
                if (total < cost[end]) {
                    cost[end] = total
                    previous[end] = start
                }
            }
        }

        val pages = ArrayDeque<Page>()
        var end = blocks.size
        while (end > 0) {
            val start = previous[end]
            pages.addFirst(Page(blocks.subList(start, end).toList(), words.subList(start, end).sum()))
            end = start
        }
        return pages
    }

    /** Grows with distance from the range: a few words too many is better than a page of leftovers. */
    private fun sizeCost(words: Int): Double {
        val deviation = (words - TARGET_WORDS).toDouble() / TARGET_WORDS
        val excess = when {
            words < MIN_WORDS -> (MIN_WORDS - words).toDouble() / MIN_WORDS
            words > MAX_WORDS -> (words - MAX_WORDS).toDouble() / MAX_WORDS
            else -> return deviation * deviation
        }
        return deviation * deviation + OUT_OF_RANGE + OUT_OF_RANGE_SLOPE * excess
    }

    /** Cost of starting a new page at [index]. Headings and psalm titles must stay with what follows them. */
    private fun breakCost(blocks: List<Block>, index: Int): Double {
        val before = blocks[index - 1]
        val after = blocks[index]
        return when {
            before.isHeading || before.type == BlockType.DESCRIPTIVE -> Double.POSITIVE_INFINITY
            after.isHeading -> 0.0
            after.spaceBefore -> 0.25
            else -> 0.6
        }
    }
}
