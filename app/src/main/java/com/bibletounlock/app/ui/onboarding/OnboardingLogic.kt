package com.bibletounlock.app.ui.onboarding

import com.bibletounlock.app.domain.AppUsage

enum class OnboardingStep { WELCOME, USAGE_ACCESS, USAGE_RESULTS, CHOOSE_APPS, FAMILIARITY, PLAN, FINISH }

/** Without usage access there are no results to show, so that step is left out and not counted. */
fun onboardingSteps(usageGranted: Boolean): List<OnboardingStep> =
    OnboardingStep.entries.filter { it != OnboardingStep.USAGE_RESULTS || usageGranted }

fun stepAfter(step: OnboardingStep, usageGranted: Boolean): OnboardingStep =
    onboardingSteps(usageGranted).firstOrNull { it > step } ?: step

fun stepBefore(step: OnboardingStep, usageGranted: Boolean): OnboardingStep? =
    onboardingSteps(usageGranted).lastOrNull { it < step }

/** Access can be withdrawn while the app is in the background; never stay on a step that no longer applies. */
fun validStep(step: OnboardingStep, usageGranted: Boolean): OnboardingStep =
    if (step in onboardingSteps(usageGranted)) step else OnboardingStep.USAGE_ACCESS

data class UsageBar(val app: AppUsage, val fraction: Float, val dailyAverageSeconds: Long)

private const val DAYS = 7

/** Bars are relative to the most used app; apps under a minute are left out. */
fun usageBars(usage: List<AppUsage>, limit: Int): List<UsageBar> {
    val top = usage.filter { it.totalMillisLast7Days >= 60_000 }
        .sortedByDescending { it.totalMillisLast7Days }
        .take(limit)
    val max = top.firstOrNull()?.totalMillisLast7Days ?: return emptyList()
    return top.map {
        UsageBar(it, it.totalMillisLast7Days.toFloat() / max, it.totalMillisLast7Days / 1000 / DAYS)
    }
}

fun combinedDailyAverageSeconds(bars: List<UsageBar>): Long =
    bars.sumOf { it.app.totalMillisLast7Days } / 1000 / DAYS

enum class LockingOutcome { ON, MISSING_PERMISSION, NO_APPS }

fun lockingOutcome(canLock: Boolean, appCount: Int): LockingOutcome = when {
    appCount == 0 -> LockingOutcome.NO_APPS
    !canLock -> LockingOutcome.MISSING_PERMISSION
    else -> LockingOutcome.ON
}
