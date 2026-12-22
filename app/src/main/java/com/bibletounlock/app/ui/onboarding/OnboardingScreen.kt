package com.bibletounlock.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import com.bibletounlock.app.ui.theme.BigButton
import com.bibletounlock.app.ui.theme.FatBar

@OptIn(ExperimentalMaterial3Api::class)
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
                TopAppBar(
                    title = {
                        Text(
                            stringResource(R.string.shell_onb_progress, state.stepNumber, state.steps.size),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    },
                    navigationIcon = {
                        if (canGoBack) {
                            IconButton(onClick = viewModel::back) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.shell_back))
                            }
                        }
                    },
                )
                FatBar(state.stepNumber.toFloat() / state.steps.size, Modifier.padding(horizontal = 24.dp))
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
        AnimatedContent(
            targetState = state.step,
            transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(320)) { it / 4 * way } + fadeIn(tween(320))) togetherWith
                    (slideOutHorizontally(tween(320)) { -it / 4 * way } + fadeOut(tween(160)))
            },
            label = "step",
            modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
        ) { step ->
            when (step) {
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
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp)) {
            val full = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            when (state.step) {
                OnboardingStep.WELCOME -> BigButton(stringResource(R.string.shell_onb_start), onNext)
                OnboardingStep.USAGE_ACCESS ->
                    if (state.permissions.usageAccess) {
                        BigButton(stringResource(R.string.shell_next), onNext)
                    } else {
                        TextButton(onNext, full) { Text(stringResource(R.string.shell_not_now)) }
                    }
                OnboardingStep.CHOOSE_APPS ->
                    if (state.selected.isEmpty()) {
                        TextButton(onNext, full) { Text(stringResource(R.string.shell_onb_apps_skip)) }
                    } else {
                        BigButton(stringResource(R.string.shell_next), onNext)
                    }
                OnboardingStep.FINISH -> {
                    BigButton(stringResource(R.string.shell_onb_read_now), { onFinish(true) }, enabled = !state.finishing)
                    TextButton({ onFinish(false) }, full, enabled = !state.finishing) {
                        Text(stringResource(R.string.shell_onb_go_home))
                    }
                }
                else -> BigButton(stringResource(R.string.shell_next), onNext)
            }
        }
    }
}
