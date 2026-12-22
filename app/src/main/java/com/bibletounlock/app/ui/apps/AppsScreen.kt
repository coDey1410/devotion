package com.bibletounlock.app.ui.apps

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.domain.FreeTier
import com.bibletounlock.app.domain.LockedApp
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.WindowMode
import com.bibletounlock.app.ui.settings.RowText
import com.bibletounlock.app.ui.settings.SectionTitle
import com.bibletounlock.app.ui.settings.ShellTopBar

private const val NOT_EDITING = -1L
private const val NEW_WINDOW = 0L

private val Templates = listOf(
    WindowTemplate(R.string.shell_template_morning, startMinute = 6 * 60, endMinute = 8 * 60),
    WindowTemplate(R.string.shell_template_night, startMinute = 22 * 60 + 30, endMinute = 6 * 60),
)

@Composable
fun AppsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel: AppsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                context.appContainer.run { AppsViewModel(rules, usage, settings, lock) }
            }
        },
    )
    val loaded by viewModel.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableLongStateOf(NOT_EDITING) }

    val state = loaded
    if (state == null) {
        Scaffold(topBar = { ShellTopBar(stringResource(R.string.shell_apps_title), onBack) }) { Column(Modifier.padding(it)) {} }
        return
    }
    val editing = when (editingId) {
        NOT_EDITING -> null
        NEW_WINDOW -> ScheduleWindow(name = "", mode = WindowMode.QUIET, startMinute = 6 * 60, endMinute = 8 * 60)
        else -> state.windows.find { it.id == editingId }
    }
    when {
        picking -> PickerScreen(viewModel, state.lockedApps) {
            picking = false
            viewModel.clearLimitMessage()
        }
        editing != null -> WindowEditor(
            initial = editing,
            onSave = {
                viewModel.saveWindow(it)
                editingId = NOT_EDITING
            },
            onDelete = {
                viewModel.deleteWindow(editing.id)
                editingId = NOT_EDITING
            },
            onClose = { editingId = NOT_EDITING },
        )
        else -> Overview(viewModel, state, onBack, onAdd = { picking = true }, onEdit = { editingId = it })
    }
}

@Composable
private fun PickerScreen(viewModel: AppsViewModel, locked: List<LockedApp>, onClose: () -> Unit) {
    val available by viewModel.available.collectAsStateWithLifecycle()
    val limitReached by viewModel.limitReached.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    BackHandler(onBack = onClose)
    Scaffold(topBar = { ShellTopBar(stringResource(R.string.shell_apps_add_title), onClose) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 16.dp)) {
            AppSearchField(query, { query = it })
            Text(
                stringResource(R.string.shell_apps_count, locked.size, FreeTier.MAX_LOCKED_APPS),
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.labelLarge,
            )
            if (limitReached) LimitText()
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                appChoices(available, query, locked.map { it.packageName }, viewModel::toggle)
            }
        }
    }
}

@Composable
fun LimitText() {
    Text(
        pluralStringResource(R.plurals.shell_apps_limit, FreeTier.MAX_LOCKED_APPS, FreeTier.MAX_LOCKED_APPS),
        Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.secondary,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Overview(
    viewModel: AppsViewModel,
    state: AppsUiState,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
) {
    Scaffold(topBar = { ShellTopBar(stringResource(R.string.shell_apps_title), onBack) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!state.lockingEnabled && state.lockedApps.isNotEmpty()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.shell_apps_locking_off))
                        TextButton(onClick = viewModel::turnLockingOn) {
                            Text(stringResource(R.string.shell_warn_off_turn_on))
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.shell_apps_count, state.lockedApps.size, FreeTier.MAX_LOCKED_APPS),
                style = MaterialTheme.typography.labelLarge,
            )
            if (state.lockedApps.isEmpty()) Text(stringResource(R.string.shell_apps_empty))
            state.lockedApps.forEach { app -> LockedAppRow(app) { viewModel.remove(app.packageName) } }
            if (state.lockedApps.size < FreeTier.MAX_LOCKED_APPS) {
                FilledTonalButton(onClick = onAdd) { Text(stringResource(R.string.shell_apps_add)) }
            } else {
                LimitText()
            }

            SectionTitle(stringResource(R.string.shell_windows_title), Modifier.padding(top = 16.dp))
            Text(stringResource(R.string.shell_windows_body))
            RowText(stringResource(R.string.shell_mode_quiet), stringResource(R.string.shell_mode_quiet_body))
            RowText(stringResource(R.string.shell_mode_free), stringResource(R.string.shell_mode_free_body))
            if (state.windows.map { it.mode }.distinct().size > 1) {
                Text(stringResource(R.string.shell_windows_overlap))
            }
            state.windows.forEach { window ->
                WindowRow(window, { onEdit(window.id) }) { viewModel.saveWindow(window.copy(enabled = it)) }
            }

            val unused = Templates.filter { template -> state.windows.none(template::matches) }
            if (unused.isNotEmpty()) {
                Text(stringResource(R.string.shell_windows_quick), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    unused.forEach { TemplateChip(it, viewModel::saveWindow) }
                }
            }
            FilledTonalButton(onClick = { onEdit(NEW_WINDOW) }) { Text(stringResource(R.string.shell_windows_add)) }
        }
    }
}

@Composable
private fun TemplateChip(template: WindowTemplate, onAdd: (ScheduleWindow) -> Unit) {
    val name = stringResource(template.nameRes)
    AssistChip(
        onClick = { onAdd(ScheduleWindow(0, name, WindowMode.QUIET, template.startMinute, template.endMinute)) },
        label = {
            Text(
                stringResource(
                    R.string.shell_window_summary,
                    name,
                    windowTimesText(template.startMinute, template.endMinute),
                ),
            )
        },
    )
}

@Composable
private fun LockedAppRow(app: LockedApp, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(app.packageName)
        Spacer(Modifier.width(16.dp))
        Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        IconButton(onClick = onRemove) {
            Icon(Icons.Default.Close, stringResource(R.string.shell_apps_remove, app.label))
        }
    }
}

@Composable
private fun WindowRow(window: ScheduleWindow, onEdit: () -> Unit, onEnabled: (Boolean) -> Unit) {
    val mode = stringResource(
        if (window.mode == WindowMode.QUIET) R.string.shell_mode_quiet else R.string.shell_mode_free,
    )
    val editLabel = stringResource(R.string.shell_windows_edit, window.name)
    Card(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .clickable(onClickLabel = editLabel, onClick = onEdit)
                    .padding(16.dp),
            ) {
                RowText(window.name, windowTimesText(window.startMinute, window.endMinute))
                Text(
                    stringResource(R.string.shell_window_summary, mode, daysText(window.daysMask)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = window.enabled,
                onCheckedChange = onEnabled,
                modifier = Modifier.padding(end = 16.dp).semantics { contentDescription = window.name },
            )
        }
    }
}
