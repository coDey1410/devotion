package com.bibletounlock.app.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bibletounlock.app.domain.AppUsage
import com.bibletounlock.app.domain.Familiarity
import com.bibletounlock.app.domain.FreeTier
import com.bibletounlock.app.domain.InstalledApp
import com.bibletounlock.app.domain.LockController
import com.bibletounlock.app.domain.ReadingRepository
import com.bibletounlock.app.domain.RulesRepository
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.UsageReader
import com.bibletounlock.app.ui.apps.RankedApp
import com.bibletounlock.app.ui.apps.rankApps
import com.bibletounlock.app.ui.apps.toggleSelection
import com.bibletounlock.app.ui.checklist.PermissionReader
import com.bibletounlock.app.ui.checklist.PermissionStatus
import com.bibletounlock.app.ui.settings.PlanChoice
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val step: OnboardingStep,
    val permissions: PermissionStatus,
    /** Null while loading. */
    val usage: List<AppUsage>? = null,
    /** Null while loading. */
    val apps: List<RankedApp>? = null,
    val selected: List<String>,
    val limitReached: Boolean = false,
    val familiarity: Familiarity,
    val dailyMinutes: Int,
    val planId: String,
    val plans: List<PlanChoice> = emptyList(),
    val finishing: Boolean = false,
) {
    val steps get() = onboardingSteps(permissions.usageAccess)
    val stepNumber get() = steps.indexOf(step) + 1
    val selectedLabels get() = selected.map { id -> apps?.find { it.packageName == id }?.label ?: id }
    val outcome get() = lockingOutcome(permissions.canLock, selected.size)
}

/** Answers live in [saved] until the end, so rotation and process death lose nothing. */
class OnboardingViewModel(
    private val saved: SavedStateHandle,
    private val usage: UsageReader,
    private val reading: ReadingRepository,
    private val rules: RulesRepository,
    private val settings: SettingsRepository,
    private val lock: LockController,
    private val permissionReader: PermissionReader,
) : ViewModel() {
    private val _state = MutableStateFlow(restore())
    val state: StateFlow<OnboardingUiState> = _state

    private var installed: List<InstalledApp>? = null
    private var usageJob: Job? = null
    private var plansJob: Job? = null

    init {
        loadUsage()
        loadPlans()
    }

    private fun restore(): OnboardingUiState {
        val defaults = Settings()
        val permissions = permissionReader.read()
        val step = saved.get<String>(STEP)?.let(OnboardingStep::valueOf) ?: OnboardingStep.WELCOME
        return OnboardingUiState(
            step = validStep(step, permissions.usageAccess),
            permissions = permissions,
            selected = saved.get<ArrayList<String>>(SELECTED).orEmpty(),
            familiarity = saved.get<String>(FAMILIARITY)?.let(Familiarity::valueOf) ?: defaults.familiarity,
            dailyMinutes = saved.get<Int>(DAILY) ?: defaults.dailyMinutes,
            planId = saved.get<String>(PLAN) ?: defaults.planId,
        )
    }

    /** Called on every resume, since permissions are granted outside the app. */
    fun refresh() {
        val before = _state.value.permissions
        val now = permissionReader.read()
        if (now == before) return
        change { it.copy(permissions = now, step = validStep(it.step, now.usageAccess)) }
        if (now.usageAccess != before.usageAccess) loadUsage()
    }

    fun next() = change { it.copy(step = stepAfter(it.step, it.permissions.usageAccess), limitReached = false) }

    fun back() = change {
        it.copy(step = stepBefore(it.step, it.permissions.usageAccess) ?: it.step, limitReached = false)
    }

    fun toggleApp(app: RankedApp) = change {
        val result = toggleSelection(it.selected, app.packageName, FreeTier.MAX_LOCKED_APPS)
        it.copy(selected = result.selected, limitReached = result.limitReached)
    }

    fun setFamiliarity(value: Familiarity) = change { it.copy(familiarity = value) }

    fun setPlan(id: String) = change { it.copy(planId = id) }

    fun setDailyMinutes(minutes: Int) {
        change { it.copy(dailyMinutes = minutes) }
        loadPlans()
    }

    /** Saves everything, then calls [onSaved] on the main thread. */
    fun finish(onSaved: () -> Unit) {
        if (_state.value.finishing) return
        refresh()
        change { it.copy(finishing = true) }
        val answers = _state.value
        viewModelScope.launch {
            answers.selected.zip(answers.selectedLabels).forEach { (id, label) -> rules.addApp(id, label) }
            settings.update {
                it.copy(
                    onboardingDone = true,
                    familiarity = answers.familiarity,
                    dailyMinutes = answers.dailyMinutes,
                    planId = answers.planId,
                    lockingEnabled = answers.outcome == LockingOutcome.ON,
                )
            }
            lock.sync()
            onSaved()
        }
    }

    private fun loadUsage() {
        usageJob?.cancel()
        usageJob = viewModelScope.launch {
            _state.update { it.copy(usage = null) }
            val totals = usage.last7Days()
            _state.update { it.copy(usage = totals) }
            val apps = installed ?: usage.lockableApps().also { installed = it }
            _state.update { it.copy(apps = rankApps(apps, totals)) }
        }
    }

    private fun loadPlans() {
        val minutes = _state.value.dailyMinutes
        plansJob?.cancel()
        plansJob = viewModelScope.launch {
            val plans = reading.plans().map { PlanChoice(it, reading.estimateDays(it, minutes)) }
            _state.update { it.copy(plans = plans) }
        }
    }

    private fun change(transform: (OnboardingUiState) -> OnboardingUiState) {
        _state.update(transform)
        val state = _state.value
        saved[STEP] = state.step.name
        saved[SELECTED] = ArrayList(state.selected)
        saved[FAMILIARITY] = state.familiarity.name
        saved[DAILY] = state.dailyMinutes
        saved[PLAN] = state.planId
    }

    private companion object {
        const val STEP = "step"
        const val SELECTED = "selected"
        const val FAMILIARITY = "familiarity"
        const val DAILY = "daily"
        const val PLAN = "plan"
    }
}
