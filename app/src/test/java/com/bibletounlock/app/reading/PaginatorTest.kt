package com.bibletounlock.app.reading

import com.bibletounlock.app.domain.Block
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaginatorTest {
    private fun assertIntact(blocks: List<Block>, pages: List<Page>) = assertEquals(blocks, pages.flatMap { it.blocks })

    @Test fun `short chapter is one page`() {
        assertEquals(listOf(psalm117.blocks), Paginator.paginate(psalm117.blocks).map { it.blocks })
    }

    @Test fun `empty chapter has no pages`() = assertTrue(Paginator.paginate(emptyList()).isEmpty())

    @Test fun `long chapter splits into even pages within limits`() {
        val blocks = (1..176).flatMap { listOf(poetry(it, "a b c d e f g h", true), poetry(it, "i j k l m n o p")) }
        val pages = Paginator.paginate(blocks)
        assertIntact(blocks, pages)
        assertTrue(pages.size > 1)
        assertTrue(pages.all { it.wordCount in Paginator.MIN_WORDS..Paginator.MAX_WORDS })
    }

    @Test fun `breaks fall before headings and never after them`() {
        val blocks = listOf(heading("One"), filler(1, 250), filler(2, 230), heading("Two"), filler(3, 240), filler(4, 260))
        val pages = Paginator.paginate(blocks)
        assertIntact(blocks, pages)
        assertEquals(listOf(blocks.take(3), blocks.drop(3)), pages.map { it.blocks })
    }

    @Test fun `heading is not stranded even when the page is overfull`() {
        val blocks = listOf(filler(1, 990), heading("Next"), filler(2, 990), heading("Last"), filler(3, 30))
        val pages = Paginator.paginate(blocks)
        assertIntact(blocks, pages)
        assertFalse(pages.any { it.blocks.last().isHeading })
    }

    @Test fun `no tiny last page`() {
        val blocks = (1..11).map { filler(it, 100) }
        assertTrue(Paginator.paginate(blocks).last().wordCount >= Paginator.MIN_WORDS)
    }

    @Test fun `a single oversized block is kept whole`() {
        val blocks = listOf(filler(1, 1500), filler(2, 300))
        assertIntact(blocks, Paginator.paginate(blocks))
    }

    @Test fun `slightly long page is preferred to a page of leftovers`() {
        val blocks = listOf(filler(1, 290), heading("Prayer"), filler(2, 970), filler(3, 53))
        assertEquals(listOf(blocks.take(1), blocks.drop(1)), Paginator.paginate(blocks).map { it.blocks })
    }
}
