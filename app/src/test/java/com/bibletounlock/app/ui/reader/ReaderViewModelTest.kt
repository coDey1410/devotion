package com.bibletounlock.app.ui.reader

import androidx.lifecycle.SavedStateHandle
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.domain.Verification
import com.bibletounlock.app.domain.VerseRef
import com.bibletounlock.app.reading.ReadingMemory
import com.bibletounlock.app.reading.SelectedPassage
import com.bibletounlock.app.reading.TextPoint
import com.bibletounlock.app.reading.chapter
import com.bibletounlock.app.reading.filler
import com.bibletounlock.app.reading.psalm117
import com.bibletounlock.app.reading.psalm118
import com.bibletounlock.app.speech.FakeSpeech
import com.bibletounlock.app.speech.NarrationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelTest {
    /** Like Mark 9, some verse numbers are missing, so the count is lower than the last verse. */
    private val threePages = chapter("TST", 1, ((1..12) + (15..17)).map { filler(it, 100) })
    private val bible = FakeBible(listOf(psalm117, psalm118, threePages))
    private val reading = FakeReading()
    private val annotations = FakeAnnotations()
    private val settings = FakeSettings()
    private var bank = FakeBank()
    private val memory = ReadingMemory()
    private val speech = FakeSpeech()
    private var now = 1_000L

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun open(ref: ChapterRef = psalm117.ref, saved: SavedStateHandle = SavedStateHandle()) =
        ReaderViewModel(ref, bible, reading, annotations, settings, bank, saved, memory, speech) { now }.also { it.onResume() }

    private val ReaderViewModel.ready get() = ui.value as ReaderUi.Ready

    private fun ReaderViewModel.finishReading() {
        ready.pages.indices.forEach { onPageEnd(it) }
        repeat(20) { now += 60_000; onInteraction() }
        onTick()
    }

    private fun ReaderViewModel.passTakeaway() {
        choose(Verification.TAKEAWAY)
        onTakeawayChange("his faithfulness lasts for ever")
        submitTakeaway()
    }

    @Test fun `checks stay closed until the gate is met`() {
        val vm = open()
        vm.choose(Verification.TAKEAWAY)
        assertEquals(CheckState.Choosing(), vm.check.value)
        vm.finishReading()
        vm.choose(Verification.TAKEAWAY)
        assertEquals(CheckState.Takeaway(), vm.check.value)
    }

    @Test fun `right answer completes and credits once`() {
        val vm = open()
        vm.finishReading()
        vm.choose(Verification.KEY_PHRASE)
        val question = (vm.check.value as CheckState.Question).question
        vm.answer(question.correctIndex)
        vm.answer(question.correctIndex)
        assertEquals(CheckState.Done(Credit(600, CreditOutcome.GRANTED)), vm.check.value)
        assertEquals(listOf(Verification.KEY_PHRASE to null), reading.completions)
        assertEquals(1, bank.credits)
    }

    @Test fun `wrong answer offers a different question without penalty`() {
        val vm = open()
        vm.finishReading()
        vm.choose(Verification.KEY_PHRASE)
        val first = (vm.check.value as CheckState.Question).question
        vm.answer((first.correctIndex + 1) % 3)
        val second = vm.check.value as CheckState.Question
        assertTrue(second.afterMiss)
        assertFalse(first.answer == second.question.answer)
        assertTrue(vm.gate.value!!.isMet)
    }

    @Test fun `failed credit is retried without recording twice`() {
        val vm = open()
        vm.finishReading()
        bank.failNext = true
        vm.passTakeaway()
        assertEquals(CheckState.SaveFailed, vm.check.value)
        vm.retrySave()
        assertEquals(CheckState.Done(Credit(600, CreditOutcome.GRANTED)), vm.check.value)
        assertEquals(1, reading.completions.size)
    }

    @Test fun `failed record does not lose or repeat the credit`() {
        val vm = open()
        vm.finishReading()
        reading.failNext = true
        vm.passTakeaway()
        assertEquals(CheckState.SaveFailed, vm.check.value)
        assertEquals(600, bank.balanceSeconds.value)
        vm.retrySave()
        assertEquals(CheckState.Done(Credit(600, CreditOutcome.GRANTED)), vm.check.value)
        assertEquals(1, bank.credits)
        assertEquals(1, reading.completions.size)
    }

    @Test fun `zero credit is explained`() {
        open().run { finishReading(); passTakeaway() }
        val again = open()
        again.finishReading()
        again.passTakeaway()
        assertEquals(CheckState.Done(Credit(0, CreditOutcome.ALREADY_COUNTED)), again.check.value)

        bank = FakeBank(balance = 3600)
        val full = open()
        full.finishReading()
        full.passTakeaway()
        assertEquals(CheckState.Done(Credit(0, CreditOutcome.BANK_FULL)), full.check.value)

        bank = FakeBank(balance = 3500)
        val nearlyFull = open()
        nearlyFull.finishReading()
        nearlyFull.passTakeaway()
        assertEquals(CheckState.Done(Credit(100, CreditOutcome.FILLED_BANK)), nearlyFull.check.value)
    }

    @Test fun `process death keeps the session and a finished result`() {
        val saved = SavedStateHandle()
        val vm = open(saved = saved)
        vm.finishReading()
        vm.onPause()
        memory.forget(psalm117.ref)
        now = 5
        val restored = open(saved = saved)
        assertTrue(restored.gate.value!!.isMet)
        restored.passTakeaway()
        assertTrue(restored.check.value is CheckState.Done)
        assertEquals(restored.check.value, open(saved = saved).check.value)
    }

    @Test fun `resumes at the saved verse with earlier pages counted`() {
        val vm = open(threePages.ref)
        reading.lastVerse = vm.ready.pages[1].blocks[1].segments[0].verse
        val resumed = open(threePages.ref)
        assertEquals(StartPosition(1, 1), resumed.ready.start)
        assertEquals((1..resumed.ready.pages.lastIndex).toList(), resumed.gate.value!!.unreadPages)
    }

    @Test fun `a chapter read to its end starts over`() {
        reading.lastVerse = 17
        val vm = open(threePages.ref)
        assertEquals(StartPosition(), vm.ready.start)
        assertEquals(vm.ready.pages.indices.toList(), vm.gate.value!!.unreadPages)
    }

    @Test fun `a verse number above the verse count is not mistaken for the end`() {
        reading.lastVerse = 16
        assertTrue(open(threePages.ref).ready.start.page > 0)
    }

    @Test fun `opening from notes starts at the verse without counting skipped pages`() {
        memory.requestVerse(VerseRef("TST", 1, 17))
        val vm = open(threePages.ref)
        assertEquals(vm.ready.pages.lastIndex, vm.ready.start.page)
        assertEquals(vm.ready.pages.indices.toList(), vm.gate.value!!.unreadPages)
        vm.onPosition(vm.ready.pages.lastIndex, 17)
        vm.onPause()
        assertEquals(0, reading.lastVerse)
    }

    @Test fun `scrolling back up does not move the bookmark`() {
        val vm = open()
        vm.onPageEnd(0)
        vm.onPosition(0, 1)
        vm.onPause()
        assertEquals(2, reading.lastVerse)
    }

    @Test fun `verse edits survive a dismissed sheet and save`() {
        val vm = open()
        vm.openVerse(1)
        vm.setColor(HighlightColor.SKY)
        vm.setNote("All nations")
        vm.dismissSheet()
        assertTrue(vm.annotationsByVerse.value.isEmpty())
        vm.openVerse(1)
        assertEquals("All nations", vm.sheet.value!!.note)
        vm.saveVerse()
        assertEquals(HighlightColor.SKY, vm.annotationsByVerse.value[1]!!.color)
        assertEquals(null, vm.sheet.value)
    }

    @Test fun `listening to a whole chapter opens the checks without a touch`() {
        val vm = open(threePages.ref)
        vm.startListening()
        while (vm.narration.value.status == NarrationStatus.PLAYING) {
            speech.begin()
            // About 150 words a minute, with the reader's one-second tick.
            repeat(speech.last.text.length / 14 + 1) { now += 1_000; vm.onTick() }
            speech.done()
        }
        assertEquals(NarrationStatus.FINISHED, vm.narration.value.status)
        vm.onTick()
        assertTrue(vm.gate.value!!.isMet)
    }

    @Test fun `skipping through by ear does not beat the minimum time`() {
        val vm = open(threePages.ref)
        vm.startListening()
        while (vm.narration.value.status == NarrationStatus.PLAYING) vm.skipListening(10)
        vm.onTick()
        assertFalse(vm.gate.value!!.isMet)
        assertTrue(vm.gate.value!!.remainingSeconds > 0)
    }

    @Test fun `listening starts at the visible block and speed is remembered`() {
        val vm = open(threePages.ref)
        vm.onBlockVisible(1, 0)
        vm.startListening()
        assertEquals(1, vm.narration.value.at!!.page)
        vm.setSpeechRate(1.5f)
        assertEquals(1.5f, speech.last.rate)
        assertEquals(1.5f, settings.settings.value.speechRate)
        vm.stopListening()
        assertEquals(NarrationStatus.OFF, vm.narration.value.status)
        assertTrue(speech.silent)
    }

    @Test fun `reading a marked part aloud replaces the chapter and counts nothing as read`() {
        val vm = open()
        vm.startListening()
        speech.begin()
        val stale = speech.last.id
        vm.listenTo(0, SelectedPassage("nations", TextPoint(1, 25), TextPoint(1, 32), 1..1))
        assertEquals("nations", speech.last.text)
        speech.listener.onDone(stale)
        assertEquals(NarrationStatus.PLAYING, vm.narration.value.status)
        speech.begin()
        speech.done()
        assertEquals(NarrationStatus.FINISHED, vm.narration.value.status)
        assertEquals(listOf(0), vm.gate.value!!.unreadPages)
    }

    @Test fun `a question carries its verses and quiets the voice`() {
        val vm = open()
        vm.startListening()
        speech.begin()
        val topic = vm.topicFor(SelectedPassage("Hallelujah!", TextPoint(5, 0), TextPoint(5, 11), 2..2))!!
        assertEquals("PSA 117:2", topic.reference)
        assertTrue(topic.line.startsWith("For great is His loving devotion"))
        assertTrue(topic.chapter.contains("Praise the LORD"))
        assertEquals(NarrationStatus.PAUSED, vm.narration.value.status)
        assertEquals("PSA 117:1–2", vm.topicFor(SelectedPassage("x", TextPoint(1, 0), TextPoint(5, 1), 1..2))!!.reference)
        assertEquals("PSA 117", vm.topicFor(SelectedPassage("x", TextPoint(0, 0), TextPoint(0, 1), null))!!.reference)
    }

    @Test fun `text scale is kept in range`() {
        open().setTextScale(3f)
        assertEquals(1.6f, settings.settings.value.textScale)
    }

    @Test fun `footnote markers`() = assertEquals(listOf("a", "z", "aa", "ab"), listOf(0, 25, 26, 27).map(::footnoteMarker))
}
