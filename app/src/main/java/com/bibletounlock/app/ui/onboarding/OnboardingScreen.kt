package com.bibletounlock.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.ui.checklist.AndroidPermissionReader
import com.bibletounlock.app.ui.settings.ShellTopBar

@Composable
fun OnboardingScreen(onDone: (startReading: Boolean) -> Unit) {
    val context = LocalContext.current
    val viewModel: OnboardingViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = context.applicationContext
                val saved = createSavedStateHandle()
                app.appContainer.run {
                    OnboardingViewModel(
                        saved, usage, reading, rules, settings, lock, AndroidPermissionReader(app, usage),
                    )
                }
            }
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    val canGoBack = state.step != OnboardingStep.WELCOME
    BackHandler(enabled = canGoBack, onBack = viewModel::back)

    Scaffold(
        topBar = {
            Column {
                ShellTopBar(
                    stringResource(R.string.shell_onb_progress, state.stepNumber, state.steps.size),
                    if (canGoBack) viewModel::back else null,
                )
                // The title already says this in words.
                LinearProgressIndicator(
                    progress = { state.stepNumber.toFloat() / state.steps.size },
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                )
            }
        },
        bottomBar = {
            Actions(
                state = state,
                onNext = viewModel::next,
                onFinish = { startReading -> viewModel.finish { onDone(startReading) } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            when (state.step) {
                OnboardingStep.WELCOME -> WelcomeStep()
                OnboardingStep.USAGE_ACCESS -> UsageAccessStep(state.permissions.usageAccess)
                OnboardingStep.USAGE_RESULTS -> UsageResultsStep(state.usage)
                OnboardingStep.CHOOSE_APPS -> ChooseAppsStep(state, viewModel::toggleApp)
                OnboardingStep.FAMILIARITY -> FamiliarityStep(state.familiarity, viewModel::setFamiliarity)
                OnboardingStep.PLAN -> PlanStep(state, viewModel::setDailyMinutes, viewModel::setPlan)
                OnboardingStep.FINISH -> FinishStep(state, viewModel::refresh)
            }
        }
    }
}

@Composable
private fun Actions(state: OnboardingUiState, onNext: () -> Unit, onFinish: (Boolean) -> Unit) {
    Surface {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            val full = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            when (state.step) {
                OnboardingStep.WELCOME -> Button(onNext, full) { Text(stringResource(R.string.shell_onb_start)) }
                OnboardingStep.USAGE_ACCESS ->
                    if (state.permissions.usageAccess) {
                        Button(onNext, full) { Text(stringResource(R.string.shell_next)) }
                    } else {
                        TextButton(onNext, full) { Text(stringResource(R.string.shell_not_now)) }
                    }
                OnboardingStep.CHOOSE_APPS ->
                    if (state.selected.isEmpty()) {
                        TextButton(onNext, full) { Text(stringResource(R.string.shell_onb_apps_skip)) }
                    } else {
                        Button(onNext, full) { Text(stringResource(R.string.shell_next)) }
                    }
                OnboardingStep.FINISH -> {
                    Button({ onFinish(true) }, full, enabled = !state.finishing) {
                        Text(stringResource(R.string.shell_onb_read_now))
                    }
                    TextButton({ onFinish(false) }, full, enabled = !state.finishing) {
                        Text(stringResource(R.string.shell_onb_go_home))
                    }
                }
                else -> Button(onNext, full) { Text(stringResource(R.string.shell_next)) }
            }
        }
    }
}
