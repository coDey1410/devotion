package com.bibletounlock.app.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bibletounlock.app.R
import com.bibletounlock.app.domain.Familiarity
import com.bibletounlock.app.domain.ReadingPlan
import com.bibletounlock.app.domain.ThemeMode

@get:StringRes
val Familiarity.labelRes: Int
    get() = when (this) {
        Familiarity.STARTING -> R.string.shell_familiarity_starting
        Familiarity.BASICS -> R.string.shell_familiarity_basics
        Familiarity.FAIRLY -> R.string.shell_familiarity_fairly
        Familiarity.WELL -> R.string.shell_familiarity_well
    }

@get:StringRes
val ThemeMode.labelRes: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.shell_theme_system
        ThemeMode.LIGHT -> R.string.shell_theme_light
        ThemeMode.DARK -> R.string.shell_theme_dark
        ThemeMode.AMOLED -> R.string.shell_theme_amoled
    }

@Composable
fun minutesText(minutes: Int): String = pluralStringResource(R.plurals.shell_minutes, minutes, minutes)

/** The largest budget stands for "this much or more". */
@Composable
fun dailyMinutesText(minutes: Int): String =
    if (minutes >= SettingChoices.dailyMinutes.last()) {
        stringResource(R.string.shell_minutes_or_more, minutes)
    } else {
        stringResource(R.string.shell_duration_m, minutes)
    }

@Composable
fun planEstimateText(days: Int, dailyMinutes: Int): String =
    pluralStringResource(R.plurals.shell_plan_estimate, days, days, dailyMinutes)

/** Repository titles are English only; a plan added later without a translation still shows its own title. */
@Composable
fun planTitle(plan: ReadingPlan): String = when (plan.id) {
    "mark" -> stringResource(R.string.shell_plan_mark)
    "john" -> stringResource(R.string.shell_plan_john)
    "proverbs" -> stringResource(R.string.shell_plan_proverbs)
    "psalms" -> stringResource(R.string.shell_plan_psalms)
    "newtestament" -> stringResource(R.string.shell_plan_new_testament)
    else -> plan.title
}
