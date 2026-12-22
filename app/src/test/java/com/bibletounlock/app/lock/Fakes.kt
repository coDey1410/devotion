package com.bibletounlock.app.lock

import com.bibletounlock.app.data.user.LedgerDao
import com.bibletounlock.app.data.user.LedgerEntryEntity
import com.bibletounlock.app.data.user.PeekDao
import com.bibletounlock.app.data.user.UtilityPeekEntity
import com.bibletounlock.app.domain.AddAppResult
import com.bibletounlock.app.domain.AppUsage
import com.bibletounlock.app.domain.InstalledApp
import com.bibletounlock.app.domain.LockedApp
import com.bibletounlock.app.domain.RulesRepository
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.UsageReader
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.yield

/** Yields inside reads and writes so that missing locks in the code under test show up. */
class FakeLedgerDao : LedgerDao() {
    val rows = MutableStateFlow<List<LedgerEntryEntity>>(emptyList())

    override fun balance(): Flow<Long> = rows.map { it.sumOf(LedgerEntryEntity::deltaSeconds) }

    override suspend fun balanceNow(): Long {
        val sum = rows.value.sumOf { it.deltaSeconds }
        yield()
        return sum
    }

    override suspend fun insert(entry: LedgerEntryEntity): Long {
        yield()
        if (entry.sourceKey != null && rows.value.any { it.sourceKey == entry.sourceKey }) return -1
        rows.update { it + entry.copy(id = it.size + 1L) }
        return rows.value.size.toLong()
    }

    override fun recent(limit: Int): Flow<List<LedgerEntryEntity>> =
        rows.map { all -> all.sortedWith(compareByDescending(LedgerEntryEntity::timestamp).thenByDescending { it.id }).take(limit) }

    fun seed(seconds: Long) = rows.update {
        it + LedgerEntryEntity(it.size + 1L, 0, "EARN_READING", seconds, null, "seed${it.size}")
    }

    val sum get() = rows.value.sumOf { it.deltaSeconds }
    val spends get() = rows.value.filter { it.type == "SPEND_APP" }
}

class FakePeekDao : PeekDao() {
    val rows = MutableStateFlow<List<UtilityPeekEntity>>(emptyList())
    override fun usedOn(localDate: String): Flow<Int> = rows.map { all -> all.count { it.localDate == localDate } }
    override suspend fun usedOnNow(localDate: String): Int {
        yield()
        return rows.value.count { it.localDate == localDate }
    }
    override suspend fun insert(peek: UtilityPeekEntity): Long {
        yield()
        rows.update { it + peek }
        return rows.value.size.toLong()
    }
}

class FakeSettings(initial: Settings = Settings(lockingEnabled = true)) : SettingsRepository {
    override val settings = MutableStateFlow(initial)
    override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
}

class FakeRules(vararg packages: String) : RulesRepository {
    override val lockedApps = MutableStateFlow(packages.map { LockedApp(it, "Label $it", true) })
    override val windows = MutableStateFlow(emptyList<ScheduleWindow>())
    override suspend fun addApp(packageName: String, label: String) = AddAppResult.Added
    override suspend fun removeApp(packageName: String) = lockedApps.update { all -> all.filter { it.packageName != packageName } }
    override suspend fun saveWindow(window: ScheduleWindow) = windows.update { it + window }
    override suspend fun deleteWindow(id: Long) = windows.update { all -> all.filter { it.id != id } }
}

class FakeUsage : UsageReader {
    var opens = 11
    override fun hasUsageAccess() = true
    override suspend fun last7Days() = emptyList<AppUsage>()
    override suspend fun lockableApps() = emptyList<InstalledApp>()
    override suspend fun opensToday(packageName: String) = opens
}

class FakeGuard : SystemGuard {
    val protected = mutableSetOf<String>()
    var call = false
    override fun isProtected(packageName: String) = packageName in protected
    override fun inCall() = call
}

class FakePeekStore : PeekStore {
    var saved = emptyList<ActivePeek>()
    override fun load() = saved
    override fun save(peeks: List<ActivePeek>) { saved = peeks }
}

class FakeEvents : UsageEventSource {
    val log = mutableListOf<UsageEvent>()
    var queries = 0
    override fun between(from: Long, until: Long): List<UsageEvent> {
        queries++
        return log.filter { it.time in from until until }
    }
}
