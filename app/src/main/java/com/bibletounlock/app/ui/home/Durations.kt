package com.bibletounlock.app.ui.home

import android.content.res.Resources
import com.bibletounlock.app.R

data class DurationParts(val hours: Int, val minutes: Int)

/** Whole minutes, rounded down so the app never claims more time than there is. */
fun durationParts(seconds: Long): DurationParts {
    val minutes = seconds.coerceAtLeast(0) / 60
    return DurationParts((minutes / 60).toInt(), (minutes % 60).toInt())
}

fun Resources.durationText(seconds: Long): String {
    val (hours, minutes) = durationParts(seconds)
    return when {
        hours > 0 && minutes > 0 -> getString(R.string.shell_duration_hm, hours, minutes)
        hours > 0 -> getString(R.string.shell_duration_h, hours)
        minutes > 0 || seconds <= 0 -> getString(R.string.shell_duration_m, minutes)
        else -> getString(R.string.shell_duration_under_minute)
    }
}
