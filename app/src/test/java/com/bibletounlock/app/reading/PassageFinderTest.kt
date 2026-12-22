package com.bibletounlock.app.reading

import androidx.compose.ui.graphics.Color
import com.bibletounlock.app.domain.Block
import com.bibletounlock.app.domain.BlockType
import com.bibletounlock.app.domain.Segment
import com.bibletounlock.app.speech.NarrationScript
import com.bibletounlock.app.ui.reader.scriptureText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PassageFinderTest {
    private val blocks = listOf(
        heading("The Good Shepherd"),
        Block(
            BlockType.PARAGRAPH, 0, false,
            listOf(
                Segment(1, true, "The LORD is my shepherd;", noteId = 7),
                Segment(1, false, "I shall not want."),
                Segment(2, true, "“He leads me", wordsOfJesus = true),
                Segment(2, false, ", and the LORD restores me.”"),
            ),
        ),
        poetry(3, "Surely goodness", starts = true),
        poetry(3, "will follow me", indent = 2),
    )
    private val markers = mapOf(7 to "a")
    private val finder = PassageFinder(blocks, markers)
    private val drawn = blocks.map { scriptureText(it, emptyMap(), markers, Color.Black, Color.Black, Color.Black).text }

    private fun find(selected: String, near: Pair<Int, Int> = 0 to 0) =
        finder.find(selected) { block, at -> Math.abs(block - near.first) * 1000f + Math.abs(at - near.second) }

    @Test fun `display matches what is drawn, character for character`() =
        assertEquals(drawn, blocks.map { block -> PassageFinder.display(block, markers).joinToString("") { it.text } })

    @Test fun `verse numbers and footnote letters are left out`() {
        val found = find(drawn[1])!!
        assertEquals("The LORD is my shepherd; I shall not want. “He leads me, and the LORD restores me.”", found.text)
        assertEquals(blocks[1].plainText, found.text)
        assertEquals(1..2, found.verses)
    }

    @Test fun `every word on screen is found again`() = drawn.forEachIndexed { block, text ->
        Regex("[A-Za-z]{2,}").findAll(text).forEach { word ->
            // A footnote letter sits right after its word on screen, without a space.
            val found = find(word.value, block to word.range.first)!!
            assertEquals(word.value, found.text)
            assertEquals(block, found.start.block)
        }
    }

    @Test fun `a repeated word is the one that was touched`() {
        assertEquals(1..1, find("LORD", 1 to drawn[1].indexOf("LORD"))!!.verses)
        val second = find("LORD", 1 to drawn[1].lastIndexOf("LORD"))!!
        assertEquals(2..2, second.verses)
        assertEquals(blocks[1].plainText.lastIndexOf("LORD"), second.start.offset)
    }

    @Test fun `a selection may cross lines, however they are joined`() {
        listOf("goodnesswill follow", "goodness\nwill follow").forEach {
            val found = find(it)!!
            assertEquals("goodness\nwill follow", found.text)
            assertEquals(3..3, found.verses)
        }
    }

    @Test fun `marking only a verse number means the verse`() {
        val found = find("2\u202F", 1 to drawn[1].indexOf("2"))!!
        assertEquals("“He leads me, and the LORD restores me.”", found.text)
    }

    @Test fun `headings have no verse and unknown text is not found`() {
        assertNull(find("Good Shepherd")!!.verses)
        assertNull(find("not in this chapter"))
        assertNull(find(" "))
    }

    @Test fun `only the marked part is read aloud`() {
        val found = find(drawn[1].substring(drawn[1].indexOf("restores")) + drawn[2].substring(0, 8))!!
        val script = NarrationScript(listOf(Page(emptyList(), 0), Page(blocks, 0)), NarrationScript.Excerpt(1, found.start, found.end))
        assertEquals("restores me.” Surely", script.text)
        assertEquals(1, script.blockAt(0)!!.page)
    }
}
