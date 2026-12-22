package com.bibletounlock.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bibletounlock.app.domain.BibleRepository
import com.bibletounlock.app.domain.Clock
import com.bibletounlock.app.domain.DailyVerse
import com.bibletounlock.app.domain.LedgerEntry
import com.bibletounlock.app.domain.LockController
import com.bibletounlock.app.domain.LockedApp
import com.bibletounlock.app.domain.MinuteBank
import com.bibletounlock.app.domain.PlanStatus
import com.bibletounlock.app.domain.ReadingPlan
import com.bibletounlock.app.domain.ReadingRepository
import com.bibletounlock.app.domain.RulesRepository
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.ui.apps.activeModes
import com.bibletounlock.app.ui.checklist.PermissionReader
import com.bibletounlock.app.ui.checklist.PermissionStatus
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val balanceSeconds: Long,
    val bankCapMinutes: Int,
    val peeksLeft: Int,
    val rewardMinutes: Int,
    val plan: PlanStatus,
    val otherPlans: List<ReadingPlan>,
    val streakDays: Int,
    val verse: DailyVerse?,
    val lockedApps: List<LockedApp>,
    val lockState: AppLockState,
    val notice: HomeNotice,
    val activity: List<ActivityRow>,
    val now: Long,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val bible: BibleRepository,
    private val reading: ReadingRepository,
    private val rules: RulesRepository,
    private val settings: SettingsRepository,
    private val bank: MinuteBank,
    private val lock: LockController,
    private val permissionReader: PermissionReader,
    private val clock: Clock,
) : ViewModel() {
    private data class Rules(val settings: Settings, val apps: List<LockedApp>, val windows: List<ScheduleWindow>)
    private data class Bank(val balance: Long, val peeks: Int, val recent: List<LedgerEntry>)
    private data class Reading(val plan: PlanStatus, val streak: Int, val verse: DailyVerse?, val plans: List<ReadingPlan>)
    private data class Live(val now: Long, val permissions: PermissionStatus, val running: Boolean, val settled: Boolean)

    private val permissions = MutableStateFlow(permissionReader.read())
    private val settled = MutableStateFlow(false)
    private var refreshJob: Job? = null

    private val ticks: Flow<Long> = flow {
        while (true) {
            emit(clock.now())
            delay(TICK_MILLIS)
        }
    }

    private val verse = ticks.map { localTime(it).toLocalDate().toString() }
        .distinctUntilChanged()
        .mapLatest { bible.dailyVerse(it) as DailyVerse? }

    /** Null until loaded. */
    val state: StateFlow<HomeUiState?> = combine(
        combine(settings.settings, rules.lockedApps, rules.windows, ::Rules),
        combine(bank.balanceSeconds, bank.peeksLeftToday, bank.recent(LEDGER_ENTRIES), ::Bank),
        combine(reading.planStatus, reading.streakDays, verse, flow { emit(reading.plans()) }, ::Reading),
        combine(ticks, permissions, lock.running, settled, ::Live),
        ::toUiState,
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun toUiState(rules: Rules, bank: Bank, reading: Reading, live: Live): HomeUiState {
        val time = localTime(live.now)
        return HomeUiState(
            balanceSeconds = bank.balance,
            bankCapMinutes = rules.settings.bankCapMinutes,
            peeksLeft = bank.peeks,
            rewardMinutes = rules.settings.rewardMinutes,
            plan = reading.plan,
            otherPlans = reading.plans.filter { it.id != reading.plan.plan.id },
            streakDays = reading.streak,
            verse = reading.verse,
            lockedApps = rules.apps,
            lockState = appLockState(
                lockingEnabled = rules.settings.lockingEnabled,
                working = live.permissions.canLock && (live.running || !live.settled),
                activeModes = activeModes(rules.windows, time.dayOfWeek, time.hour * 60 + time.minute),
                balanceSeconds = bank.balance,
            ),
            notice = homeNotice(
                lockingEnabled = rules.settings.lockingEnabled,
                hasLockedApps = rules.apps.isNotEmpty(),
                permissions = live.permissions,
                running = live.running,
                serviceSettled = live.settled,
            ),
            activity = summariseActivity(bank.recent, ACTIVITY_ROWS),
            now = live.now,
        )
    }

    /** Called on resume and by "Start again". */
    fun refresh() {
        permissions.value = permissionReader.read()
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            settled.value = false
            lock.sync()
            delay(SETTLE_MILLIS)
            settled.value = true
        }
    }

    fun turnLockingOn() {
        viewModelScope.launch {
            settings.update { it.copy(lockingEnabled = true) }
            refresh()
        }
    }

    fun choosePlan(plan: ReadingPlan) {
        viewModelScope.launch { settings.update { it.copy(planId = plan.id) } }
    }

    private fun localTime(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

    private companion object {
        const val TICK_MILLIS = 15_000L
        /** Time for the monitor service to report that it started. */
        const val SETTLE_MILLIS = 2_000L
        const val LEDGER_ENTRIES = 300
        const val ACTIVITY_ROWS = 5
    }
}
