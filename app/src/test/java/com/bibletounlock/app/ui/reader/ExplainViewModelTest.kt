package com.bibletounlock.app.ui.reader

import com.bibletounlock.app.explain.ChatMessage
import com.bibletounlock.app.explain.ExplainException
import com.bibletounlock.app.explain.ExplainProblem
import com.bibletounlock.app.explain.ExplainPrompt
import com.bibletounlock.app.explain.ExplainRequest
import com.bibletounlock.app.explain.Explainer
import com.bibletounlock.app.explain.FakeKeys
import com.bibletounlock.app.reading.psalm117
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExplainViewModelTest {
    private val requests = mutableListOf<ExplainRequest>()
    private val keys = FakeKeys()
    /** Text pieces; an empty one ends the answer. */
    private var pieces = Channel<String>(Channel.UNLIMITED)
    private var fail: ExplainProblem? = null
    private val explainer = Explainer { request ->
        flow {
            if (keys.key == null) throw ExplainException(ExplainProblem.NO_KEY)
            requests += request
            fail?.let { throw ExplainException(it) }
            for (piece in pieces) if (piece.isEmpty()) break else emit(piece)
        }
    }
    private val topic = ExplainTopic("Psalm 117:2", "loving devotion", "For great is His loving devotion", "<chapter/>")

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun answer(vararg text: String) { text.forEach { pieces.trySend(it) }; pieces.trySend("") }

    @Test fun `explains at once, shows the answer growing, then takes follow-ups`() {
        val vm = ExplainViewModel(explainer, keys)
        vm.open(topic)
        assertEquals("", vm.state.value!!.writing)
        pieces.trySend("Faithful ")
        assertEquals("Faithful ", vm.state.value!!.writing)
        vm.ask("too early")
        answer("love.")
        assertEquals(listOf(ChatMessage(false, "Faithful love.")), vm.state.value!!.messages)
        assertNull(vm.state.value!!.writing)
        vm.ask("  Whose love? ")
        answer("God's.")
        assertEquals(listOf("Faithful love.", "Whose love?", "God's."), vm.state.value!!.messages.map { it.text })
        val sent = requests.last().messages
        assertEquals(3, requests.last().messages.size)
        assertTrue(sent.first().text.contains("<marked reference=\"Psalm 117:2\">loving devotion</marked>"))
        assertEquals(requests.first().messages.first(), sent.first())
        assertEquals(2, requests.size)
    }

    @Test fun `it is available only with a key that works`() = runBlocking {
        val vm = ExplainViewModel(explainer, keys)
        val seen = mutableListOf<Boolean>()
        val watch = launch(Dispatchers.Unconfined) { vm.available.collect { seen += it } }
        keys.markRejected()
        keys.save("another")
        keys.clear()
        watch.cancel()
        assertEquals(listOf(true, false, true, false), seen.dropWhile { !it })
    }

    @Test fun `about a whole chapter nothing is sent until the reader asks`() {
        val vm = ExplainViewModel(explainer, keys)
        vm.open(ExplainTopic("Psalm 117", "", "", "<chapter/>"))
        assertTrue(requests.isEmpty())
        assertNull(vm.state.value!!.writing)
        answer("Praise.")
        vm.ask("What is this chapter about?")
        assertEquals(listOf(ChatMessage(true, "What is this chapter about?")), requests.single().messages)
        assertEquals("Praise.", vm.state.value!!.messages.last().text)
    }

    @Test fun `half an answer is dropped on failure and retry asks the same question`() {
        val vm = ExplainViewModel(explainer, keys)
        fail = ExplainProblem.OFFLINE
        vm.open(topic)
        assertEquals(ExplainProblem.OFFLINE, vm.state.value!!.problem)
        assertTrue(vm.state.value!!.messages.isEmpty())
        fail = null
        answer("Fine.")
        vm.retry()
        assertEquals("Fine.", vm.state.value!!.messages.single().text)
        assertEquals(requests[0], requests[1])
    }

    @Test fun `the same passage keeps its conversation and a new one starts fresh`() {
        val vm = ExplainViewModel(explainer, keys)
        vm.open(topic)
        vm.close()
        assertFalse(vm.open.value)
        answer("Arrived while closed.")
        vm.open(topic)
        assertEquals(1, requests.size)
        assertEquals("Arrived while closed.", vm.state.value!!.messages.single().text)
        vm.open(topic.copy(text = "Hallelujah"))
        assertTrue(vm.state.value!!.messages.isEmpty())
        // An abandoned answer must not land in the next conversation.
        vm.open(topic.copy(text = "nations"))
        answer("Peoples.")
        assertEquals("Peoples.", vm.state.value!!.messages.single().text)
    }

    @Test fun `an empty answer is a problem, not a blank bubble`() {
        val vm = ExplainViewModel(explainer, keys)
        answer()
        vm.open(topic)
        assertEquals(ExplainProblem.FAILED, vm.state.value!!.problem)
    }

    @Test fun `the chapter is sent with verse numbers and headings`() {
        val text = ExplainPrompt.chapter("Psalm 117", psalm117)
        assertTrue(text.contains("[Heading: Extol Him, All You Peoples]"))
        assertTrue(text.contains("[2] For great is His loving devotion toward us,\nand the faithfulness"))
    }
}
