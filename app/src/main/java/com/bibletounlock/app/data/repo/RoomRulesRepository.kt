package com.bibletounlock.app.data.repo

import com.bibletounlock.app.data.user.LockedAppEntity
import com.bibletounlock.app.data.user.RulesDao
import com.bibletounlock.app.data.user.ScheduleWindowEntity
import com.bibletounlock.app.domain.AddAppResult
import com.bibletounlock.app.domain.Clock
import com.bibletounlock.app.domain.FreeTier
import com.bibletounlock.app.domain.LockedApp
import com.bibletounlock.app.domain.RulesRepository
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.WindowMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RoomRulesRepository(private val dao: RulesDao, private val clock: Clock) : RulesRepository {
    /** Makes "count, then insert" atomic, so two quick taps cannot pass the free-tier limit. */
    private val addLock = Mutex()

    override val lockedApps: Flow<List<LockedApp>> =
        dao.lockedApps().map { rows -> rows.map { LockedApp(it.packageName, it.label, it.enabled) } }

    override val windows: Flow<List<ScheduleWindow>> = dao.windows().map { rows -> rows.mapNotNull { it.toDomain() } }

    override suspend fun addApp(packageName: String, label: String): AddAppResult = addLock.withLock {
        val apps = dao.lockedApps().first()
        val existing = apps.find { it.packageName == packageName }
        if (existing == null && apps.size >= FreeTier.MAX_LOCKED_APPS) return@withLock AddAppResult.LimitReached
        dao.upsertApp(LockedAppEntity(packageName, label, enabled = true, addedAt = existing?.addedAt ?: clock.now()))
        AddAppResult.Added
    }

    override suspend fun removeApp(packageName: String) = dao.deleteApp(packageName)

    override suspend fun saveWindow(window: ScheduleWindow) = with(window) {
        dao.upsertWindow(ScheduleWindowEntity(id, name, mode.name, startMinute, endMinute, daysMask, enabled))
    }

    override suspend fun deleteWindow(id: Long) = dao.deleteWindow(id)
}

private fun ScheduleWindowEntity.toDomain(): ScheduleWindow? = enumOrNull<WindowMode>(mode)?.let {
    ScheduleWindow(id, name, it, startMinute, endMinute, daysMask, enabled)
}
