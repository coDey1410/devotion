package com.bibletounlock.app.reading

import com.bibletounlock.app.domain.BlockType
import com.bibletounlock.app.domain.ChapterContent
import kotlin.random.Random

enum class QuestionKind { KEY_PHRASE, LINE_READ, CAME_FIRST }

data class ChoiceQuestion(val kind: QuestionKind, val options: List<String>, val correctIndex: Int) {
    val answer: String get() = options[correctIndex]
}

enum class TakeawayCheck { OK, TOO_SHORT, REPETITIVE }

/**
 * Builds light questions from the chapter text alone. The same inputs and seed always give the same question.
 * Wrong options never occur in the chapter, so there is exactly one right answer.
 */
object VerificationFactory {
    const val TAKEAWAY_WORDS = 5
    private const val MIN_DISTINCT_WORDS = 3
    private const val OPTIONS = 3
    private const val MIN_LINES_FOR_ORDER = 6

    private val phraseLength = 3..8
    private val lineLength = 6..16
    private val anyLength = 1..16

    /** [decoySources] are other chapters in order of preference. [avoid] holds answers already used. */
    fun keyPhrase(
        chapter: ChapterContent,
        decoySources: List<ChapterContent>,
        seed: Long,
        avoid: Set<String> = emptySet(),
    ): ChoiceQuestion? = fromThisChapter(QuestionKind.KEY_PHRASE, phraseLength, chapter, decoySources, seed, avoid)

    fun recap(
        chapter: ChapterContent,
        decoySources: List<ChapterContent>,
        seed: Long,
        avoid: Set<String> = emptySet(),
    ): ChoiceQuestion? {
        fun order(minimum: Int) = cameFirst(chapter, seed, avoid, minimum)
        fun lineRead() = fromThisChapter(QuestionKind.LINE_READ, lineLength, chapter, decoySources, seed, avoid)
        val preferred = if (seed % 2 == 0L) order(MIN_LINES_FOR_ORDER) ?: lineRead() else lineRead()
        return preferred ?: order(OPTIONS)
    }

    fun checkTakeaway(text: String): TakeawayCheck {
        val words = words(text)
        return when {
            words.size < TAKEAWAY_WORDS -> TakeawayCheck.TOO_SHORT
            words.toSet().size < MIN_DISTINCT_WORDS -> TakeawayCheck.REPETITIVE
            else -> TakeawayCheck.OK
        }
    }

    private fun fromThisChapter(
        kind: QuestionKind,
        length: IntRange,
        chapter: ChapterContent,
        decoySources: List<ChapterContent>,
        seed: Long,
        avoid: Set<String>,
    ): ChoiceQuestion? {
        val random = Random(seed)
        val own = clauses(chapter, length).ifEmpty { clauses(chapter, anyLength) }
        val fresh = own.filter { it !in avoid }.ifEmpty { own }
        val answer = fresh.sortedByDescending(::distinctiveness)
            .take(maxOf(6, fresh.size / 3))
            .randomOrNull(random) ?: return null

        val chapterText = searchable(chapter)
        val chapterWords = chapterText.split(' ').toSet()
        val decoys = mutableListOf<String>()
        // First pass wants a telling word this chapter never uses; the second settles for any phrase not in it.
        for (strict in listOf(true, false)) {
            for (source in decoySources.filter { it.ref != chapter.ref }) {
                val candidates = clauses(source, length).ifEmpty { clauses(source, anyLength) }.shuffled(random)
                for (candidate in candidates) {
                    if (decoys.size == OPTIONS - 1) break
                    val key = normalize(candidate)
                    if (key in chapterText) continue
                    if (strict && words(candidate).none { it.length > 3 && it !in chapterWords }) continue
                    if ((decoys + answer).any { overlaps(normalize(it), key) }) continue
                    decoys += candidate
                }
            }
        }
        if (decoys.size < OPTIONS - 1) return null
        return question(kind, answer, decoys, random)
    }

    private fun cameFirst(chapter: ChapterContent, seed: Long, avoid: Set<String>, minimum: Int): ChoiceQuestion? {
        val random = Random(seed)
        val text = searchable(chapter)
        val lines = clauses(chapter, 4..14).filter { occursOnce(normalize(it), text) }
        if (lines.size < minimum) return null
        val third = lines.size / OPTIONS
        val early = lines.subList(0, third)
        val first = early.filter { it !in avoid }.ifEmpty { early }.random(random)
        val middle = lines.subList(third, 2 * third).random(random)
        val last = lines.subList(2 * third, lines.size).random(random)
        return question(QuestionKind.CAME_FIRST, first, listOf(middle, last), random)
    }

    private fun question(kind: QuestionKind, answer: String, others: List<String>, random: Random): ChoiceQuestion {
        val options = (others + answer).shuffled(random)
        return ChoiceQuestion(kind, options, options.indexOf(answer))
    }

    // Punctuation inside a number ("3,000") does not end a clause; the lookahead requires a space or a quote.
    private val clauseBreak = Regex("[,;:.!?]+(?=[\\s”’)]|$)|[“”()\\[\\]—]+")

    /** Clauses in reading order, without repeats. Clauses that are too long are skipped, not cut. */
    private fun clauses(chapter: ChapterContent, length: IntRange): List<String> =
        chapter.blocks.asSequence()
            .filter { it.type == BlockType.PARAGRAPH || it.type == BlockType.POETRY }
            .flatMap { it.plainText.split(clauseBreak) }
            .map(::tidy)
            .filter { words(it).size in length }
            .distinctBy(::normalize)
            .toList()

    private fun tidy(clause: String): String {
        val text = clause.trim().trimStart('‘', '’').trim()
        // A final ’ after s is probably a possessive ("Jesus’"), otherwise it closes a quotation.
        return if (text.endsWith("s’")) text else text.trimEnd('’').trim()
    }

    private val wordPattern = Regex("[\\p{L}\\p{M}\\p{N}]+(?:[’'][\\p{L}\\p{M}]+)*")
    private fun words(text: String): List<String> = wordPattern.findAll(text.lowercase()).map { it.value }.toList()

    /** Padded with spaces so that containment respects word boundaries. */
    private fun normalize(text: String): String = words(text).joinToString(" ", " ", " ")
    private fun searchable(chapter: ChapterContent) = normalize(chapter.blocks.joinToString(" ") { it.plainText })
    private fun overlaps(a: String, b: String) = a in b || b in a

    private fun occursOnce(key: String, text: String): Boolean {
        val first = text.indexOf(key)
        return first >= 0 && text.indexOf(key, first + 1) < 0
    }

    private fun distinctiveness(phrase: String): Int = words(phrase).filter { it.length > 4 }.toSet().sumOf { it.length }
}
