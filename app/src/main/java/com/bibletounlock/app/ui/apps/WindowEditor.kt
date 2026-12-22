package com.bibletounlock.app.ui.apps

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bibletounlock.app.R
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.WindowMode
import com.bibletounlock.app.ui.settings.ChoiceRow
import com.bibletounlock.app.ui.settings.SectionTitle
import com.bibletounlock.app.ui.settings.ShellTopBar
import java.time.format.TextStyle

private const val PICK_NONE = 0
private const val PICK_START = 1
private const val PICK_END = 2

/** Edits a copy of [initial]; an id of 0 means a new window. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WindowEditor(
    initial: ScheduleWindow,
    onSave: (ScheduleWindow) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var mode by rememberSaveable { mutableStateOf(initial.mode) }
    var start by rememberSaveable { mutableIntStateOf(initial.startMinute) }
    var end by rememberSaveable { mutableIntStateOf(initial.endMinute) }
    var days by rememberSaveable { mutableIntStateOf(initial.daysMask) }
    var picking by rememberSaveable { mutableIntStateOf(PICK_NONE) }
    val isNew = initial.id == 0L
    val locale = currentLocale()
    val defaultName = stringResource(if (mode == WindowMode.QUIET) R.string.shell_mode_quiet else R.string.shell_mode_free)
    BackHandler(onBack = onClose)

    Scaffold(
        topBar = {
            ShellTopBar(stringResource(if (isNew) R.string.shell_editor_new else R.string.shell_editor_edit), onClose)
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text(stringResource(R.string.shell_editor_name)) },
                placeholder = { Text(defaultName) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            ChoiceRow(
                stringResource(R.string.shell_mode_quiet),
                mode == WindowMode.QUIET,
                stringResource(R.string.shell_mode_quiet_body),
            ) { mode = WindowMode.QUIET }
            ChoiceRow(
                stringResource(R.string.shell_mode_free),
                mode == WindowMode.FREE,
                stringResource(R.string.shell_mode_free_body),
            ) { mode = WindowMode.FREE }
            OutlinedButton(onClick = { picking = PICK_START }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.shell_editor_start, timeText(start)))
            }
            OutlinedButton(onClick = { picking = PICK_END }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.shell_editor_end, timeText(end)))
            }
            SectionTitle(stringResource(R.string.shell_editor_days))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                weekFor(locale).forEach { day ->
                    val fullName = day.getDisplayName(TextStyle.FULL, locale)
                    FilterChip(
                        selected = days and day.bit() != 0,
                        onClick = { days = toggleDay(days, day) },
                        label = {
                            Text(
                                day.getDisplayName(TextStyle.SHORT, locale),
                                Modifier.semantics { contentDescription = fullName },
                            )
                        },
                    )
                }
            }
            Text(
                stringResource(R.string.shell_window_summary, windowTimesText(start, end), daysText(days)),
                style = MaterialTheme.typography.titleMedium,
            )
            if (start == end) {
                Text(stringResource(R.string.shell_window_full_day_note))
            } else if (crossesMidnight(start, end) && end != 0) {
                Text(stringResource(R.string.shell_window_midnight_note))
            }
            if (days == 0) {
                Text(stringResource(R.string.shell_editor_days_required), color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim().ifEmpty { defaultName },
                            mode = mode,
                            startMinute = start,
                            endMinute = end,
                            daysMask = days,
                        ),
                    )
                },
                enabled = days != 0,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.shell_save)) }
            if (!isNew) {
                TextButton(onClick = onDelete, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.shell_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (picking != PICK_NONE) {
        val pickingStart = picking == PICK_START
        TimeDialog(
            title = stringResource(
                if (pickingStart) R.string.shell_editor_pick_start else R.string.shell_editor_pick_end,
            ),
            minuteOfDay = if (pickingStart) start else end,
            onPicked = {
                if (pickingStart) start = it else end = it
                picking = PICK_NONE
            },
            onDismiss = { picking = PICK_NONE },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(title: String, minuteOfDay: Int, onPicked: (Int) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(
        initialHour = minuteOfDay / 60,
        initialMinute = minuteOfDay % 60,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )
    // The dial does not fit short screens such as a phone held sideways.
    val compact = LocalConfiguration.current.screenHeightDp < 560
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (compact) TimeInput(state) else TimePicker(state)
            }
        },
        confirmButton = {
            TextButton(onClick = { onPicked(state.hour * 60 + state.minute) }) {
                Text(stringResource(R.string.shell_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.shell_cancel)) } },
    )
}
