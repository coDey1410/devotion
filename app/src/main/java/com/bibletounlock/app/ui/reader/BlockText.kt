package com.bibletounlock.app.ui.reader

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bibletounlock.app.R
import com.bibletounlock.app.domain.Block
import com.bibletounlock.app.domain.BlockType
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.reading.PassageFinder
import com.bibletounlock.app.reading.isHeading
import com.bibletounlock.app.reading.needsSpace
import com.bibletounlock.app.reading.verses
import com.bibletounlock.app.ui.theme.Outfit
import com.bibletounlock.app.ui.theme.wash

private const val VERSE = "verse"
private const val NOTE = "note"
private const val BODY_SP = 19f

/** One paragraph, heading or line of poetry. A tap finds the verse or footnote marker under the finger. */
@Composable
fun BlockText(
    block: Block,
    textScale: Float,
    highlights: Map<Int, HighlightColor>,
    noteMarkers: Map<Int, String>,
    onVerse: (Int) -> Unit,
    onFootnote: (Int) -> Unit,
    modifier: Modifier = Modifier,
    placement: BlockPlacement? = null,
    /** While text is selected, a tap only ends the selection. */
    isSelecting: () -> Boolean = { false },
) {
    val markerColor = MaterialTheme.colorScheme.primary
    val numberColor = MaterialTheme.colorScheme.onSurfaceVariant
    val jesusColor = lerp(MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.primary, 0.6f)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val text = remember(block, highlights, noteMarkers, markerColor, numberColor, jesusColor, dark) {
        scriptureText(block, highlights, noteMarkers, numberColor, markerColor, jesusColor, dark)
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val currentText by rememberUpdatedState(text)
    val openVerse by rememberUpdatedState(onVerse)
    val openFootnote by rememberUpdatedState(onFootnote)
    val selecting by rememberUpdatedState(isSelecting)

    Text(
        text = text,
        style = blockStyle(block.type, textScale),
        color = if (block.type == BlockType.SUBTITLE || block.type == BlockType.DESCRIPTIVE) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        onTextLayout = { layout = it; placement?.layout = it },
        modifier = modifier
            .fillMaxWidth()
            .padding(top = spaceAbove(block), start = indentOf(block))
            .blockSemantics(block, onVerse, onFootnote)
            .onGloballyPositioned { placement?.coordinates = it }
            .pointerInput(Unit) {
                var wasSelecting = false
                detectTapGestures(onPress = { wasSelecting = selecting() }) { point ->
                    if (wasSelecting) return@detectTapGestures
                    val offset = layout?.getOffsetForPosition(point) ?: return@detectTapGestures
                    val note = currentText.getStringAnnotations(NOTE, (offset - 1).coerceAtLeast(0), offset + 1).firstOrNull()
                    val verse = currentText.getStringAnnotations(VERSE, offset, offset + 1).firstOrNull()
                        ?: currentText.getStringAnnotations(VERSE, 0, currentText.length).lastOrNull { it.end <= offset }
                    when {
                        note != null -> openFootnote(note.item.toInt())
                        verse != null -> openVerse(verse.item.toInt())
                    }
                }
            },
    )
}

/** TalkBack hears "Verse 5." instead of a bare superscript, and gets one named action per verse and footnote. */
@Composable
private fun Modifier.blockSemantics(block: Block, onVerse: (Int) -> Unit, onFootnote: (Int) -> Unit): Modifier {
    if (block.isHeading) return semantics { heading() }
    val spoken = buildString {
        block.segments.forEach { segment ->
            if (segment.startsVerse) {
                if (isNotEmpty()) append(' ')
                append(stringResource(R.string.reader_verse_spoken, segment.verse)).append(' ')
            } else if (needsSpace(this, segment.text)) {
                append(' ')
            }
            append(segment.text)
        }
    }
    val verseActions = block.verses.map { it to stringResource(R.string.reader_verse_action, it) }
    val noteActions = block.segments.mapNotNull { segment ->
        segment.noteId?.let { it to stringResource(R.string.reader_footnote_action, segment.verse.coerceAtLeast(1)) }
    }
    return semantics {
        contentDescription = spoken
        verseActions.firstOrNull()?.let { (verse, label) -> onClick(label) { onVerse(verse); true } }
        customActions = verseActions.map { (verse, label) -> CustomAccessibilityAction(label) { onVerse(verse); true } } +
            noteActions.map { (note, label) -> CustomAccessibilityAction(label) { onFootnote(note); true } }
    }
}

/** The characters must stay the same as [PassageFinder.display], which finds selected text again. */
internal fun scriptureText(
    block: Block,
    highlights: Map<Int, HighlightColor>,
    noteMarkers: Map<Int, String>,
    numberColor: Color,
    markerColor: Color,
    jesusColor: Color,
    dark: Boolean = false,
): AnnotatedString = buildAnnotatedString {
    val superscript = SpanStyle(fontSize = 0.62.em, baselineShift = BaselineShift(0.4f), color = numberColor)
    // Tracks scripture only, so that markers and numbers do not affect spacing decisions.
    var previous = ""
    block.segments.forEach { segment ->
        if (needsSpace(previous, segment.text)) append(' ')
        if (segment.verse > 0) pushStringAnnotation(VERSE, segment.verse.toString())
        if (segment.startsVerse) withStyle(superscript) { append("${segment.verse}${PassageFinder.VERSE_NUMBER_GAP}") }
        val style = SpanStyle(
            color = if (segment.wordsOfJesus) jesusColor else Color.Unspecified,
            background = highlights[segment.verse]?.wash(dark) ?: Color.Unspecified,
        )
        withStyle(style) { append(segment.text) }
        segment.noteId?.let { id ->
            pushStringAnnotation(NOTE, id.toString())
            withStyle(superscript.copy(color = markerColor, fontWeight = FontWeight.Bold)) { append(noteMarkers[id] ?: "*") }
            pop()
        }
        if (segment.verse > 0) pop()
        if (segment.text.isNotEmpty()) previous = segment.text
    }
}

/** a, b ... z, aa, ab ... in reading order. */
internal fun footnoteMarker(index: Int): String {
    val letter = 'a' + index % 26
    return if (index < 26) letter.toString() else footnoteMarker(index / 26 - 1) + letter
}

@Composable
private fun blockStyle(type: BlockType, scale: Float): TextStyle {
    val size = BODY_SP * scale
    val body = MaterialTheme.typography.bodyLarge.copy(
        fontFamily = FontFamily.Serif, fontSize = size.sp, lineHeight = (size * 1.6f).sp, letterSpacing = 0.sp,
    )
    return when (type) {
        BlockType.HEADING -> body.copy(
            fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = (size * 1.1f).sp, lineHeight = (size * 1.35f).sp,
        )
        BlockType.SUBTITLE -> body.copy(fontSize = (size * 0.85f).sp, lineHeight = (size * 1.3f).sp)
        BlockType.DESCRIPTIVE -> body.copy(fontStyle = FontStyle.Italic)
        BlockType.PARAGRAPH -> body
        // Wrapped lines hang further in than the start of the line, so they are not mistaken for a new line.
        BlockType.POETRY -> body.copy(textIndent = TextIndent(firstLine = 0.sp, restLine = (size * 1.5f).sp))
    }
}

private fun indentOf(block: Block): Dp =
    if (block.type == BlockType.POETRY) ((block.indent - 1).coerceIn(0, 4) * 20).dp else 0.dp

private fun spaceAbove(block: Block): Dp = when (block.type) {
    BlockType.HEADING -> 28.dp
    BlockType.SUBTITLE -> 8.dp
    BlockType.DESCRIPTIVE -> 8.dp
    BlockType.PARAGRAPH -> if (block.spaceBefore) 16.dp else 8.dp
    BlockType.POETRY -> if (block.spaceBefore) 16.dp else 2.dp
}
