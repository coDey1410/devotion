package com.bibletounlock.app.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bibletounlock.app.explain.ApiKeyStore
import com.bibletounlock.app.explain.ChatMessage
import com.bibletounlock.app.explain.ExplainException
import com.bibletounlock.app.explain.ExplainProblem
import com.bibletounlock.app.explain.ExplainPrompt
import com.bibletounlock.app.explain.ExplainRequest
import com.bibletounlock.app.explain.Explainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the reader wants explained. [chapter] and [line] are context for the chatbot. */
data class ExplainTopic(val reference: String, val text: String, val line: String, val chapter: String)

data class ExplainState(
    val topic: ExplainTopic,
    /** Without the opening question, which the sheet shows as the quoted passage. */
    val messages: List<ChatMessage> = emptyList(),
    /** The answer being written, or null when none is. */
    val writing: String? = null,
    val problem: ExplainProblem? = null,
    val detail: String? = null,
)

/** One conversation about one passage. It is kept until another passage is opened or the chapter is closed. */
class ExplainViewModel(private val explainer: Explainer, private val keys: ApiKeyStore) : ViewModel() {
    private val _state = MutableStateFlow<ExplainState?>(null)
    val state: StateFlow<ExplainState?> = _state.asStateFlow()

    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open.asStateFlow()

    private var request: Job? = null

    fun open(topic: ExplainTopic) {
        _open.value = true
        if (_state.value?.topic != topic) {
            _state.value = ExplainState(topic)
            answer()
        } else if (_state.value?.problem != null) {
            answer()
        }
    }

    /** An answer already on its way still arrives, and is there when the same passage is opened again. */
    fun close() { _open.value = false }

    fun ask(question: String) {
        val text = question.trim().take(MAX_QUESTION)
        val current = _state.value ?: return
        if (text.isEmpty() || current.writing != null) return
        _state.value = current.copy(messages = current.messages + ChatMessage(fromReader = true, text))
        answer()
    }

    fun retry() { if (_state.value?.problem != null) answer() }

    fun saveKey(input: String): Boolean {
        val key = ApiKeyStore.clean(input) ?: return false
        viewModelScope.launch {
            try {
                keys.save(key)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it?.copy(problem = ExplainProblem.FAILED) }
                return@launch
            }
            retry()
        }
        return true
    }

    private fun answer() {
        val current = _state.value ?: return
        request?.cancel()
        _state.value = current.copy(writing = "", problem = null, detail = null)
        request = viewModelScope.launch {
            val text = StringBuilder()
            try {
                explainer.answer(current.toRequest()).collect { piece ->
                    text.append(piece)
                    _state.update { it?.copy(writing = text.toString()) }
                }
                if (text.isBlank()) throw ExplainException(ExplainProblem.FAILED)
                _state.update { it?.copy(messages = it.messages + ChatMessage(false, text.toString().trim()), writing = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Half an explanation can mislead, so it is replaced by the reason and a way to try again.
                val known = e as? ExplainException
                _state.update {
                    it?.copy(writing = null, problem = known?.problem ?: ExplainProblem.FAILED, detail = known?.detail)
                }
            }
        }
    }

    private fun ExplainState.toRequest() = ExplainRequest(
        instructions = ExplainPrompt.instructions,
        chapter = topic.chapter,
        messages = listOf(ChatMessage(true, ExplainPrompt.firstQuestion(topic.reference, topic.text, topic.line))) + messages,
    )

    companion object { const val MAX_QUESTION = 500 }
}
