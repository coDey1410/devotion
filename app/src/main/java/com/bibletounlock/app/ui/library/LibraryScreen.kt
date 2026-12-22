package com.bibletounlock.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.domain.ChapterRef

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(onOpenChapter: (ChapterRef) -> Unit) {
    val container = LocalContext.current.appContainer
    val viewModel: LibraryViewModel = viewModel(
        factory = viewModelFactory { initializer { LibraryViewModel(container.bible, container.reading) } },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.reader_library_title)) }) },
        // The host already pads for the bottom bar.
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            state?.let { LibraryContent(it, onOpenChapter) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryContent(state: LibraryState, onOpenChapter: (ChapterRef) -> Unit) {
    val nextBook = state.continueReading?.ref?.bookId
    var showOld by rememberSaveable {
        mutableStateOf(state.books.find { it.book.id == nextBook }?.book?.isOldTestament ?: false)
    }
    var openBook by rememberSaveable { mutableStateOf(nextBook) }
    // Cells grow with the font so that three-digit psalm numbers still fit.
    val cellSize = 56.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)

    Column {
        PrimaryTabRow(selectedTabIndex = if (showOld) 0 else 1) {
            Tab(showOld, onClick = { showOld = true }, text = { Text(stringResource(R.string.reader_library_old)) })
            Tab(!showOld, onClick = { showOld = false }, text = { Text(stringResource(R.string.reader_library_new)) })
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(cellSize),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.continueReading?.let { next ->
                fullWidth("continue") { ContinueCard(next) { onOpenChapter(next.ref) } }
            }
            state.books.filter { it.book.isOldTestament == showOld }.forEach { progress ->
                val id = progress.book.id
                val expanded = openBook == id
                fullWidth(id) { BookRow(progress, expanded) { openBook = if (expanded) null else id } }
                if (expanded) {
                    items((1..progress.book.chapterCount).toList(), key = { "$id/$it" }) { chapter ->
                        ChapterCell(chapter, chapter in progress.completed) { onOpenChapter(ChapterRef(id, chapter)) }
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun ContinueCard(next: ContinueReading, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.reader_library_continue), style = MaterialTheme.typography.labelLarge)
            Text(next.label, style = MaterialTheme.typography.titleLarge)
            Text(next.planTitle, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun BookRow(progress: BookProgress, expanded: Boolean, onToggle: () -> Unit) {
    val total = progress.book.chapterCount
    val expansion = stringResource(if (expanded) R.string.reader_library_expanded else R.string.reader_library_collapsed)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onToggle)
            .semantics { stateDescription = expansion },
    ) {
        Column(Modifier.weight(1f)) {
            Text(progress.book.name, style = MaterialTheme.typography.titleMedium)
            Text(
                pluralStringResource(R.plurals.reader_library_progress, total, progress.completed.size, total),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null)
    }
}

@Composable
private fun ChapterCell(chapter: Int, completed: Boolean, onClick: () -> Unit) {
    val name = stringResource(R.string.reader_library_chapter, chapter)
    val status = stringResource(if (completed) R.string.reader_library_read else R.string.reader_library_not_read)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = if (completed) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.heightIn(min = 56.dp).semantics {
            contentDescription = name
            stateDescription = status
        },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(4.dp).clearAndSetSemantics {},
        ) {
            Text(chapter.toString(), style = MaterialTheme.typography.titleSmall)
            if (completed) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}
