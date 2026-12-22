package com.bibletounlock.app.ui.apps

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bibletounlock.app.R
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

@Composable
fun timeText(minuteOfDay: Int): String =
    formatMinuteOfDay(minuteOfDay, DateFormat.is24HourFormat(LocalContext.current), currentLocale())

@Composable
fun windowTimesText(startMinute: Int, endMinute: Int): String = stringResource(
    if (crossesMidnight(startMinute, endMinute)) R.string.shell_window_next_day else R.string.shell_window_same_day,
    timeText(startMinute),
    timeText(endMinute),
)

@Composable
fun daysText(mask: Int): String {
    val locale = currentLocale()
    return when (val summary = daysSummary(mask, locale)) {
        DaysSummary.EveryDay -> stringResource(R.string.shell_days_every)
        DaysSummary.Weekdays -> stringResource(R.string.shell_days_weekdays)
        DaysSummary.Weekends -> stringResource(R.string.shell_days_weekends)
        DaysSummary.None -> stringResource(R.string.shell_days_none)
        is DaysSummary.Some -> summary.days.joinToString(stringResource(R.string.shell_list_separator)) {
            it.getDisplayName(TextStyle.SHORT, locale)
        }
    }
}
