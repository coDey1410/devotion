package com.bibletounlock.app.ui.apps

import com.bibletounlock.app.domain.AppUsage
import com.bibletounlock.app.domain.InstalledApp

data class RankedApp(val packageName: String, val label: String, val weekMillis: Long)

/** Most used first, then by name. */
fun rankApps(installed: List<InstalledApp>, usage: List<AppUsage>): List<RankedApp> {
    val millis = usage.associate { it.packageName to it.totalMillisLast7Days }
    return installed
        .map { RankedApp(it.packageName, it.label, millis[it.packageName] ?: 0L) }
        .sortedWith(compareByDescending<RankedApp> { it.weekMillis }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.label })
}

fun filterApps(apps: List<RankedApp>, query: String): List<RankedApp> {
    val term = query.trim()
    return if (term.isEmpty()) apps else apps.filter { it.label.contains(term, ignoreCase = true) }
}

data class SelectionResult(val selected: List<String>, val limitReached: Boolean)

/** Removing is always allowed; adding past [limit] leaves the selection as it was. */
fun toggleSelection(selected: List<String>, packageName: String, limit: Int): SelectionResult = when {
    packageName in selected -> SelectionResult(selected - packageName, false)
    selected.size >= limit -> SelectionResult(selected, true)
    else -> SelectionResult(selected + packageName, false)
}
