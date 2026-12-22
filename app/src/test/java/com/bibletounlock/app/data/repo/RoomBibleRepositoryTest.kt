package com.bibletounlock.app.data.repo

import com.bibletounlock.app.data.bible.BlockEntity
import com.bibletounlock.app.data.bible.FootnoteEntity
import com.bibletounlock.app.domain.BlockType
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Footnote
import com.bibletounlock.app.domain.Segment
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomBibleRepositoryTest {
    private val repo = RoomBibleRepository(FakeBibleDao())

    @Test fun `decodes the compact segments`() = runTest {
        val json = """[{"v":3,"s":true,"t":"“Follow Me,” ","j":true},{"v":3,"t":"He said.","n":0}]"""
        val content = RoomBibleRepository(
            FakeBibleDao(
                listOf(
                    BlockEntity("MRK", 1, 0, "HEADING", 0, false, """[{"t":"The Mission"}]"""),
                    BlockEntity("MRK", 1, 1, "POETRY", 2, true, json),
                ),
                listOf(FootnoteEntity("MRK", 1, 0, 3, "Or something")),
            ),
        ).chapter(ChapterRef("MRK", 1))!!
        assertEquals("Mark", content.bookName)
        assertEquals(listOf(Segment(text = "The Mission")), content.blocks[0].segments)
        with(content.blocks[1]) {
            assertEquals(BlockType.POETRY, type)
            assertEquals(2, indent)
            assertTrue(spaceBefore)
            assertEquals(Segment(3, true, "“Follow Me,” ", true), segments[0])
            assertEquals(Segment(3, false, "He said.", false, 0), segments[1])
        }
        assertEquals(listOf(Footnote(0, 3, "Or something")), content.footnotes)
    }

    @Test fun `next crosses books and stops at the end`() = runTest {
        assertEquals(ChapterRef("MRK", 2), repo.next(ChapterRef("MRK", 1)))
        assertEquals(ChapterRef("JHN", 1), repo.next(ChapterRef("MRK", 16)))
        assertNull(repo.next(ChapterRef("REV", 22)))
        assertNull(repo.next(ChapterRef("XXX", 1)))
        assertNull(repo.chapter(ChapterRef("MRK", 17)))
    }

    @Test fun `labels`() = runTest {
        assertEquals("Mark 4", repo.label("MRK", 4))
        assertEquals("Mark 4:9", repo.label("MRK", 4, 9))
        assertEquals("Psalm 23", repo.label("PSA", 23))
    }

    @Test fun `daily verse is stable for a date and changes the next day`() = runTest {
        val verse = repo.dailyVerse("2026-12-22")
        assertEquals(verse, repo.dailyVerse("2026-12-22"))
        assertNotEquals(verse.ref, repo.dailyVerse("2026-12-23").ref)
        assertEquals("text of ${verse.ref.bookId} ${verse.ref.chapter}:${verse.ref.verse}", verse.text)
        repo.dailyVerse("1969-12-31") // a clock set before 1970 must not crash
    }
}
