package com.bibletounlock.app.reading

import com.bibletounlock.app.domain.ChapterContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VerificationFactoryTest {
    private val names = "Asa Boaz Caleb Dan Eli Gad Hur Ira Job Kish Levi Micah".split(' ')
    private val long = chapter("TST", 1, names.mapIndexed { i, name -> paragraph(i + 1 to "Then $name walked home with bread.") })

    private fun ChoiceQuestion.assertFair(source: ChapterContent) {
        val text = source.blocks.joinToString(" ") { it.plainText }
        assertEquals(3, options.distinct().size)
        assertTrue(answer in text)
        if (kind != QuestionKind.CAME_FIRST) options.filter { it != answer }.forEach { assertTrue(it, it !in text) }
    }

    @Test fun `key phrase works for a two-verse psalm`() {
        for (seed in 0L..50) VerificationFactory.keyPhrase(psalm117, listOf(psalm118), seed)!!.assertFair(psalm117)
    }

    @Test fun `recap works for a two-verse psalm`() {
        for (seed in 0L..50) VerificationFactory.recap(psalm117, listOf(psalm118), seed)!!.assertFair(psalm117)
    }

    @Test fun `same seed gives the same question`() {
        assertEquals(
            VerificationFactory.keyPhrase(psalm117, listOf(psalm118), 7),
            VerificationFactory.keyPhrase(psalm117, listOf(psalm118), 7),
        )
    }

    @Test fun `used answers are avoided`() {
        val first = VerificationFactory.keyPhrase(psalm117, listOf(psalm118), 3)!!
        val second = VerificationFactory.keyPhrase(psalm117, listOf(psalm118), 3, setOf(first.answer))!!
        assertNotEquals(first.answer, second.answer)
    }

    @Test fun `first line question is correct and needs no other chapter`() {
        val text = long.blocks.joinToString(" ") { it.plainText }
        for (seed in 0L..20 step 2) {
            val question = VerificationFactory.recap(long, emptyList(), seed)!!
            assertEquals(QuestionKind.CAME_FIRST, question.kind)
            assertEquals(question.answer, question.options.minBy { text.indexOf(it) })
        }
    }

    @Test fun `repeated refrains are never used for order`() {
        val refrain = names.flatMapIndexed { i, name ->
            listOf(poetry(i + 1, "Then $name walked home with bread.", true), poetry(i + 1, "His loving devotion endures forever."))
        }
        for (seed in 0L..40 step 2) {
            val question = VerificationFactory.recap(chapter("PSA", 136, refrain), emptyList(), seed)!!
            assertTrue(question.options.none { "devotion" in it })
        }
    }

    @Test fun `no question without usable decoys`() {
        assertNull(VerificationFactory.keyPhrase(psalm117, emptyList(), 1))
        assertNull(VerificationFactory.keyPhrase(psalm117, listOf(psalm117), 1))
    }

    @Test fun `numbers are not split at the comma`() {
        val source = chapter("TST", 2, listOf(paragraph(1 to "About 3,000 men went up there.")))
        assertEquals("About 3,000 men went up there", VerificationFactory.keyPhrase(source, listOf(psalm118), 1)?.answer)
    }

    @Test fun `takeaway needs five words that are not all repeats`() {
        assertEquals(TakeawayCheck.TOO_SHORT, VerificationFactory.checkTakeaway("God is good, always!"))
        assertEquals(TakeawayCheck.REPETITIVE, VerificationFactory.checkTakeaway("good Good good good good good"))
        assertEquals(TakeawayCheck.OK, VerificationFactory.checkTakeaway("The seed needs good soil"))
        assertEquals(TakeawayCheck.OK, VerificationFactory.checkTakeaway("परमेश्वर का प्रेम सदा बना रहता है"))
        assertEquals(TakeawayCheck.TOO_SHORT, VerificationFactory.checkTakeaway(". . . . . ."))
    }

    @Test fun `spacing between runs`() {
        assertEquals("He said, “Listen!” they came.", joinRuns(listOf("He said,", "“Listen!”", "they came", ".")))
        assertEquals("Praise the LORD, all you nations! Extol Him, all you peoples!", psalm117.verseText(1))
    }
}
