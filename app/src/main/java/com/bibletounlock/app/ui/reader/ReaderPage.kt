package com.bibletounlock.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.reading.Page
import com.bibletounlock.app.reading.verses
import kotlinx.coroutines.flow.distinctUntilChanged

private const val INTRO_KEY = "intro"
private const val FOOTER_KEY = "footer"

/** One scrollable section. Its end counts as reached once the footer below the last verse comes into view. */
@Composable
fun ReaderPage(
    page: Page,
    listState: LazyListState,
    isCurrent: Boolean,
    textScale: Float,
    highlights: Map<Int, HighlightColor>,
    noteMarkers: Map<Int, String>,
    onVerse: (Int) -> Unit,
    onFootnote: (Int) -> Unit,
    onBlockVisible: (Int) -> Unit,
    onVerseReached: (Int) -> Unit,
    onEndReached: () -> Unit,
    onScrolled: () -> Unit,
    /** Index of the block being read aloud on this page, or null. */
    spokenBlock: Int?,
    selection: SelectionActions,
    intro: (@Composable () -> Unit)?,
    footer: @Composable () -> Unit,
) {
    val verseReached by rememberUpdatedState(onVerseReached)
    val blockVisible by rememberUpdatedState(onBlockVisible)
    val endReached by rememberUpdatedState(onEndReached)
    val scrolled by rememberUpdatedState(onScrolled)

    if (isCurrent) {
        LaunchedEffect(listState, page) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == FOOTER_KEY } }
                .distinctUntilChanged()
                .collect { atEnd -> if (atEnd) endReached() }
        }
        LaunchedEffect(listState, page) {
            // Block items use their index as key; the topmost one is where the reader should resume.
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { it.key as? Int } }
                .distinctUntilChanged()
                .collect { index ->
                    scrolled()
                    blockVisible(index ?: 0)
                    index?.let { page.blocks.getOrNull(it) }?.verses?.firstOrNull()?.let(verseReached)
                }
        }
        LaunchedEffect(listState) {
            // Covers TalkBack and keyboard scrolling, which send no touch events.
            snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }.collect { scrolled() }
        }
    }

    LaunchedEffect(spokenBlock) {
        if (spokenBlock == null) return@LaunchedEffect
        val item = spokenBlock + if (intro != null) 1 else 0
        val layout = listState.layoutInfo
        val shown = layout.visibleItemsInfo.find { it.index == item }
        // Leave the page still while the spoken text is comfortably in view.
        val inView = shown != null && shown.offset >= 0 &&
            (shown.offset + shown.size <= layout.viewportEndOffset || shown.offset < layout.viewportEndOffset / 4)
        if (!inView) listState.animateScrollToItem(item)
    }

    ScripturePage(page.blocks, noteMarkers, isCurrent, selection) { placements, isSelecting, unselectable ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            if (intro != null) item(key = INTRO_KEY) { unselectable { Column640 { intro() } } }
            itemsIndexed(page.blocks, key = { index, _ -> index }) { index, block ->
                val tint = MaterialTheme.colorScheme.surfaceContainerHigh
                val spoken = if (index == spokenBlock) Modifier.background(tint, MaterialTheme.shapes.small) else Modifier
                Column640 { BlockText(block, textScale, highlights, noteMarkers, onVerse, onFootnote, spoken, placements[index], isSelecting) }
            }
            item(key = FOOTER_KEY) {
                unselectable { Column640 { Box(Modifier.padding(vertical = 32.dp)) { footer() } } }
            }
        }
    }
}

/** Keeps lines at a readable length on tablets. */
@Composable
private fun Column640(content: @Composable () -> Unit) {
    Box(Modifier.widthIn(max = 640.dp).fillMaxWidth()) { content() }
}
