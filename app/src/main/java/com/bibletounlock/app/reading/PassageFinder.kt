package com.bibletounlock.app.reading

import com.bibletounlock.app.domain.Block

/** A character position in a block's [plainText]; for the end of a selection, just past the last character. */
data class TextPoint(val block: Int, val offset: Int)

/** Text the reader marked on one page, without verse numbers or footnote letters. */
data class SelectedPassage(val text: String, val start: TextPoint, val end: TextPoint, val verses: IntRange?)

/**
 * Finds text selected on screen in the chapter itself. The selection arrives as a bare string that includes verse numbers
 * and footnote letters, so [display] must produce exactly the characters that are drawn.
 */
class PassageFinder(private val blocks: List<Block>, noteMarkers: Map<Int, String>) {
    private class Glyph(val block: Int, val shownAt: Int, val plainAt: Int?, val char: Char, val verse: Int)

    private val glyphs: List<Glyph> = blocks.flatMapIndexed { index, block ->
        val runs = display(block, noteMarkers)
        val spoken = runs.filter { it.isScripture }.joinToString("") { it.text }
        val lead = spoken.length - spoken.trimStart().length
        var shown = 0
        var plain = -lead
        runs.flatMap { run ->
            run.text.map { char ->
                Glyph(index, shown++, if (run.isScripture) plain++ else null, char, run.verse)
            }
        }
    }.filterNot { it.char.isWhitespace() }

    /**
     * [distance] tells how far a drawn character (block, offset in the drawn text) is from the start of the selection on
     * screen. It decides between repeated words: "the LORD" alone does not say which one was meant.
     */
    fun find(selected: String, distance: (block: Int, shownAt: Int) -> Float): SelectedPassage? {
        val wanted = selected.filterNot { it.isWhitespace() }
        if (wanted.isEmpty()) return null
        val start = (0..glyphs.size - wanted.length)
            .filter { at -> wanted.indices.all { glyphs[at + it].char == wanted[it] } }
            .minByOrNull { distance(glyphs[it].block, glyphs[it].shownAt) } ?: return null
        val marked = glyphs.subList(start, start + wanted.length)
        val scripture = marked.filter { it.plainAt != null }.ifEmpty {
            // Only a verse number or footnote letter was marked: take the verse it belongs to.
            glyphs.filter { it.plainAt != null && it.verse > 0 && it.verse == marked.first().verse }
        }
        if (scripture.isEmpty()) return null
        val from = TextPoint(scripture.first().block, scripture.first().plainAt!!)
        val to = TextPoint(scripture.last().block, scripture.last().plainAt!! + 1)
        val verses = scripture.map { it.verse }.filter { it > 0 }
        return SelectedPassage(
            text = (from.block..to.block).map { blocks[it].plainText.clip(it, from, to) }.filter { it.isNotBlank() }.joinToString("\n"),
            start = from,
            end = to,
            verses = if (verses.isEmpty()) null else verses.min()..verses.max(),
        )
    }

    /** A run of drawn characters: scripture, or a verse number or footnote letter. */
    data class Run(val text: String, val verse: Int, val isScripture: Boolean)

    companion object {
        const val VERSE_NUMBER_GAP = "\u202F"

        /** What the reader draws for a block, in order. */
        fun display(block: Block, noteMarkers: Map<Int, String>): List<Run> = buildList {
            var previous = ""
            block.segments.forEach { segment ->
                if (needsSpace(previous, segment.text)) add(Run(" ", 0, true))
                if (segment.startsVerse) add(Run("${segment.verse}$VERSE_NUMBER_GAP", segment.verse, false))
                add(Run(segment.text, segment.verse, true))
                segment.noteId?.let { add(Run(noteMarkers[it] ?: "*", segment.verse, false)) }
                if (segment.text.isNotEmpty()) previous = segment.text
            }
        }
    }
}

/** The part of this block's text that lies between [from] and [to]. */
internal fun String.clip(block: Int, from: TextPoint, to: TextPoint): String {
    val start = if (block == from.block) from.offset.coerceIn(0, length) else 0
    val end = if (block == to.block) to.offset.coerceIn(start, length) else length
    return substring(start, end)
}
