package com.bibletounlock.app.lock

/** System surfaces that appear on top of an app without the user leaving it (permission prompts, share sheet). */
private val TRANSIENT_PACKAGES = setOf(
    "android", "com.android.systemui", "com.android.intentresolver",
    "com.android.permissioncontroller", "com.google.android.permissioncontroller",
)

/**
 * Times [packageName] came to the front from another app. Moving between its own screens, system prompts on top of it,
 * and unlocking the phone straight back into it are not counted.
 */
fun countOpens(events: List<UsageEvent>, packageName: String): Int = events.asSequence()
    .filter { it.type == UsageEventType.RESUMED && it.packageName != null && it.packageName !in TRANSIENT_PACKAGES }
    .map { it.packageName }
    .fold(0 to null as String?) { (count, previous), current ->
        (if (current == packageName && previous != packageName) count + 1 else count) to current
    }.first

data class UsageBucket(val packageName: String, val start: Long, val end: Long, val foregroundMillis: Long)

/**
 * Totals per package. Buckets cannot be split, so one that straddles [from] counts only if at least half of it is inside.
 * Some devices return the same day twice; of two buckets that overlap by more than half, the larger one is kept.
 */
fun sumBuckets(buckets: List<UsageBucket>, from: Long): Map<String, Long> = buckets
    .filter { it.foregroundMillis > 0 && it.end > it.start && (it.start + it.end) / 2 >= from }
    .groupBy { it.packageName }
    .mapValues { (_, own) ->
        val kept = mutableListOf<UsageBucket>()
        own.sortedByDescending { it.foregroundMillis }.forEach { bucket ->
            if (kept.none { it.overlapsMostOf(bucket) }) kept += bucket
        }
        kept.sumOf { it.foregroundMillis }
    }

private fun UsageBucket.overlapsMostOf(other: UsageBucket): Boolean {
    val overlap = minOf(end, other.end) - maxOf(start, other.start)
    return overlap * 2 > minOf(end - start, other.end - other.start)
}
