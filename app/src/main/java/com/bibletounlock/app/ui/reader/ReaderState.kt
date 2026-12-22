package com.bibletounlock.app.ui.reader

import com.bibletounlock.app.domain.ChapterContent
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Familiarity
import com.bibletounlock.app.domain.Footnote
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.reading.ChoiceQuestion
import com.bibletounlock.app.reading.Page
import com.bibletounlock.app.reading.TakeawayCheck

sealed interface ReaderUi {
    data object Loading : ReaderUi
    data object Unavailable : ReaderUi
    data class Ready(
        val title: String,
        val content: ChapterContent,
        val pages: List<Page>,
        val start: StartPosition,
        val intro: BookIntro?,
        val next: NextChapter?,
    ) : ReaderUi
}

data class StartPosition(val page: Int = 0, val block: Int = 0)
data class NextChapter(val ref: ChapterRef, val label: String)
data class BookIntro(val who: String, val what: String, val why: String)

data class ReaderPrefs(val textScale: Float, val familiarity: Familiarity) {
    val introOpenByDefault get() = familiarity == Familiarity.STARTING || familiarity == Familiarity.BASICS
}

/** The open verse sheet; colour and note are a draft until saved. */
data class VerseSheetState(
    val verse: Int,
    val reference: String,
    val text: String,
    val footnotes: List<Footnote>,
    val color: HighlightColor?,
    val note: String,
    val saveFailed: Boolean = false,
)

sealed interface CheckState {
    /** The reader picks a check. [choiceUnavailable] means no fair question could be built for this chapter. */
    data class Choosing(val choiceUnavailable: Boolean = false) : CheckState
    data class Question(val question: ChoiceQuestion, val afterMiss: Boolean) : CheckState
    data class Takeaway(val problem: TakeawayCheck? = null) : CheckState
    data object Saving : CheckState
    data object SaveFailed : CheckState
    data class Done(val credit: Credit) : CheckState
}

data class Credit(val seconds: Long, val outcome: CreditOutcome)

enum class CreditOutcome { GRANTED, FILLED_BANK, BANK_FULL, ALREADY_COUNTED }
