package com.bibletounlock.app.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.domain.Familiarity
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.ThemeMode
import com.bibletounlock.app.explain.ExplainPrompt
import com.bibletounlock.app.ui.checklist.AndroidPermissionReader
import com.bibletounlock.app.ui.reader.KeyForm
import com.bibletounlock.app.ui.theme.ColorBlock
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(onOpenApps: () -> Unit, onOpenChecklist: () -> Unit) {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = context.applicationContext
                app.appContainer.run {
                    SettingsViewModel(settings, reading, rules, lock, AndroidPermissionReader(app, usage), apiKeys)
                }
            }
        },
    )
    val loaded by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    Scaffold(
        topBar = { ShellTopBar(stringResource(R.string.shell_settings_title)) },
        // The outer scaffold already leaves room for the bottom bar.
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    ) { padding ->
        val state = loaded ?: return@Scaffold
        Column(
            Modifier
                .fillMaxSize()
                // Before the scrolling, so that nothing focused can end up behind the title.
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            LockingSection(state, viewModel::update, onOpenApps, onOpenChecklist)
            ReadingSection(state, viewModel::update)
            ExplainerSection(viewModel)
            MinutesSection(state.settings, viewModel::update)
            AppearanceSection(state.settings, viewModel::update)
            AboutSection()
        }
    }
}

private typealias Update = ((Settings) -> Settings) -> Unit

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionTitle(title, Modifier.padding(start = 4.dp, top = 24.dp, bottom = 10.dp))
    ColorBlock(Modifier.fillMaxWidth(), padding = PaddingValues(vertical = 8.dp), content = content)
}

@Composable
private fun LockingSection(
    state: SettingsUiState,
    update: Update,
    onOpenApps: () -> Unit,
    onOpenChecklist: () -> Unit,
) {
    Group(stringResource(R.string.shell_settings_locking)) {
        SwitchRow(
            label = stringResource(R.string.shell_settings_locking_switch),
            supporting = stringResource(
                when (state.locking) {
                    LockingSummary.OFF -> R.string.shell_settings_locking_off
                    LockingSummary.NO_APPS -> R.string.shell_settings_locking_no_apps
                    LockingSummary.BLOCKED -> R.string.shell_settings_locking_blocked
                    LockingSummary.ON -> R.string.shell_settings_locking_on
                },
            ),
            checked = state.settings.lockingEnabled,
        ) { on -> update { it.copy(lockingEnabled = on) } }
        LinkRow(stringResource(R.string.shell_settings_apps), null, onOpenApps)
        LinkRow(
            stringResource(R.string.shell_settings_checklist),
            stringResource(R.string.shell_settings_checklist_body),
            onOpenChecklist,
        )
    }
}

@Composable
private fun ReadingSection(state: SettingsUiState, update: Update) {
    val settings = state.settings
    Group(stringResource(R.string.shell_settings_reading)) {
        ChoiceSetting(
            title = stringResource(R.string.shell_settings_plan),
            options = state.plans,
            selected = state.plans.find { it.plan.id == settings.planId },
            label = { planTitle(it.plan) },
            supporting = { planEstimateText(it.estimatedDays, settings.dailyMinutes) },
        ) { choice -> update { it.copy(planId = choice.plan.id) } }
        ChoiceSetting(
            title = stringResource(R.string.shell_settings_daily),
            options = choicesWith(SettingChoices.dailyMinutes, settings.dailyMinutes),
            selected = settings.dailyMinutes,
            label = { dailyMinutesText(it) },
        ) { minutes -> update { it.copy(dailyMinutes = minutes) } }
        ChoiceSetting(
            title = stringResource(R.string.shell_settings_familiarity),
            options = Familiarity.entries,
            selected = settings.familiarity,
            label = { stringResource(it.labelRes) },
        ) { level -> update { it.copy(familiarity = level) } }
    }
}

@Composable
private fun ExplainerSection(viewModel: SettingsViewModel) {
    val ready by viewModel.explainerReady.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    Group(stringResource(R.string.explain_settings_title, ExplainPrompt.NAME)) {
        LinkRow(
            stringResource(R.string.explain_key_label),
            ready?.let { stringResource(if (it) R.string.explain_settings_on else R.string.explain_settings_off) },
        ) { open = true }
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.explain_key_label)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                KeyForm { input -> viewModel.saveApiKey(input).also { saved -> if (saved) open = false } }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.shell_cancel)) } },
        dismissButton = if (ready == true) {
            {
                TextButton(onClick = { viewModel.removeApiKey(); open = false }) {
                    Text(stringResource(R.string.explain_settings_remove))
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun MinutesSection(settings: Settings, update: Update) {
    Group(stringResource(R.string.shell_settings_minutes)) {
        ChoiceSetting(
            title = stringResource(R.string.shell_settings_reward),
            options = choicesWith(SettingChoices.rewardMinutes, settings.rewardMinutes),
            selected = settings.rewardMinutes,
            label = { minutesText(it) },
        ) { minutes -> update { it.copy(rewardMinutes = minutes) } }
        ChoiceSetting(
            title = stringResource(R.string.shell_settings_cap),
            options = choicesWith(SettingChoices.bankCapMinutes, settings.bankCapMinutes),
            selected = settings.bankCapMinutes,
            label = { minutesText(it) },
        ) { minutes -> update { it.copy(bankCapMinutes = minutes) } }
        ChoiceSetting(
            title = stringResource(R.string.shell_settings_peeks),
            options = choicesWith(SettingChoices.peeksPerDay, settings.peeksPerDay),
            selected = settings.peeksPerDay,
            label = { pluralStringResource(R.plurals.shell_peeks, it, it) },
            note = pluralStringResource(R.plurals.shell_settings_peeks_body, settings.peekMinutes, settings.peekMinutes),
        ) { count -> update { it.copy(peeksPerDay = count) } }
        ChoiceSetting(
            title = stringResource(R.string.shell_settings_pause),
            options = choicesWith(SettingChoices.pauseSeconds, settings.pauseSeconds),
            selected = settings.pauseSeconds,
            label = { pluralStringResource(R.plurals.shell_seconds, it, it) },
        ) { seconds -> update { it.copy(pauseSeconds = seconds) } }
    }
}

@Composable
private fun AppearanceSection(settings: Settings, update: Update) {
    Group(stringResource(R.string.shell_settings_appearance)) {
        ChoiceSetting(
            title = stringResource(R.string.shell_settings_theme),
            options = ThemeMode.entries,
            selected = settings.themeMode,
            label = { stringResource(it.labelRes) },
        ) { mode -> update { it.copy(themeMode = mode) } }
        if (Build.VERSION.SDK_INT >= 31) {
            SwitchRow(stringResource(R.string.shell_settings_dynamic), null, settings.dynamicColor) { on ->
                update { it.copy(dynamicColor = on) }
            }
        }
        TextSizeSetting(settings.textScale) { scale -> update { it.copy(textScale = scale) } }
    }
}

@Composable
private fun TextSizeSetting(saved: Float, onSave: (Float) -> Unit) {
    var scale by remember(saved) { mutableFloatStateOf(saved) }
    val title = stringResource(R.string.shell_settings_text_size)
    val percent = stringResource(R.string.shell_settings_text_percent, (scale * 100).roundToInt())
    val base = MaterialTheme.typography.bodyLarge
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        RowText(title, percent)
        Slider(
            value = scale,
            onValueChange = { scale = snapTextScale(it) },
            onValueChangeFinished = { onSave(scale) },
            valueRange = 0.8f..1.6f,
            steps = 7,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.semantics { contentDescription = title },
        )
        Text(
            stringResource(R.string.shell_settings_text_sample),
            style = base.copy(fontSize = base.fontSize * scale, lineHeight = base.lineHeight * scale),
        )
    }
}

@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val version = remember {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    Group(stringResource(R.string.shell_settings_about)) {
        val spaced = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
        RowText(stringResource(R.string.shell_about_privacy_title), stringResource(R.string.shell_about_privacy, ExplainPrompt.NAME), spaced)
        RowText(stringResource(R.string.shell_about_bible_title), stringResource(R.string.shell_about_bible), spaced)
        RowText(stringResource(R.string.shell_about_intros_title), stringResource(R.string.shell_about_intros), spaced)
        Text(
            stringResource(R.string.shell_about_version, version),
            spaced,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SwitchRow(label: String, supporting: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(label, supporting, Modifier.weight(1f).padding(end = 16.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun LinkRow(label: String, supporting: String?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(label, supporting, Modifier.weight(1f))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A row showing the current value that opens a single-choice dialog. */
@Composable
private fun <T : Any> ChoiceSetting(
    title: String,
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    supporting: (@Composable (T) -> String)? = null,
    note: String? = null,
    onSelect: (T) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    LinkRow(title, selected?.let { label(it) }) { open = true }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (note != null) Text(note)
                options.forEach { option ->
                    ChoiceRow(label(option), option == selected, supporting?.invoke(option)) {
                        onSelect(option)
                        open = false
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.shell_cancel)) }
        },
    )
}
