package com.bibletounlock.app

import android.content.Context
import com.bibletounlock.app.data.bible.BibleDatabase
import com.bibletounlock.app.data.repo.DataStoreSettingsRepository
import com.bibletounlock.app.data.repo.RoomAnnotationRepository
import com.bibletounlock.app.data.repo.RoomBibleRepository
import com.bibletounlock.app.data.repo.RoomReadingRepository
import com.bibletounlock.app.data.repo.RoomRulesRepository
import com.bibletounlock.app.data.user.UserDatabase
import com.bibletounlock.app.domain.Clock
import com.bibletounlock.app.lock.DefaultLockController
import com.bibletounlock.app.explain.GeminiExplainer
import com.bibletounlock.app.explain.KeystoreApiKeyStore
import com.bibletounlock.app.lock.LockEngine
import com.bibletounlock.app.lock.MinuteBankManager
import com.bibletounlock.app.lock.UsageStatsReader

class DefaultAppContainer(context: Context) : AppContainer {
    private val app = context.applicationContext
    private val clock = Clock { System.currentTimeMillis() }
    private val bibleDb by lazy { BibleDatabase.create(app) }
    private val userDb by lazy { UserDatabase.create(app) }

    override val settings by lazy { DataStoreSettingsRepository(app) }
    override val bible by lazy { RoomBibleRepository(bibleDb.bibleDao()) }
    override val reading by lazy {
        RoomReadingRepository(userDb.readingDao(), bible, bibleDb.bibleDao(), settings, clock)
    }
    override val annotations by lazy { RoomAnnotationRepository(userDb.annotationDao(), clock) }
    override val rules by lazy { RoomRulesRepository(userDb.rulesDao(), clock) }
    override val bank by lazy { MinuteBankManager(userDb.ledgerDao(), userDb.peekDao(), settings, clock) }
    override val usage by lazy { UsageStatsReader(app, clock) }
    override val lock by lazy { DefaultLockController(app, settings, rules, usage) }
    override val lockEngine by lazy { LockEngine.create(app, bank, rules, settings, usage, clock) }
    override val apiKeys by lazy { KeystoreApiKeyStore(app) }
    private val gemini by lazy { GeminiExplainer(apiKeys) }
    override val explainer get() = gemini
    override val keyChecker get() = gemini
}
