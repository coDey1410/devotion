package com.bibletounlock.app.ui.onboarding

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bibletounlock.app.R
import com.bibletounlock.app.domain.AppUsage
import com.bibletounlock.app.domain.Familiarity
import com.bibletounlock.app.domain.FreeTier
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.ui.apps.AppSearchField
import com.bibletounlock.app.ui.apps.LimitText
import com.bibletounlock.app.ui.apps.RankedApp
import com.bibletounlock.app.ui.apps.appChoices
import com.bibletounlock.app.ui.checklist.openAppDetails
import com.bibletounlock.app.ui.checklist.openOverlaySettings
import com.bibletounlock.app.ui.checklist.openUsageAccess
import com.bibletounlock.app.ui.checklist.rememberNotificationRequest
import com.bibletounlock.app.ui.home.durationText
import com.bibletounlock.app.ui.settings.ChoiceRow
import com.bibletounlock.app.ui.settings.RowText
import com.bibletounlock.app.ui.settings.SectionTitle
import com.bibletounlock.app.ui.settings.SettingChoices
import com.bibletounlock.app.ui.settings.dailyMinutesText
import com.bibletounlock.app.ui.settings.labelRes
import com.bibletounlock.app.ui.settings.planEstimateText
import com.bibletounlock.app.ui.settings.planTitle
import com.bibletounlock.app.ui.theme.ColorBlock
import com.bibletounlock.app.ui.theme.FatBar

private const val MAX_BARS = 8

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
}

@Composable
private fun StepColumn(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Title(title)
        content()
    }
}

@Composable
fun WelcomeStep() = StepColumn(stringResource(R.string.shell_onb_welcome_title)) {
    val reward = Settings().rewardMinutes
    Text(stringResource(R.string.shell_onb_welcome_body), style = MaterialTheme.typography.bodyLarge)
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LoopBlock(R.string.shell_onb_loop_1_title, stringResource(R.string.shell_onb_loop_1_body), colors.primaryContainer, colors.onPrimaryContainer)
        LoopBlock(
            R.string.shell_onb_loop_2_title, pluralStringResource(R.plurals.shell_onb_loop_2_body, reward, reward),
            colors.secondaryContainer, colors.onSecondaryContainer,
        )
        LoopBlock(R.string.shell_onb_loop_3_title, stringResource(R.string.shell_onb_loop_3_body), colors.tertiaryContainer, colors.onTertiaryContainer)
    }
}

@Composable
private fun LoopBlock(@StringRes title: Int, body: String, color: Color, contentColor: Color) {
    ColorBlock(Modifier.fillMaxWidth(), color, contentColor) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
        Text(body, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun UsageAccessStep(granted: Boolean) = StepColumn(stringResource(R.string.shell_onb_usage_title)) {
    val context = LocalContext.current
    var failed by rememberSaveable { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.shell_onb_usage_body), style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(R.string.shell_onb_usage_privacy))
    if (granted) {
        Text(stringResource(R.string.shell_onb_usage_granted), style = MaterialTheme.typography.titleMedium)
    } else {
        Text(stringResource(R.string.shell_onb_usage_how, stringResource(R.string.app_name)))
        Button(
            onClick = {
                failed = !context.openUsageAccess()
                tried = true
            },
        ) { Text(stringResource(R.string.shell_onb_usage_open)) }
        if (failed) Text(stringResource(R.string.shell_check_open_failed))
        // Sideloaded installs may find the switch disabled until restricted settings are allowed.
        if (tried && Build.VERSION.SDK_INT >= 33) {
            Text(stringResource(R.string.shell_check_restricted))
            TextButton(onClick = { failed = !context.openAppDetails() }) {
                Text(stringResource(R.string.shell_check_app_info))
            }
        }
    }
}

@Composable
fun UsageResultsStep(usage: List<AppUsage>?) = StepColumn(stringResource(R.string.shell_onb_results_title)) {
    if (usage == null) {
        Text(stringResource(R.string.shell_onb_results_loading))
        return@StepColumn
    }
    val bars = usageBars(usage, MAX_BARS)
    if (bars.isEmpty()) {
        Text(stringResource(R.string.shell_onb_results_empty))
        return@StepColumn
    }
    val resources = LocalResources.current
    Text(stringResource(R.string.shell_onb_results_body))
    Text(
        stringResource(R.string.shell_onb_results_average, resources.durationText(combinedDailyAverageSeconds(bars))),
        style = MaterialTheme.typography.titleMedium,
    )
    bars.forEach { bar ->
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RowText(
                bar.app.label,
                stringResource(
                    R.string.shell_onb_results_row,
                    resources.durationText(bar.app.totalMillisLast7Days / 1000),
                    resources.durationText(bar.dailyAverageSeconds),
                ),
            )
            FatBar(bar.fraction)
        }
    }
}

@Composable
fun ChooseAppsStep(state: OnboardingUiState, onToggle: (RankedApp) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val limit = FreeTier.MAX_LOCKED_APPS
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Title(stringResource(R.string.shell_onb_apps_title))
                Text(pluralStringResource(R.plurals.shell_onb_apps_body, limit, limit))
                Text(
                    stringResource(
                        if (state.usage.isNullOrEmpty()) {
                            if (state.permissions.usageAccess) R.string.shell_onb_apps_by_name
                            else R.string.shell_onb_apps_no_usage
                        } else {
                            R.string.shell_onb_apps_sorted
                        },
                    ),
                )
                AppSearchField(query, { query = it })
                Text(
                    stringResource(R.string.shell_apps_count, state.selected.size, limit),
                    style = MaterialTheme.typography.labelLarge,
                )
                if (state.limitReached) LimitText()
            }
        }
        appChoices(state.apps, query, state.selected, onToggle)
    }
}

@Composable
fun FamiliarityStep(selected: Familiarity, onSelect: (Familiarity) -> Unit) =
    StepColumn(stringResource(R.string.shell_onb_familiarity_title)) {
        Text(stringResource(R.string.shell_onb_familiarity_body))
        Column {
            Familiarity.entries.forEach { level ->
                ChoiceRow(stringResource(level.labelRes), level == selected) { onSelect(level) }
            }
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanStep(state: OnboardingUiState, onMinutes: (Int) -> Unit, onPlan: (String) -> Unit) =
    StepColumn(stringResource(R.string.shell_onb_plan_title)) {
        SectionTitle(stringResource(R.string.shell_onb_plan_time))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingChoices.dailyMinutes.forEach { minutes ->
                FilterChip(
                    selected = minutes == state.dailyMinutes,
                    onClick = { onMinutes(minutes) },
                    label = { Text(dailyMinutesText(minutes)) },
                )
            }
        }
        SectionTitle(stringResource(R.string.shell_onb_plan_choose))
        Column {
            state.plans.forEach { choice ->
                ChoiceRow(
                    planTitle(choice.plan),
                    choice.plan.id == state.planId,
                    planEstimateText(choice.estimatedDays, state.dailyMinutes),
                ) { onPlan(choice.plan.id) }
            }
        }
    }

@Composable
fun FinishStep(state: OnboardingUiState, onChanged: () -> Unit) =
    StepColumn(stringResource(R.string.shell_onb_finish_title)) {
        val context = LocalContext.current
        var failed by rememberSaveable { mutableStateOf(false) }
        val requestNotifications = rememberNotificationRequest(onChanged)
        if (!state.permissions.usageAccess) {
            PermissionCard(
                title = stringResource(R.string.shell_onb_usage_title),
                body = stringResource(R.string.shell_onb_usage_body),
                granted = false,
                action = stringResource(R.string.shell_onb_usage_open),
            ) { failed = !context.openUsageAccess() }
        }
        PermissionCard(
            title = stringResource(R.string.shell_onb_overlay_title),
            body = stringResource(R.string.shell_onb_overlay_body),
            granted = state.permissions.overlay,
            action = stringResource(R.string.shell_onb_overlay_open),
        ) { failed = !context.openOverlaySettings() }
        PermissionCard(
            title = stringResource(R.string.shell_onb_notif_title),
            body = stringResource(R.string.shell_onb_notif_body),
            granted = state.permissions.notifications,
            action = stringResource(R.string.shell_onb_notif_allow),
            onOpen = requestNotifications,
        )
        if (failed) Text(stringResource(R.string.shell_check_open_failed))
        Text(
            when (state.outcome) {
                LockingOutcome.ON -> stringResource(
                    R.string.shell_onb_ready,
                    state.selectedLabels.joinToString(stringResource(R.string.shell_list_separator)),
                )
                LockingOutcome.MISSING_PERMISSION -> stringResource(R.string.shell_onb_off_permissions)
                LockingOutcome.NO_APPS -> stringResource(R.string.shell_onb_off_no_apps)
            },
            style = MaterialTheme.typography.titleMedium,
        )
    }

@Composable
private fun PermissionCard(title: String, body: String, granted: Boolean, action: String, onOpen: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RowText(title, body)
            if (granted) {
                Text(
                    stringResource(R.string.shell_granted),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                FilledTonalButton(onClick = onOpen) { Text(action) }
            }
        }
    }
}
