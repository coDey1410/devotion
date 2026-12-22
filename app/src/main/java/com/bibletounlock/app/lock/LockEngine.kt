package com.bibletounlock.app.lock

import android.content.Context
import android.os.SystemClock
import com.bibletounlock.app.domain.Clock
import com.bibletounlock.app.domain.LockedApp
import com.bibletounlock.app.domain.RulesRepository
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.UsageReader
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What the engine needs to know about the system to stay out of the way of calls and essential apps. */
interface SystemGuard {
    fun isProtected(packageName: String): Boolean
    /** Ringing or in a phone or internet call. */
    fun inCall(): Boolean
}

/**
 * Decides once per tick what happens to the app in front: allow, charge, pause or shield.
 *
 * All state is guarded by [mutex]. The balance in memory is `ledgerSeconds` (last value read from or returned by the
 * ledger) minus `pendingMillis` (used but not yet written). Ledger emissions are only a signal to read again under the
 * lock, so an emission that is older than our own charge can never overwrite a newer balance.
 */
class LockEngine(
    private val bank: MinuteBankManager,
    private val rules: RulesRepository,
    private val settings: SettingsRepository,
    private val usage: UsageReader,
    private val events: UsageEventSource,
    private val peekStore: PeekStore,
    private val guard: SystemGuard,
    private val clock: Clock,
    /** Milliseconds since boot, including sleep. */
    private val elapsed: () -> Long,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private data class Config(val apps: Map<String, LockedApp>, val windows: List<ScheduleWindow>, val settings: Settings) {
        val needsMonitoring get() = settings.lockingEnabled && apps.isNotEmpty()
    }

    private val _shield = MutableStateFlow<ShieldState>(ShieldState.Hidden)
    val shield: StateFlow<ShieldState> = _shield.asStateFlow()

    private val _balanceSeconds = MutableStateFlow<Long?>(null)
    /** Exact balance including time not yet written to the ledger; null until first read. */
    val balanceSeconds: StateFlow<Long?> = _balanceSeconds.asStateFlow()

    private val runLock = Mutex()
    private val mutex = Mutex()
    private val tracker = ForegroundTracker()
    private var config: Config? = null

    private var ledgerSeconds = 0L
    private var pendingMillis = 0L
    private var pendingPackage: String? = null
    private var lastFlushAt = 0L

    /** App being charged since [lastTickAt], if any. */
    private var charging: String? = null
    private var lastTickAt = 0L
    private var front: String? = null
    private var frontSince = 0L

    /** When each locked app was last really in use, for the "same visit" rule. */
    private val lastUsedAt = mutableMapOf<String, Long>()
    private var freshStart = true
    private var peeks: Map<String, ActivePeek>? = null
    private var leaving: Pair<String, Long>? = null
    private var shieldCount = 0L
    private var shieldDate: LocalDate? = null

    /** Runs until cancelled. No timer exists while [interactive] is false or nothing is locked. */
    suspend fun run(interactive: Flow<Boolean>) = runLock.withLock {
        mutex.withLock {
            freshStart = true
            if (peeks == null) peeks = restorePeeks()
            refreshBalance()
        }
        coroutineScope {
            val needed = MutableStateFlow(false)
            launch {
                combine(rules.lockedApps, rules.windows, settings.settings) { apps, windows, settings ->
                    Config(apps.filter { it.enabled }.associateBy { it.packageName }, windows, settings)
                }.collect { latest ->
                    mutex.withLock { config = latest }
                    needed.value = latest.needsMonitoring
                }
            }
            launch { bank.balanceSeconds.collect { mutex.withLock { refreshBalance() } } }
            combine(interactive, needed) { on, wanted -> on && wanted }.distinctUntilChanged().collectLatest { active ->
                if (active) pollUntilCancelled()
            }
        }
    }

    private suspend fun pollUntilCancelled() {
        try {
            while (true) delay(tick())
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    stopCharging()
                    _shield.value = ShieldState.Hidden
                }
            }
        }
    }

    /** "Continue" on the conscious pause. */
    suspend fun continueFromPause() = mutex.withLock {
        val shown = _shield.value as? ShieldState.Visible ?: return@withLock
        if (shown.reason != ShieldReason.CONSCIOUS_PAUSE) return@withLock
        val now = elapsed()
        lastUsedAt[shown.packageName] = now
        lastTickAt = now
        charging = shown.packageName
        _shield.value = ShieldState.Hidden
    }

    /** "Use for 3 minutes". Returns false when no peek is left. */
    suspend fun usePeek(): Boolean = withContext(NonCancellable) {
        mutex.withLock {
            val shown = _shield.value as? ShieldState.Visible ?: return@withLock false
            if (shown.reason == ShieldReason.CONSCIOUS_PAUSE) return@withLock false
            if (!bank.tryPeek(shown.packageName)) {
                _shield.value = shown.copy(peeksLeft = 0)
                return@withLock false
            }
            val length = shown.peekMinutes * 60_000L
            val now = elapsed()
            val peek = ActivePeek(shown.packageName, now + length, clock.now() + length)
            val running = peeks.orEmpty().filterValues { it.endsElapsed > now } + (shown.packageName to peek)
            peeks = running
            peekStore.save(running.values.toList())
            _shield.value = ShieldState.Hidden
            true
        }
    }

    /** The user chose to go home or to the reader: hide now rather than when the next app is detected. */
    suspend fun leave() = mutex.withLock {
        val shown = _shield.value as? ShieldState.Visible ?: return@withLock
        leaving = shown.packageName to elapsed() + LEAVE_GRACE_MILLIS
        _shield.value = ShieldState.Hidden
    }

    /** One step; returns the time until the next. */
    private suspend fun tick(): Long = mutex.withLock {
        val config = config ?: return@withLock FAST_MILLIS
        val now = elapsed()
        val wall = clock.now()
        val current = tracker.update(events.between(tracker.queryFrom(wall), wall + 1), wall)

        addUsedTime(current, now)
        if (current != front) {
            front = current
            frontSince = now
            leaving = null
        }
        val app = config.apps[current]?.takeUnless { guard.isProtected(it.packageName) }
        if (app == null) {
            stopCharging()
            _shield.value = ShieldState.Hidden
        } else {
            handle(app, config, now)
        }
        freshStart = false
        publishBalance()
        if (app == null && now - frontSince >= SETTLED_MILLIS) SLOW_MILLIS else FAST_MILLIS
    }

    private suspend fun handle(app: LockedApp, config: Config, now: Long) {
        // Write first when the bank looks empty: the ledger may hold minutes earned a moment ago.
        if (pendingMillis > 0 && availableMillis() <= 0) flush()
        val name = app.packageName
        val decision = LockDecider.decide(
            isLockedApp = true,
            lockingEnabled = config.settings.lockingEnabled,
            peekActive = (peeks?.get(name)?.endsElapsed ?: 0) > now,
            windows = config.windows,
            now = localNow(),
            hasBalance = availableMillis() > 0,
        )
        // An app already open when the service starts was not opened just now.
        if (freshStart && decision is LockDecision.Allow) lastUsedAt[name] = now
        val reason = when {
            decision is LockDecision.Shield -> when (decision.reason) {
                BlockReason.BANK_EMPTY -> ShieldReason.BANK_EMPTY
                BlockReason.QUIET_WINDOW -> ShieldReason.QUIET_WINDOW
            }
            LockDecider.needsConsciousPause(decision, lastUsedAt[name]?.let { now - it }) -> ShieldReason.CONSCIOUS_PAUSE
            else -> null
        }
        when {
            reason == null || (reason == ShieldReason.CONSCIOUS_PAUSE && guard.inCall()) -> {
                _shield.value = ShieldState.Hidden
                lastUsedAt[name] = now
                if (decision == LockDecision.Allow(charge = true)) {
                    if (charging != name) flush()
                    charging = name
                    if (now - lastFlushAt >= FLUSH_MILLIS) flush()
                } else {
                    stopCharging()
                }
            }
            guard.inCall() || isLeaving(name, now) -> {
                stopCharging()
                _shield.value = ShieldState.Hidden
            }
            else -> {
                stopCharging()
                show(app, reason, config.settings)
            }
        }
    }

    private suspend fun show(app: LockedApp, reason: ShieldReason, settings: Settings) {
        val today = localNow().toLocalDate()
        val shown = _shield.value as? ShieldState.Visible
        val same = shown != null && shown.packageName == app.packageName && shown.reason == reason
        if (same && shieldDate == today) return
        val next = ShieldState.Visible(
            id = if (same) shown!!.id else ++shieldCount,
            packageName = app.packageName,
            label = app.label,
            reason = reason,
            peeksLeft = bank.peeksLeftNow(),
            peekMinutes = settings.peekMinutes,
            pauseSeconds = settings.pauseSeconds,
            balanceSeconds = availableMillis() / 1000,
        )
        // Counting reads a day of events, so cover the app first and add the number afterwards.
        _shield.value = next
        _shield.value = next.copy(opensToday = usage.opensToday(app.packageName))
        shieldDate = today
    }

    private fun isLeaving(packageName: String, now: Long) = leaving?.let { it.first == packageName && now < it.second } == true

    /** Counts time only if the app was in front at both ends; the cap keeps a sleep gap from draining the bank. */
    private fun addUsedTime(current: String?, now: Long) {
        val name = charging
        if (name != null && name == current) {
            pendingMillis += (now - lastTickAt).coerceIn(0, MAX_TICK_MILLIS)
            pendingPackage = name
        }
        lastTickAt = now
    }

    private suspend fun stopCharging() {
        charging = null
        flush()
        publishBalance()
    }

    /** Writes whole seconds and keeps the remainder. Must not be cancelled between the write and the bookkeeping. */
    private suspend fun flush() {
        lastFlushAt = elapsed()
        val name = pendingPackage ?: return
        val seconds = pendingMillis / 1000
        if (seconds <= 0) return
        withContext(NonCancellable) {
            ledgerSeconds = bank.charge(name, seconds)
            pendingMillis = if (ledgerSeconds == 0L) 0 else pendingMillis - seconds * 1000
        }
    }

    private suspend fun refreshBalance() {
        ledgerSeconds = bank.balanceNow()
        publishBalance()
    }

    private fun availableMillis() = (ledgerSeconds * 1000 - pendingMillis).coerceAtLeast(0)

    private fun publishBalance() {
        _balanceSeconds.value = availableMillis() / 1000
    }

    private fun localNow(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(clock.now()), zone())

    /** After a reboot the stored elapsed time means nothing, so the shorter remainder of the two clocks counts. */
    private fun restorePeeks(): Map<String, ActivePeek> {
        val now = elapsed()
        val wall = clock.now()
        return peekStore.load().mapNotNull { peek ->
            val left = minOf(peek.endsElapsed - now, peek.endsWall - wall)
            if (left > 0) peek.copy(endsElapsed = now + left) else null
        }.associateBy { it.packageName }
    }

    companion object {
        private const val FAST_MILLIS = 1_000L
        private const val SLOW_MILLIS = 2_000L
        /** An unlocked app in front this long is probably staying there. */
        private const val SETTLED_MILLIS = 10_000L
        private const val MAX_TICK_MILLIS = 3_000L
        private const val FLUSH_MILLIS = 15_000L
        private const val LEAVE_GRACE_MILLIS = 3_000L

        fun create(
            context: Context,
            bank: MinuteBankManager,
            rules: RulesRepository,
            settings: SettingsRepository,
            usage: UsageReader,
            clock: Clock,
        ): LockEngine {
            val app = context.applicationContext
            return LockEngine(
                bank, rules, settings, usage, SystemUsageEvents(app), PreferencesPeekStore(app),
                AndroidSystemGuard(app), clock, SystemClock::elapsedRealtime,
            )
        }
    }
}
