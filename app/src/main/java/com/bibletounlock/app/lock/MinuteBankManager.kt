package com.bibletounlock.app.lock

import com.bibletounlock.app.data.user.LedgerDao
import com.bibletounlock.app.data.user.LedgerEntryEntity
import com.bibletounlock.app.data.user.PeekDao
import com.bibletounlock.app.data.user.UtilityPeekEntity
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Clock
import com.bibletounlock.app.domain.LedgerEntry
import com.bibletounlock.app.domain.LedgerType
import com.bibletounlock.app.domain.MinuteBank
import com.bibletounlock.app.domain.SettingsRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MinuteBankManager(
    private val ledger: LedgerDao,
    private val peeks: PeekDao,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : MinuteBank {
    /** Makes "is there room?" and the insert one step; every ledger write in the app goes through here. */
    private val writes = Mutex()

    override val balanceSeconds: Flow<Long> = ledger.balance().map { it.coerceAtLeast(0) }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    override val peeksLeftToday: Flow<Int> = combine(
        localDates().flatMapLatest { peeks.usedOn(it.toString()) },
        settings.settings.map { it.peeksPerDay },
    ) { used, limit -> (limit - used).coerceAtLeast(0) }.distinctUntilChanged()

    override fun recent(limit: Int): Flow<List<LedgerEntry>> = ledger.recent(limit).map { rows ->
        rows.map { LedgerEntry(it.timestamp, LedgerType.valueOf(it.type), it.deltaSeconds, it.packageName) }
    }

    override suspend fun creditReading(ref: ChapterRef, wordCount: Int): Long {
        val reward = rewardFor(wordCount)
        val cap = settings.settings.first().bankCapMinutes * 60L
        return writes.withLock {
            // LedgerDao.earn would store a zero row here and use up the chapter's credit for the day.
            if (reward <= 0 || ledger.balanceNow() >= cap) return@withLock 0
            ledger.earn(
                LedgerEntryEntity(
                    timestamp = clock.now(),
                    type = LedgerType.EARN_READING.name,
                    deltaSeconds = reward,
                    packageName = null,
                    sourceKey = "read:${ref.bookId}:${ref.chapter}:${today()}",
                ),
                cap,
            )
        }
    }

    override suspend fun rewardFor(wordCount: Int): Long {
        if (wordCount <= 0) return 0
        val readingSeconds = wordCount * 60.0 / WORDS_PER_MINUTE
        val limit = settings.settings.first().rewardMinutes * 60L
        return (readingSeconds * BANKED_PER_READING_SECOND).toLong().coerceAtMost(limit).coerceAtLeast(MIN_REWARD_SECONDS)
    }

    /** Spends up to [seconds] on [packageName] and returns the new balance, never negative. */
    suspend fun charge(packageName: String, seconds: Long): Long = writes.withLock {
        if (seconds <= 0) return@withLock balanceNowUnlocked()
        ledger.spend(
            LedgerEntryEntity(
                timestamp = clock.now(),
                type = LedgerType.SPEND_APP.name,
                deltaSeconds = -seconds,
                packageName = packageName,
                sourceKey = null,
            ),
        )
    }

    /** Uses one of today's peeks; false when none are left. */
    suspend fun tryPeek(packageName: String): Boolean {
        val limit = settings.settings.first().peeksPerDay
        return writes.withLock {
            val peek = UtilityPeekEntity(packageName = packageName, startedAt = clock.now(), localDate = today().toString())
            peeks.tryUse(peek, limit)
        }
    }

    suspend fun balanceNow(): Long = writes.withLock { balanceNowUnlocked() }

    suspend fun peeksLeftNow(): Int =
        (settings.settings.first().peeksPerDay - peeks.usedOnNow(today().toString())).coerceAtLeast(0)

    private suspend fun balanceNowUnlocked() = ledger.balanceNow().coerceAtLeast(0)

    private fun today(): LocalDate = Instant.ofEpochMilli(clock.now()).atZone(zone()).toLocalDate()

    /**
     * Re-checks at least once a minute instead of sleeping until midnight, because delays stand still
     * while the device sleeps and the clock or time zone may change. Only runs while collected.
     */
    private fun localDates(): Flow<LocalDate> = flow {
        while (true) {
            val date = today()
            emit(date)
            val midnight = date.plusDays(1).atStartOfDay(zone()).toInstant().toEpochMilli()
            delay((midnight - clock.now()).coerceIn(1, DATE_CHECK_MILLIS))
        }
    }.distinctUntilChanged()

    private companion object {
        const val WORDS_PER_MINUTE = 200
        const val BANKED_PER_READING_SECOND = 5
        const val MIN_REWARD_SECONDS = 60L
        const val DATE_CHECK_MILLIS = 60_000L
    }
}
