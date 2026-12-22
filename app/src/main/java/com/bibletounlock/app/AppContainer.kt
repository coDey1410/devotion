package com.bibletounlock.app

import com.bibletounlock.app.domain.AnnotationRepository
import com.bibletounlock.app.domain.BibleRepository
import com.bibletounlock.app.domain.LockController
import com.bibletounlock.app.domain.MinuteBank
import com.bibletounlock.app.domain.ReadingRepository
import com.bibletounlock.app.domain.RulesRepository
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.UsageReader
import com.bibletounlock.app.explain.ApiKeyStore
import com.bibletounlock.app.explain.Explainer
import com.bibletounlock.app.explain.KeyChecker
import com.bibletounlock.app.lock.LockEngine

/** Manual dependency container; the app is small enough not to need Hilt. */
interface AppContainer {
    val bible: BibleRepository
    val reading: ReadingRepository
    val annotations: AnnotationRepository
    val rules: RulesRepository
    val settings: SettingsRepository
    val bank: MinuteBank
    val usage: UsageReader
    val lock: LockController
    val lockEngine: LockEngine
    val apiKeys: ApiKeyStore
    val explainer: Explainer
    val keyChecker: KeyChecker
}
