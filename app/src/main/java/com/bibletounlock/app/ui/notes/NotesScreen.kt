package com.bibletounlock.app.ui.notes

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.domain.VerseRef
import com.bibletounlock.app.reading.ReadingMemory
import com.bibletounlock.app.ui.reader.nameRes
import com.bibletounlock.app.ui.theme.wash

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(onOpenVerse: (VerseRef) -> Unit) {
    val context = LocalContext.current
    val viewModel: NotesViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                NotesViewModel(context.appContainer.annotations, context.appContainer.bible, ReadingMemory.shared)
            }
        },
    )
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    ShowEvents(viewModel, snackbar)

    val labels = exportLabels()
    val fileName = stringResource(R.string.reader_notes_export_file)
    val resolver = context.applicationContext.contentResolver
    val exporter = rememberLauncherForActivityResult(CreateDocument("text/markdown")) { uri ->
        // "wt" truncates, so replacing a longer file leaves nothing behind.
        if (uri != null) viewModel.export(labels) { resolver.openOutputStream(uri, "wt") }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.reader_notes_title), style = MaterialTheme.typography.headlineLarge) },
                actions = {
                    if (!entries.isNullOrEmpty()) {
                        val description = stringResource(R.string.reader_notes_export_description)
                        TextButton(
                            onClick = { exporter.launch(fileName) },
                            modifier = Modifier.semantics { contentDescription = description },
                        ) { Text(stringResource(R.string.reader_notes_export)) }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        // The host already pads for the bottom bar.
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val loaded = entries
            when {
                loaded == null -> Unit
                loaded.isEmpty() -> EmptyNotes()
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.widthIn(max = 640.dp),
                ) {
                    items(loaded, key = { with(it.annotation.ref) { "$bookId/$chapter/$verse" } }) { entry ->
                        NoteCard(
                            entry = entry,
                            onOpen = {
                                viewModel.prepareToOpen(entry.annotation.ref)
                                onOpenVerse(entry.annotation.ref)
                            },
                            onDelete = { viewModel.delete(entry) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowEvents(viewModel: NotesViewModel, snackbar: SnackbarHostState) {
    val resources = LocalResources.current
    LaunchedEffect(viewModel, resources) {
        viewModel.events.collect { event ->
            when (event) {
                is NotesEvent.Deleted -> {
                    val result = snackbar.showSnackbar(
                        message = resources.getString(R.string.reader_notes_deleted, event.entry.reference),
                        actionLabel = resources.getString(R.string.reader_notes_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.restore(event.entry)
                }
                NotesEvent.SaveFailed -> snackbar.showSnackbar(resources.getString(R.string.reader_notes_failed))
                NotesEvent.Exported -> snackbar.showSnackbar(resources.getString(R.string.reader_notes_exported))
                NotesEvent.ExportFailed -> snackbar.showSnackbar(resources.getString(R.string.reader_notes_export_failed))
            }
        }
    }
}

@Composable
private fun exportLabels() = ExportLabels(
    heading = stringResource(R.string.reader_export_heading),
    note = stringResource(R.string.reader_export_note),
    highlight = stringResource(R.string.reader_export_highlight),
    lastEdited = stringResource(R.string.reader_export_date),
    colors = HighlightColor.entries.associateWith { stringResource(it.nameRes) },
)

@Composable
private fun NoteCard(entry: NoteEntry, onOpen: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val color = entry.annotation.color
    Card(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 20.dp, top = 8.dp, end = 8.dp)) {
            Text(
                entry.reference,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, stringResource(R.string.reader_notes_delete, entry.reference))
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        ) {
            val highlighted = color?.let { stringResource(R.string.reader_notes_highlighted, stringResource(it.nameRes)) }
            Text(
                entry.text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = FontFamily.Serif,
                    background = color?.wash() ?: Color.Unspecified,
                ),
            )
            // Colour alone is not enough to tell highlights apart.
            highlighted?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            entry.annotation.note?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun EmptyNotes() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 96.dp).widthIn(max = 480.dp),
    ) {
        Text(stringResource(R.string.reader_notes_empty_title), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.reader_notes_empty_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
