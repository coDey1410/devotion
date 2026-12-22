package com.bibletounlock.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bibletounlock.app.domain.LockController
import com.bibletounlock.app.domain.ReadingPlan
import com.bibletounlock.app.domain.ReadingRepository
import com.bibletounlock.app.domain.RulesRepository
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.ui.checklist.PermissionReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlanChoice(val plan: ReadingPlan, val estimatedDays: Int)

data class SettingsUiState(val settings: Settings, val plans: List<PlanChoice>, val locking: LockingSummary)

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val reading: ReadingRepository,
    rules: RulesRepository,
    private val lock: LockController,
    private val permissionReader: PermissionReader,
) : ViewModel() {
    private val permissions = MutableStateFlow(permissionReader.read())

    /** Null until loaded. */
    val state: StateFlow<SettingsUiState?> = combine(
        settings.settings, rules.lockedApps, permissions, flow { emit(reading.plans()) },
    ) { current, apps, granted, plans ->
        SettingsUiState(
            settings = current,
            plans = plans.map { PlanChoice(it, reading.estimateDays(it, current.dailyMinutes)) },
            locking = lockingSummary(current, granted.canLock, apps.isNotEmpty()),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refresh() { permissions.value = permissionReader.read() }

    fun update(transform: (Settings) -> Settings) {
        viewModelScope.launch {
            settings.update(transform)
            lock.sync()
        }
    }
}
