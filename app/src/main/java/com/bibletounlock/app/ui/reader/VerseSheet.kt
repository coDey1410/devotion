package com.bibletounlock.app.ui.reader

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.bibletounlock.app.R
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.explain.ExplainPrompt
import com.bibletounlock.app.ui.theme.BigButton
import com.bibletounlock.app.ui.theme.wash

@get:StringRes
internal val HighlightColor.nameRes: Int
    get() = when (this) {
        HighlightColor.AMBER -> R.string.reader_highlight_amber
        HighlightColor.SAGE -> R.string.reader_highlight_sage
        HighlightColor.SKY -> R.string.reader_highlight_sky
        HighlightColor.ROSE -> R.string.reader_highlight_rose
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerseSheet(
    state: VerseSheetState,
    intro: BookIntro?,
    introOpenByDefault: Boolean,
    onColor: (HighlightColor?) -> Unit,
    onNote: (String) -> Unit,
    onSave: () -> Unit,
    /** Null while the chatbot has no working key. */
    onAsk: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            if (intro != null) IntroSection(intro, introOpenByDefault)
            SheetHeading(state.reference)
            Text(state.text, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Serif))
            FilledTonalButton(onClick = { onAsk?.invoke() }, enabled = onAsk != null) { Text(stringResource(R.string.explain_ask, ExplainPrompt.NAME)) }
            if (state.footnotes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.reader_footnotes), style = MaterialTheme.typography.titleSmall)
                    state.footnotes.forEach { Text(it.text, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            HighlightPicker(state.color, onColor)
            OutlinedTextField(
                value = state.note,
                onValueChange = onNote,
                label = { Text(stringResource(R.string.reader_note)) },
                isError = state.saveFailed,
                supportingText = if (state.saveFailed) {
                    { Text(stringResource(R.string.reader_note_save_failed)) }
                } else {
                    null
                },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            BigButton(stringResource(R.string.reader_save), onSave)
        }
    }
}

@Composable
private fun SheetHeading(text: String) {
    Text(text, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
}

@Composable
private fun IntroSection(intro: BookIntro, openByDefault: Boolean) {
    var open by rememberSaveable { mutableStateOf(openByDefault) }
    if (open) {
        IntroCard(intro, onDismiss = { open = false })
    } else {
        TextButton(onClick = { open = true }) {
            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            Text(stringResource(R.string.reader_intro_show))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HighlightPicker(selected: HighlightColor?, onSelect: (HighlightColor?) -> Unit) {
    Column {
        Text(stringResource(R.string.reader_highlight), style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.selectableGroup(), itemVerticalAlignment = Alignment.CenterVertically) {
            HighlightColor.entries.forEach { color ->
                val name = stringResource(color.nameRes)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(56.dp)
                        .selectable(selected == color, role = Role.RadioButton) { onSelect(color) }
                        .semantics { contentDescription = name },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(color.wash())
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    ) {
                        if (selected == color) Icon(Icons.Default.Check, contentDescription = null)
                    }
                }
            }
            if (selected != null) {
                TextButton(onClick = { onSelect(null) }) { Text(stringResource(R.string.reader_highlight_clear)) }
            }
        }
    }
}
