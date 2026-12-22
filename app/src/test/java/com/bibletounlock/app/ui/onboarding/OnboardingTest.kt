package com.bibletounlock.app.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import com.bibletounlock.app.domain.AddAppResult
import com.bibletounlock.app.domain.AppUsage
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Familiarity
import com.bibletounlock.app.domain.InstalledApp
import com.bibletounlock.app.domain.LockController
import com.bibletounlock.app.domain.LockedApp
import com.bibletounlock.app.domain.PlanStatus
import com.bibletounlock.app.domain.ReadingPlan
import com.bibletounlock.app.domain.ReadingRepository
import com.bibletounlock.app.domain.RulesRepository
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.UsageReader
import com.bibletounlock.app.domain.Verification
import com.bibletounlock.app.ui.checklist.PermissionStatus
import com.bibletounlock.app.ui.onboarding.OnboardingStep.CHOOSE_APPS
import com.bibletounlock.app.ui.onboarding.OnboardingStep.FINISH
import com.bibletounlock.app.ui.onboarding.OnboardingStep.USAGE_ACCESS
import com.bibletounlock.app.ui.onboarding.OnboardingStep.USAGE_RESULTS
import com.bibletounlock.app.ui.onboarding.OnboardingStep.WELCOME
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingTest {
    private var permissions = PermissionStatus()
    private var stored = Settings()
    private val added = mutableListOf<String>()
    private var syncs = 0

    private val usage = object : UsageReader {
        override fun hasUsageAccess() = permissions.usageAccess
        override suspend fun last7Days() =
            if (permissions.usageAccess) listOf(AppUsage("b", "Beta", 7 * 3_600_000L)) else emptyList()
        override suspend fun lockableApps() =
            listOf(InstalledApp("a", "Alpha"), InstalledApp("b", "Beta"), InstalledApp("c", "Gamma"))
        override suspend fun opensToday(packageName: String) = 0
    }
    private val reading = object : ReadingRepository {
        override suspend fun savePosition(ref: ChapterRef, lastReadVerse: Int, wordCount: Int) = Unit
        override suspend fun lastReadVerse(ref: ChapterRef) = 0
        override suspend fun complete(
            ref: ChapterRef, wordCount: Int, activeSeconds: Long, verification: Verification, takeaway: String?,
        ) = Unit
        override val completedChapters: Flow<Set<ChapterRef>> = emptyFlow()
        override val streakDays: Flow<Int> = emptyFlow()
        override val planStatus: Flow<PlanStatus> = emptyFlow()
        override suspend fun plans() = listOf(ReadingPlan("mark", "Mark", emptyList()))
        override suspend fun estimateDays(plan: ReadingPlan, dailyMinutes: Int) = 60 / dailyMinutes
    }
    private val rules = object : RulesRepository {
        override val lockedApps: Flow<List<LockedApp>> = emptyFlow()
        override val windows: Flow<List<ScheduleWindow>> = emptyFlow()
        override suspend fun addApp(packageName: String, label: String): AddAppResult {
            added += "$packageName:$label"
            return AddAppResult.Added
        }
        override suspend fun removeApp(packageName: String) = Unit
        override suspend fun saveWindow(window: ScheduleWindow) = Unit
        override suspend fun deleteWindow(id: Long) = Unit
    }
    private val settings = object : SettingsRepository {
        override val settings: Flow<Settings> = emptyFlow()
        override suspend fun update(transform: (Settings) -> Settings) { stored = transform(stored) }
    }
    private val lock = object : LockController {
        override val running = MutableStateFlow(false)
        override suspend fun sync() { syncs++ }
    }

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) =
        OnboardingViewModel(saved, usage, reading, rules, settings, lock, { permissions })

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun resultsStepExistsOnlyWithUsageAccess() {
        assertEquals(7, onboardingSteps(usageGranted = true).size)
        assertFalse(USAGE_RESULTS in onboardingSteps(usageGranted = false))
        assertEquals(USAGE_RESULTS, stepAfter(USAGE_ACCESS, usageGranted = true))
        assertEquals(CHOOSE_APPS, stepAfter(USAGE_ACCESS, usageGranted = false))
        assertEquals(USAGE_ACCESS, stepBefore(CHOOSE_APPS, usageGranted = false))
        assertNull(stepBefore(WELCOME, usageGranted = true))
        assertEquals(FINISH, stepAfter(FINISH, usageGranted = true))
        assertEquals(USAGE_ACCESS, validStep(USAGE_RESULTS, usageGranted = false))
    }

    @Test fun barsScaleToTheLargestAndSkipTrivialUse() {
        val bars = usageBars(
            listOf(AppUsage("s", "S", 500), AppUsage("a", "A", 35 * 60_000L), AppUsage("b", "B", 70 * 60_000L)), 8,
        )
        assertEquals(listOf("b", "a"), bars.map { it.app.packageName })
        assertEquals(listOf(1f, 0.5f), bars.map { it.fraction })
        assertEquals(600L, bars.first().dailyAverageSeconds)
        assertEquals(900L, combinedDailyAverageSeconds(bars))
        assertTrue(usageBars(emptyList(), 8).isEmpty())
    }

    @Test fun grantingAccessOutsideTheAppReloadsUsage() {
        val model = viewModel()
        assertEquals(emptyList<AppUsage>(), model.state.value.usage)
        assertEquals("a", model.state.value.apps!!.first().packageName)
        permissions = PermissionStatus(usageAccess = true)
        model.refresh()
        assertEquals("b", model.state.value.apps!!.first().packageName)
    }

    @Test fun nothingIsPreselectedAndLimitIsEnforced() {
        val model = viewModel()
        assertTrue(model.state.value.selected.isEmpty())
        model.state.value.apps!!.forEach(model::toggleApp)
        assertEquals(listOf("a", "b"), model.state.value.selected)
        assertTrue(model.state.value.limitReached)
    }

    @Test fun answersSurviveRecreation() {
        val saved = SavedStateHandle()
        viewModel(saved).apply {
            next()
            next()
            toggleApp(state.value.apps!!.last())
            setFamiliarity(Familiarity.WELL)
            setDailyMinutes(20)
        }
        val restored = viewModel(saved).state.value
        assertEquals(CHOOSE_APPS, restored.step)
        assertEquals(listOf("c"), restored.selected)
        assertEquals(Familiarity.WELL, restored.familiarity)
        assertEquals(20, restored.dailyMinutes)
        assertEquals(3, restored.plans.single().estimatedDays)
    }

    @Test fun finishTurnsLockingOnOnlyWhenItCanWork() {
        permissions = PermissionStatus(usageAccess = true)
        viewModel().apply { toggleApp(state.value.apps!!.first()) }.finish {}
        assertTrue(stored.onboardingDone)
        assertFalse(stored.lockingEnabled)

        permissions = PermissionStatus(usageAccess = true, overlay = true)
        viewModel().finish {}
        assertFalse(stored.lockingEnabled)

        added.clear()
        var done = 0
        viewModel().apply {
            toggleApp(state.value.apps!!.first())
            finish { done++ }
            finish { done++ }
        }
        assertTrue(stored.lockingEnabled)
        assertEquals(listOf("b:Beta"), added)
        assertEquals(1, done)
        assertEquals(3, syncs)
    }
}
