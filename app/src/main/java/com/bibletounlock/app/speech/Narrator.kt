package com.bibletounlock.app.speech

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class NarrationStatus { OFF, PREPARING, PLAYING, PAUSED, FINISHED, NO_VOICE, FAILED }

data class NarrationState(
    val status: NarrationStatus = NarrationStatus.OFF,
    /** Block being spoken, or null when off. */
    val at: BlockPosition? = null,
    val rate: Float = 1f,
)

/**
 * Play, pause, skip and speed on top of an engine that can only "speak this text". Pausing stops the voice and remembers
 * the word; skipping restarts it at a word about the right distance away. Distance comes from the voice's own measured
 * pace, since engines do not report time. Main thread only.
 */
class Narrator(
    private val script: NarrationScript,
    private val engine: SpeechEngine,
    private val now: () -> Long,
    rate: Float,
    /** Called when speech has moved on past the end of a page. */
    private val onPageHeard: (Int) -> Unit,
) : SpeechEngine.Listener {
    private val _state = MutableStateFlow(NarrationState(rate = rate))
    val state: StateFlow<NarrationState> = _state.asStateFlow()

    /** Last position known for certain, and when the voice was there. */
    private var position = 0
    private var positionAt: Long? = null
    private var chunk = 0
    private var spokenFrom = 0
    private var chunkStartedAt: Long? = null
    private var reportsWords = false

    /** Makes callbacks from speech we already stopped recognisable. */
    private var utterance = 0
    private val voiceId = instances++
    private var charsPerSecond = DEFAULT_CHARS_PER_SECOND

    private val status get() = _state.value.status
    private val rate get() = _state.value.rate

    fun start(from: BlockPosition) {
        if (script.text.isEmpty()) return
        moveTo(script.positionOf(from))
        prepareAndPlay()
    }

    fun play() {
        when (status) {
            NarrationStatus.PAUSED, NarrationStatus.FAILED -> speak()
            NarrationStatus.FINISHED -> { moveTo(0); speak() }
            NarrationStatus.NO_VOICE -> prepareAndPlay()
            NarrationStatus.OFF, NarrationStatus.PREPARING, NarrationStatus.PLAYING -> Unit
        }
    }

    fun pause() {
        when (status) {
            NarrationStatus.PLAYING -> {
                moveTo(script.wordStart(estimatedPosition()))
                silence()
                set(NarrationStatus.PAUSED)
            }
            // The voice may still connect; it must not start talking then.
            NarrationStatus.PREPARING -> set(NarrationStatus.PAUSED)
            else -> Unit
        }
    }

    /** Skips by listening time at the current speed; negative goes back. */
    fun skip(seconds: Int) {
        if (status != NarrationStatus.PLAYING && status != NarrationStatus.PAUSED && status != NarrationStatus.FINISHED) return
        val from = if (status == NarrationStatus.PLAYING) estimatedPosition() else position
        val target = from + (seconds * charsPerSecond * rate).toInt()
        if (target >= script.text.length) {
            finish()
            return
        }
        val playing = status == NarrationStatus.PLAYING
        moveTo(script.wordStart(target))
        if (playing) speak() else set(NarrationStatus.PAUSED)
    }

    fun setRate(rate: Float) {
        if (rate == this.rate) return
        val resumeAt = if (status == NarrationStatus.PLAYING) script.wordStart(estimatedPosition()) else position
        _state.value = _state.value.copy(rate = rate)
        if (status == NarrationStatus.PLAYING) {
            moveTo(resumeAt)
            speak()
        }
    }

    fun close() {
        silence()
        _state.value = NarrationState(rate = rate)
    }

    private fun prepareAndPlay() {
        silence()
        set(NarrationStatus.PREPARING)
        engine.prepare(this) { ready ->
            if (!ready) {
                if (status != NarrationStatus.OFF) set(NarrationStatus.NO_VOICE)
            } else if (status == NarrationStatus.PREPARING) {
                speak()
            }
        }
    }

    private fun speak() {
        chunk = script.chunkIndexAt(position)
        spokenFrom = position
        chunkStartedAt = null
        positionAt = null
        reportsWords = false
        val text = script.text.substring(position, script.chunks[chunk].last + 1)
        set(NarrationStatus.PLAYING)
        if (!engine.speak(idOf(++utterance), text, rate)) {
            silence()
            set(NarrationStatus.FAILED)
        }
    }

    private fun silence() {
        utterance++
        engine.stop()
    }

    private fun finish() {
        silence()
        moveTo(script.text.length)
        set(NarrationStatus.FINISHED)
        script.blockAt(position)?.let { onPageHeard(it.page) }
    }

    /** Voices that report words are exact to the word; for the others the time since the start has to do. */
    private fun estimatedPosition(): Int {
        val since = positionAt ?: return position
        if (reportsWords) return position
        val moved = ((now() - since) / 1000f * charsPerSecond * rate).toInt()
        return (position + moved).coerceAtMost(script.chunks[chunk].last)
    }

    private fun moveTo(target: Int) {
        val pageBefore = script.blockAt(position)?.page
        position = target
        val at = script.blockAt(target)
        val wasOn = _state.value.at
        _state.value = _state.value.copy(at = at)
        // Only onwards from a page that was being spoken: starting on page 3 does not count pages 1 and 2 as heard.
        if (wasOn != null && at != null && pageBefore != null) (pageBefore until at.page).forEach(onPageHeard)
    }

    private fun set(status: NarrationStatus) { _state.value = _state.value.copy(status = status) }

    private fun isCurrent(id: String) = status == NarrationStatus.PLAYING && id == idOf(utterance)

    /** Unique across narrators, because they take turns on one engine and its callbacks can arrive late. */
    private fun idOf(utterance: Int) = "$voiceId/$utterance"

    override fun onStart(id: String) {
        if (!isCurrent(id)) return
        chunkStartedAt = now()
        positionAt = now()
    }

    override fun onWord(id: String, offset: Int) {
        if (!isCurrent(id)) return
        reportsWords = true
        positionAt = now()
        moveTo((spokenFrom + offset).coerceIn(spokenFrom, script.chunks[chunk].last))
    }

    override fun onDone(id: String) {
        if (!isCurrent(id)) return
        measurePace()
        if (chunk == script.chunks.lastIndex) {
            finish()
        } else {
            moveTo(script.chunks[chunk + 1].first)
            speak()
        }
    }

    override fun onError(id: String) {
        if (!isCurrent(id)) return
        moveTo(script.wordStart(estimatedPosition()))
        silence()
        set(NarrationStatus.FAILED)
    }

    override fun onInterrupted() = pause()

    private fun measurePace() {
        val started = chunkStartedAt ?: return
        val chars = script.chunks[chunk].last + 1 - spokenFrom
        val seconds = (now() - started) / 1000f
        if (chars < MIN_MEASURED_CHARS || seconds <= 0f) return
        val measured = (chars / seconds / rate).coerceIn(MIN_CHARS_PER_SECOND, MAX_CHARS_PER_SECOND)
        charsPerSecond += (measured - charsPerSecond) * 0.5f
    }

    companion object {
        private var instances = 0
        const val SKIP_SECONDS = 10
        val RATES = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        /** About 150 words a minute. */
        internal const val DEFAULT_CHARS_PER_SECOND = 14f
        private const val MIN_CHARS_PER_SECOND = 6f
        private const val MAX_CHARS_PER_SECOND = 30f
        private const val MIN_MEASURED_CHARS = 40
    }
}
