package com.bibletounlock.app.reading

import com.bibletounlock.app.domain.Block
import com.bibletounlock.app.domain.BlockType
import com.bibletounlock.app.domain.ChapterContent
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Segment

fun heading(text: String) = Block(BlockType.HEADING, 0, false, listOf(Segment(text = text)))

fun paragraph(vararg verses: Pair<Int, String>, spaceBefore: Boolean = false) =
    Block(BlockType.PARAGRAPH, 0, spaceBefore, verses.map { (verse, text) -> Segment(verse, true, text) })

fun poetry(verse: Int, text: String, starts: Boolean = false, indent: Int = 1) =
    Block(BlockType.POETRY, indent, false, listOf(Segment(verse, starts, text)))

/** A paragraph of [count] distinct words. */
fun filler(verse: Int, count: Int) = paragraph(verse to (1..count).joinToString(" ") { "word${verse}x$it" })

fun chapter(bookId: String, number: Int, blocks: List<Block>) = ChapterContent(
    ref = ChapterRef(bookId, number),
    bookName = bookId,
    verseCount = blocks.flatMap { it.verses }.distinct().size,
    wordCount = blocks.filterNot { it.isHeading }.sumOf { wordCount(it.plainText) },
    blocks = blocks,
    footnotes = emptyList(),
)

val psalm117 = chapter(
    "PSA", 117,
    listOf(
        heading("Extol Him, All You Peoples"),
        poetry(1, "Praise the LORD, all you nations!", starts = true),
        poetry(1, "Extol Him, all you peoples!", indent = 2),
        poetry(2, "For great is His loving devotion toward us,", starts = true),
        poetry(2, "and the faithfulness of the LORD endures forever.", indent = 2),
        poetry(2, "Hallelujah!"),
    ),
)

val psalm118 = chapter(
    "PSA", 118,
    listOf(
        poetry(1, "Give thanks to the LORD, for He is good;", starts = true),
        poetry(1, "His loving devotion endures forever.", indent = 2),
        poetry(5, "In my distress I called to the LORD,", starts = true),
        poetry(5, "and He answered and set me free.", indent = 2),
        poetry(22, "The stone the builders rejected", starts = true),
        poetry(22, "has become the cornerstone.", indent = 2),
    ),
)
