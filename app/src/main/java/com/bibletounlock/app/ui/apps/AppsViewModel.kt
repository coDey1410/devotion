package com.bibletounlock.app.ui.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bibletounlock.app.domain.AddAppResult
import com.bibletounlock.app.domain.LockController
import com.bibletounlock.app.domain.LockedApp
import com.bibletounlock.app.domain.RulesRepository
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.UsageReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AppsUiState(
    val lockedApps: List<LockedApp>,
    val windows: List<ScheduleWindow>,
    val lockingEnabled: Boolean,
)

class AppsViewModel(
    private val rules: RulesRepository,
    private val usage: UsageReader,
    private val settings: SettingsRepository,
    private val lock: LockController,
) : ViewModel() {
    /** Null until loaded. */
    val state: StateFlow<AppsUiState?> =
        combine(rules.lockedApps, rules.windows, settings.settings) { apps, windows, current ->
            AppsUiState(apps, windows, current.lockingEnabled)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _available = MutableStateFlow<List<RankedApp>?>(null)
    val available: StateFlow<List<RankedApp>?> = _available

    private val _limitReached = MutableStateFlow(false)
    val limitReached: StateFlow<Boolean> = _limitReached

    init {
        viewModelScope.launch { _available.value = rankApps(usage.lockableApps(), usage.last7Days()) }
    }

    fun toggle(app: RankedApp) {
        val locked = state.value?.lockedApps.orEmpty().any { it.packageName == app.packageName }
        if (locked) remove(app.packageName) else add(app)
    }

    private fun add(app: RankedApp) {
        viewModelScope.launch {
            _limitReached.value = rules.addApp(app.packageName, app.label) == AddAppResult.LimitReached
            lock.sync()
        }
    }

    fun remove(packageName: String) = change {
        rules.removeApp(packageName)
        _limitReached.value = false
    }

    fun clearLimitMessage() { _limitReached.value = false }

    fun saveWindow(window: ScheduleWindow) = change { rules.saveWindow(window) }

    fun deleteWindow(id: Long) = change { rules.deleteWindow(id) }

    fun turnLockingOn() = change { settings.update { it.copy(lockingEnabled = true) } }

    private fun change(block: suspend () -> Unit) {
        viewModelScope.launch {
            block()
            lock.sync()
        }
    }
}
