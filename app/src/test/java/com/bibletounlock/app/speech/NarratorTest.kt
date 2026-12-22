package com.bibletounlock.app.speech

import com.bibletounlock.app.domain.Block
import com.bibletounlock.app.domain.BlockType
import com.bibletounlock.app.domain.Segment
import com.bibletounlock.app.reading.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeSpeech(var hasVoice: Boolean = true) : SpeechEngine {
    data class Spoken(val id: String, val text: String, val rate: Float)
    val spoken = mutableListOf<Spoken>()
    var silent = true
    var released = false
    var accepts = true
    lateinit var listener: SpeechEngine.Listener
    var connect: (() -> Unit)? = null
    var connectNow = true

    override fun prepare(listener: SpeechEngine.Listener, onReady: (Boolean) -> Unit) {
        this.listener = listener
        if (connectNow) onReady(hasVoice) else connect = { onReady(hasVoice) }
    }
    override fun speak(id: String, text: String, rate: Float): Boolean {
        if (!accepts) return false
        spoken += Spoken(id, text, rate)
        silent = false
        return true
    }
    override fun stop() { silent = true }
    override fun release() { released = true }

    val last get() = spoken.last()
    fun begin() = listener.onStart(last.id)
    fun word(offset: Int) = listener.onWord(last.id, offset)
    fun done() = listener.onDone(last.id)
}

class NarratorTest {
    private fun block(type: BlockType, text: String, indent: Int = 0, space: Boolean = false) =
        Block(type, indent, space, listOf(Segment(verse = 1, startsVerse = true, text = text, noteId = 3)))

    private val sentence = "In the beginning there were many words to be read aloud. "
    private val pages = listOf(
        Page(listOf(block(BlockType.HEADING, "A Heading"), block(BlockType.PARAGRAPH, sentence.repeat(8).trim())), 0),
        Page(listOf(block(BlockType.PARAGRAPH, sentence.repeat(8).trim())), 0),
    )
    private val script = NarrationScript(pages)
    private val engine = FakeSpeech()
    private var now = 0L
    private val heard = mutableListOf<Int>()
    private val narrator = Narrator(script, engine, { now }, 1f) { heard += it }
    private val status get() = narrator.state.value.status

    private fun startOnPage(page: Int, block: Int = 0) {
        narrator.start(BlockPosition(page, block))
        engine.begin()
    }

    /** Offset in the chapter at which the latest speech began. */
    private fun startOfLast(): Int {
        val chunk = script.chunks.first { script.text.substring(it).endsWith(engine.last.text) && it.last >= engine.last.text.length - 1 }
        return chunk.last + 1 - engine.last.text.length
    }

    @Test fun `chunks cover the whole chapter in order and stay short`() {
        val long = NarrationScript(listOf(Page(listOf(block(BlockType.PARAGRAPH, sentence.repeat(90).trim())), 0)))
        assertEquals(long.text, long.chunks.joinToString("") { long.text.substring(it) })
        assertTrue(long.chunks.all { it.last - it.first < 610 })
        assertTrue(long.chunks.all { long.text.substring(it).trimEnd().endsWith(".") })
        assertEquals(script.text, script.chunks.joinToString("") { script.text.substring(it) })
    }

    @Test fun `text without any break is still split`() {
        val text = "a".repeat(2000)
        val odd = NarrationScript(listOf(Page(listOf(block(BlockType.PARAGRAPH, text)), 0)))
        assertEquals(text, odd.chunks.joinToString("") { odd.text.substring(it) })
    }

    @Test fun `lines of a poetic sentence are spoken together`() {
        val poem = NarrationScript(listOf(Page(listOf(
            block(BlockType.POETRY, "The LORD is my shepherd;", 1), block(BlockType.POETRY, "I shall not want.", 2),
            block(BlockType.POETRY, "He makes me lie down", 1),
        ), 0)))
        assertEquals(listOf("The LORD is my shepherd; I shall not want. ", "He makes me lie down"), poem.chunks.map { poem.text.substring(it) })
        assertEquals(BlockPosition(0, 1), poem.blockAt(poem.text.indexOf("I shall")))
    }

    @Test fun `pause remembers the word and play continues there`() {
        startOnPage(0, 1)
        engine.word(sentence.indexOf("many"))
        narrator.pause()
        assertTrue(engine.silent)
        assertEquals(NarrationStatus.PAUSED, status)
        narrator.play()
        assertTrue(engine.last.text.startsWith("many words"))
    }

    @Test fun `skips move about ten seconds to a word start`() {
        startOnPage(0, 1)
        val from = script.text.indexOf("many", 200)
        engine.word(from - startOfLast())
        narrator.skip(10)
        val forward = startOfLast()
        assertTrue((forward - from).toString(), forward - from in 125..140)
        assertEquals(' ', script.text[forward - 1])
        engine.begin()
        narrator.skip(-10)
        assertTrue(from - startOfLast() in -5..15)
    }

    @Test fun `skip covers more text at higher speed`() {
        startOnPage(0, 1)
        narrator.setRate(2f)
        assertEquals(2f, engine.last.rate)
        val from = startOfLast()
        narrator.skip(10)
        assertTrue(startOfLast() - from in 265..280)
    }

    @Test fun `skip works while paused without starting speech`() {
        startOnPage(0, 1)
        narrator.pause()
        val count = engine.spoken.size
        narrator.skip(10)
        assertEquals(count, engine.spoken.size)
        assertEquals(NarrationStatus.PAUSED, status)
        narrator.play()
        assertTrue(startOfLast() > script.positionOf(BlockPosition(0, 1)) + 100)
    }

    @Test fun `skipping before the start or past the end is safe`() {
        startOnPage(0)
        narrator.skip(-10)
        assertEquals(0, startOfLast())
        repeat(20) { narrator.skip(10) }
        assertEquals(NarrationStatus.FINISHED, status)
        assertTrue(engine.silent)
        narrator.skip(-10)
        assertEquals(NarrationStatus.PAUSED, status)
        narrator.play()
        assertTrue(engine.last.text.length in 130..145)
    }

    @Test fun `position is estimated for voices that do not report words`() {
        startOnPage(0, 1)
        now += 10_000
        narrator.pause()
        narrator.play()
        assertTrue(startOfLast() - script.positionOf(BlockPosition(0, 1)) in 125..140)
    }

    @Test fun `skip distance follows the measured pace`() {
        startOnPage(0, 1)
        repeat(1) { now += (engine.last.text.length * 1000L) / 28; engine.done(); engine.begin() }
        val from = startOfLast()
        narrator.skip(10)
        assertTrue(startOfLast() - from in 200..212)
    }

    @Test fun `plays through, reports each page once and finishes`() {
        startOnPage(0)
        while (status == NarrationStatus.PLAYING) { engine.begin(); engine.done() }
        assertEquals(NarrationStatus.FINISHED, status)
        assertEquals(listOf(0, 1), heard)
        assertEquals(script.text, engine.spoken.joinToString("") { it.text })
        narrator.play()
        assertTrue(engine.last.text.startsWith("A Heading"))
    }

    @Test fun `starting on a later page does not count earlier ones`() {
        startOnPage(1)
        assertTrue(engine.last.text.startsWith("In the beginning"))
        assertEquals(BlockPosition(1, 0), narrator.state.value.at)
        narrator.close()
        startOnPage(0)
        narrator.close()
        startOnPage(1)
        assertEquals(emptyList<Int>(), heard)
    }

    @Test fun `late callbacks from stopped speech are ignored`() {
        startOnPage(0, 1)
        val old = engine.last.id
        narrator.pause()
        engine.listener.onDone(old)
        engine.listener.onError(old)
        assertEquals(NarrationStatus.PAUSED, status)
        narrator.play()
        engine.listener.onDone(old)
        assertEquals(2, engine.spoken.size)
    }

    @Test fun `closing while the voice connects stays silent`() {
        engine.connectNow = false
        narrator.start(BlockPosition(0, 0))
        assertEquals(NarrationStatus.PREPARING, status)
        narrator.close()
        engine.connect!!()
        assertTrue(engine.spoken.isEmpty())
        assertEquals(NarrationStatus.OFF, status)
        assertNull(narrator.state.value.at)
    }

    @Test fun `missing voice can be retried and errors keep the place`() {
        engine.hasVoice = false
        narrator.start(BlockPosition(0, 1))
        assertEquals(NarrationStatus.NO_VOICE, status)
        engine.hasVoice = true
        narrator.play()
        engine.begin()
        engine.word(sentence.indexOf("many"))
        engine.listener.onError(engine.last.id)
        assertEquals(NarrationStatus.FAILED, status)
        narrator.play()
        assertTrue(engine.last.text.startsWith("many"))
        engine.accepts = false
        narrator.setRate(1.5f)
        assertEquals(NarrationStatus.FAILED, status)
        assertFalse(!engine.silent)
    }

    @Test fun `a call pauses narration`() {
        startOnPage(0, 1)
        engine.listener.onInterrupted()
        assertEquals(NarrationStatus.PAUSED, status)
    }
}
