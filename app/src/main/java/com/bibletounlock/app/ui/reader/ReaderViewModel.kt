package com.bibletounlock.app.ui.reader

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bibletounlock.app.domain.Annotation
import com.bibletounlock.app.domain.AnnotationRepository
import com.bibletounlock.app.domain.BibleRepository
import com.bibletounlock.app.domain.ChapterContent
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.domain.MinuteBank
import com.bibletounlock.app.domain.ReadingRepository
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.Verification
import com.bibletounlock.app.domain.VerseRef
import com.bibletounlock.app.explain.ExplainPrompt
import com.bibletounlock.app.reading.Page
import com.bibletounlock.app.reading.Paginator
import com.bibletounlock.app.reading.ReadingGate
import com.bibletounlock.app.reading.ReadingMemory
import com.bibletounlock.app.reading.ReadingSession
import com.bibletounlock.app.reading.SelectedPassage
import com.bibletounlock.app.reading.TakeawayCheck
import com.bibletounlock.app.reading.VerificationFactory
import com.bibletounlock.app.reading.lastVerse
import com.bibletounlock.app.reading.verseText
import com.bibletounlock.app.reading.verses
import com.bibletounlock.app.speech.BlockPosition
import com.bibletounlock.app.speech.NarrationScript
import com.bibletounlock.app.speech.NarrationState
import com.bibletounlock.app.speech.NarrationStatus
import com.bibletounlock.app.speech.Narrator
import com.bibletounlock.app.speech.SpeechEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [monotonicNow] must never jump, unlike wall-clock time; the app passes SystemClock.elapsedRealtime. */
class ReaderViewModel(
    private val ref: ChapterRef,
    private val bible: BibleRepository,
    private val reading: ReadingRepository,
    private val annotations: AnnotationRepository,
    private val settings: SettingsRepository,
    bank: MinuteBank,
    private val saved: SavedStateHandle,
    private val memory: ReadingMemory,
    private val speech: SpeechEngine,
    private val monotonicNow: () -> Long,
) : ViewModel() {

    private val _ui = MutableStateFlow<ReaderUi>(ReaderUi.Loading)
    val ui: StateFlow<ReaderUi> = _ui.asStateFlow()

    private val _gate = MutableStateFlow<ReadingGate?>(null)
    val gate: StateFlow<ReadingGate?> = _gate.asStateFlow()

    private val _check = MutableStateFlow<CheckState>(CheckState.Choosing())
    val check: StateFlow<CheckState> = _check.asStateFlow()

    private val _sheet = MutableStateFlow<VerseSheetState?>(null)
    val sheet: StateFlow<VerseSheetState?> = _sheet.asStateFlow()

    private val _narration = MutableStateFlow(NarrationState())
    val narration: StateFlow<NarrationState> = _narration.asStateFlow()

    val prefs: StateFlow<ReaderPrefs?> = settings.settings
        .map { ReaderPrefs(it.textScale, it.familiarity) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val annotationsByVerse: StateFlow<Map<Int, Annotation>> = annotations.forChapter(ref)
        .map { list -> list.associateBy { it.ref.verse } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val introDismissed: StateFlow<Boolean> = saved.getStateFlow(INTRO_DISMISSED, false)
    val takeaway: StateFlow<String> = saved.getStateFlow(TAKEAWAY, "")

    private val completion = ChapterCompletion(
        reading, bank, settings,
        recorded = saved[RECORDED] ?: false,
        credit = saved.get<Long>(CREDIT_SECONDS)?.let { Credit(it, CreditOutcome.valueOf(saved[CREDIT_OUTCOME]!!)) },
    )
    private val seed: Long = saved[SEED] ?: monotonicNow().also { saved[SEED] = it }
    private var attempt = 0
    private val usedAnswers = mutableSetOf<String>()
    private var decoySources: List<ChapterContent> = emptyList()
    private var submission: Submission? = null

    private var session: ReadingSession? = null
    private var resumed = false
    private var position: Int? = null
    private var savedPosition: Int? = null
    private var narrator: Narrator? = null
    private var narratorWatch: Job? = null
    private var visible = BlockPosition(0, 0)
    private val drafts = mutableMapOf<Int, VerseSheetState>()

    init { load() }

    fun load() {
        _ui.value = ReaderUi.Loading
        viewModelScope.launch {
            _ui.value = try {
                bible.chapter(ref)?.let { prepare(it) } ?: ReaderUi.Unavailable
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ReaderUi.Unavailable
            }
        }
    }

    private suspend fun prepare(content: ChapterContent): ReaderUi {
        val pages = Paginator.paginate(content.blocks)
        if (pages.isEmpty()) return ReaderUi.Unavailable
        settings.settings.first()
        val savedVerse = reading.lastReadVerse(ref)
        val nextRef = bible.next(ref)
        val book = bible.books().find { it.id == ref.bookId }
        val title = bible.label(ref.bookId, ref.chapter)
        val next = nextRef?.let { NextChapter(it, bible.label(it.bookId, it.chapter)) }
        decoySources = loadDecoys(nextRef)

        val restored = restoredSnapshot() ?: memory.recall(ref)
        val requested = memory.takeRequestedVerse(ref)
        val resumeVerse = when {
            requested != null -> requested
            // Read to the end in an earlier visit: this is a fresh reading.
            savedVerse >= content.lastVerse && restored?.finishedPages?.size != pages.size -> 0
            else -> savedVerse
        }
        var start = positionOf(resumeVerse, pages)
        if (requested == null && restored != null) {
            val firstUnread = pages.indices.firstOrNull { it !in restored.finishedPages }
            if (firstUnread != null && firstUnread < start.page) start = StartPosition(firstUnread)
        }
        // A position is only ever saved once all earlier pages were finished, so resuming there counts them as read.
        val snapshot = restored
            ?: ReadingSession.Snapshot(finishedPages = if (requested == null) (0 until start.page).toSet() else emptySet())
        val newSession = ReadingSession(pages.size, content.wordCount, snapshot)
        if (resumed) newSession.resume(monotonicNow())
        session = newSession
        refreshGate()
        completion.credit?.takeIf { completion.recorded }?.let { _check.value = CheckState.Done(it) }

        return ReaderUi.Ready(
            title, content, pages, start,
            book?.let { BookIntro(it.introWho, it.introWhat, it.introWhy) }?.takeIf { it.who.isNotBlank() },
            next,
        )
    }

    /** The two chapters ahead, which the reader has usually not just read; the opening of the Bible at the end. */
    private suspend fun loadDecoys(next: ChapterRef?): List<ChapterContent> {
        val refs = if (next != null) {
            listOfNotNull(next, bible.next(next))
        } else {
            bible.books().take(1).flatMap { listOf(ChapterRef(it.id, 1), ChapterRef(it.id, 2)) }
        }
        return refs.filter { it != ref }.mapNotNull { bible.chapter(it) }
    }

    private fun positionOf(verse: Int, pages: List<Page>): StartPosition {
        if (verse <= 1) return StartPosition()
        pages.forEachIndexed { page, content ->
            val block = content.blocks.indexOfFirst { verse in it.verses }
            if (block >= 0) return StartPosition(page, block)
        }
        return StartPosition()
    }

    // Reading time

    fun onResume() {
        resumed = true
        session?.resume(monotonicNow())
        refreshGate()
    }

    fun onPause() {
        resumed = false
        val session = session ?: return
        session.pause(monotonicNow())
        persistSession(session)
        flushPosition()
    }

    fun onInteraction() { session?.interact(monotonicNow()) }

    fun onTick() {
        // Listening is reading: without this, two minutes without a touch would stop the count.
        if (narration.value.status == NarrationStatus.PLAYING) onInteraction()
        refreshGate()
    }

    // Read aloud

    /** The topmost block on screen, where reading aloud begins. */
    fun onBlockVisible(page: Int, block: Int) { visible = BlockPosition(page, block) }

    fun startListening() {
        val pages = (_ui.value as? ReaderUi.Ready)?.pages ?: return
        if (narration.value.status == NarrationStatus.OFF) narrate(NarrationScript(pages), visible, ::onPageEnd)
    }

    /** Reads only the marked text. Hearing an excerpt does not count its section as read. */
    fun listenTo(page: Int, passage: SelectedPassage) {
        val pages = (_ui.value as? ReaderUi.Ready)?.pages ?: return
        val script = NarrationScript(pages, NarrationScript.Excerpt(page, passage.start, passage.end))
        narrate(script, BlockPosition(page, passage.start.block)) {}
    }

    private fun narrate(script: NarrationScript, from: BlockPosition, onPageHeard: (Int) -> Unit) {
        onInteraction()
        narratorWatch?.cancel()
        narratorWatch = viewModelScope.launch {
            val rate = settings.settings.first().speechRate
            narrator?.close()
            val created = Narrator(script, speech, monotonicNow, rate, onPageHeard)
            narrator = created
            created.start(from)
            created.state.collect { _narration.value = it }
        }
    }

    fun resumeListening() { onInteraction(); narrator?.play() }
    fun pauseListening() { narrator?.pause() }
    fun skipListening(seconds: Int) { onInteraction(); narrator?.skip(seconds) }
    fun stopListening() { narrator?.close() }

    fun setSpeechRate(rate: Float) {
        onInteraction()
        narrator?.setRate(rate)
        launchDurably { settings.update { it.copy(speechRate = rate) } }
    }

    override fun onCleared() {
        narrator?.close()
        speech.release()
    }

    // Asking the chatbot

    /** Context for a question about marked text. Reading aloud pauses, so that it does not talk over the answer. */
    fun topicFor(passage: SelectedPassage): ExplainTopic? = topic(passage.text, passage.verses)

    fun topicForVerse(verse: Int): ExplainTopic? {
        val content = (_ui.value as? ReaderUi.Ready)?.content ?: return null
        return topic(content.verseText(verse), verse..verse)
    }

    fun topicForChapter(): ExplainTopic? = topic("", null)

    private fun topic(text: String, verses: IntRange?): ExplainTopic? {
        val ready = _ui.value as? ReaderUi.Ready ?: return null
        onInteraction()
        pauseListening()
        return ExplainTopic(
            reference = when {
                verses == null -> ready.title
                verses.first == verses.last -> "${ready.title}:${verses.first}"
                else -> "${ready.title}:${verses.first}–${verses.last}"
            },
            text = text,
            line = verses.orEmpty().map { ready.content.verseText(it) }.filter { it.isNotEmpty() }.joinToString(" "),
            chapter = ExplainPrompt.chapter(ready.title, ready.content),
        )
    }

    private fun IntRange?.orEmpty(): IntRange = this ?: IntRange.EMPTY

    fun onPageEnd(page: Int) {
        val session = session ?: return
        val ready = _ui.value as? ReaderUi.Ready ?: return
        session.finishPage(page, monotonicNow())
        refreshGate()
        persistSession(session)
        val lastVerse = ready.pages[page].blocks.flatMap { it.verses }.lastOrNull() ?: return
        if (earlierPagesRead(page)) {
            position = lastVerse
            flushPosition()
        }
    }

    /** Scrolling back up on a finished page, or jumping ahead of unread ones, does not move the bookmark. */
    fun onPosition(page: Int, verse: Int) {
        val unread = _gate.value?.unreadPages ?: return
        if (page in unread && earlierPagesRead(page)) position = verse
    }

    private fun earlierPagesRead(page: Int) = _gate.value?.unreadPages.orEmpty().none { it < page }

    private fun flushPosition() {
        val verse = position?.takeIf { it != savedPosition } ?: return
        val content = (_ui.value as? ReaderUi.Ready)?.content ?: return
        savedPosition = verse
        launchDurably { reading.savePosition(ref, verse, content.wordCount) }
    }

    private fun refreshGate() { session?.let { _gate.value = it.gate(monotonicNow()) } }

    private fun persistSession(session: ReadingSession) {
        if (_check.value is CheckState.Done) return
        val snapshot = session.snapshot(monotonicNow())
        saved[ACTIVE_MILLIS] = snapshot.activeMillis
        saved[FINISHED_PAGES] = snapshot.finishedPages.toIntArray()
        memory.remember(ref, snapshot)
    }

    private fun restoredSnapshot(): ReadingSession.Snapshot? {
        val millis: Long = saved[ACTIVE_MILLIS] ?: return null
        return ReadingSession.Snapshot(millis, saved.get<IntArray>(FINISHED_PAGES)?.toSet().orEmpty())
    }

    // Completion check

    fun choose(verification: Verification) {
        refreshGate()
        if (_gate.value?.isMet != true || !canChangeCheck()) return
        when (verification) {
            Verification.TAKEAWAY -> _check.value = CheckState.Takeaway()
            else -> ask(verification, afterMiss = false)
        }
    }

    fun backToChoices() { if (canChangeCheck()) _check.value = CheckState.Choosing() }

    private fun canChangeCheck() = when (_check.value) {
        is CheckState.Choosing, is CheckState.Question, is CheckState.Takeaway -> true
        CheckState.Saving, CheckState.SaveFailed, is CheckState.Done -> false
    }

    private fun ask(verification: Verification, afterMiss: Boolean) {
        val content = (_ui.value as? ReaderUi.Ready)?.content ?: return
        val questionSeed = seed + attempt++
        val question = if (verification == Verification.KEY_PHRASE) {
            VerificationFactory.keyPhrase(content, decoySources, questionSeed, usedAnswers)
        } else {
            VerificationFactory.recap(content, decoySources, questionSeed, usedAnswers)
        }
        question?.let { usedAnswers += it.answer }
        asked = verification
        _check.value = question?.let { CheckState.Question(it, afterMiss) } ?: CheckState.Choosing(choiceUnavailable = true)
    }

    private var asked = Verification.RECAP

    fun answer(index: Int) {
        val question = (_check.value as? CheckState.Question)?.question ?: return
        onInteraction()
        if (index == question.correctIndex) submit(asked, null) else ask(asked, afterMiss = true)
    }

    fun onTakeawayChange(text: String) {
        onInteraction()
        saved[TAKEAWAY] = text
        if ((_check.value as? CheckState.Takeaway)?.problem != null) _check.value = CheckState.Takeaway()
    }

    fun submitTakeaway() {
        if (_check.value !is CheckState.Takeaway) return
        when (val result = VerificationFactory.checkTakeaway(takeaway.value)) {
            TakeawayCheck.OK -> submit(Verification.TAKEAWAY, takeaway.value.trim())
            else -> _check.value = CheckState.Takeaway(result)
        }
    }

    fun retrySave() { if (_check.value == CheckState.SaveFailed) submission?.let(::save) }

    private fun submit(verification: Verification, text: String?) {
        val activeMillis = session?.snapshot(monotonicNow())?.activeMillis ?: return
        save(Submission(verification, activeMillis / 1000, text).also { submission = it })
    }

    private fun save(submission: Submission) {
        val content = (_ui.value as? ReaderUi.Ready)?.content ?: return
        // Leaving Question/Takeaway synchronously is what stops a double tap from submitting twice.
        _check.value = CheckState.Saving
        launchDurably {
            val finished = completion.submit(content, submission)
            saved[RECORDED] = completion.recorded
            completion.credit?.let {
                saved[CREDIT_OUTCOME] = it.outcome.name
                saved[CREDIT_SECONDS] = it.seconds
            }
            val credit = completion.credit
            if (finished && credit != null) {
                memory.forget(ref)
                _check.value = CheckState.Done(credit)
            } else {
                _check.value = CheckState.SaveFailed
            }
        }
    }

    // Verse sheet, intro, text size

    fun openVerse(verse: Int) {
        val content = (_ui.value as? ReaderUi.Ready)?.content ?: return
        onInteraction()
        drafts[verse]?.let { _sheet.value = it; return }
        viewModelScope.launch {
            val existing = annotationsByVerse.value[verse]
            _sheet.value = VerseSheetState(
                verse = verse,
                reference = bible.label(ref.bookId, ref.chapter, verse),
                text = content.verseText(verse),
                // Notes attached to a heading have no verse of their own; show them with the first verse.
                footnotes = content.footnotes.filter { it.verse.coerceAtLeast(1) == verse },
                color = existing?.color,
                note = existing?.note.orEmpty(),
            )
        }
    }

    fun openFootnote(noteId: Int) {
        val content = (_ui.value as? ReaderUi.Ready)?.content ?: return
        content.footnotes.find { it.noteId == noteId }?.let { openVerse(it.verse.coerceAtLeast(1)) }
    }

    fun setColor(color: HighlightColor?) {
        onInteraction()
        _sheet.value = _sheet.value?.copy(color = color)
    }

    fun setNote(note: String) {
        onInteraction()
        _sheet.value = _sheet.value?.copy(note = note)
    }

    /** Keeps unsaved edits, so a stray swipe does not lose a note while the chapter is open. */
    fun dismissSheet() {
        onInteraction()
        val open = _sheet.value ?: return
        val stored = annotationsByVerse.value[open.verse]
        if (open.color != stored?.color || open.note != stored?.note.orEmpty()) drafts[open.verse] = open else drafts -= open.verse
        _sheet.value = null
    }

    fun saveVerse() {
        val open = _sheet.value ?: return
        drafts -= open.verse
        _sheet.value = null
        val note = open.note.trim().ifEmpty { null }
        viewModelScope.launch {
            withContext(NonCancellable) {
                try {
                    annotations.save(VerseRef(ref.bookId, ref.chapter, open.verse), open.color, note)
                } catch (_: Exception) {
                    // Reopen with the edits intact rather than pretend they were saved.
                    drafts[open.verse] = open
                    _sheet.value = open.copy(saveFailed = true)
                }
            }
        }
    }

    fun dismissIntro() { saved[INTRO_DISMISSED] = true }

    fun setTextScale(scale: Float) {
        onInteraction()
        val value = scale.coerceIn(TEXT_SCALE_RANGE)
        launchDurably { settings.update { it.copy(textScale = value) } }
    }

    /** Finishes even if the reader is closed straight afterwards. */
    private fun launchDurably(block: suspend () -> Unit) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                try { block() } catch (_: Exception) { /* A lost bookmark or text size is not worth interrupting reading. */ }
            }
        }
    }

    companion object {
        val TEXT_SCALE_RANGE = 0.8f..1.6f
        private const val ACTIVE_MILLIS = "active_millis"
        private const val FINISHED_PAGES = "finished_pages"
        private const val INTRO_DISMISSED = "intro_dismissed"
        private const val TAKEAWAY = "takeaway"
        private const val RECORDED = "recorded"
        private const val CREDIT_SECONDS = "credit_seconds"
        private const val CREDIT_OUTCOME = "credit_outcome"
        private const val SEED = "seed"
    }
}
