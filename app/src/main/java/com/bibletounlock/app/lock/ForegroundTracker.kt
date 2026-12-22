package com.bibletounlock.app.lock

enum class UsageEventType { RESUMED, PAUSED, STOPPED, SCREEN_OFF, KEYGUARD_SHOWN, SHUTDOWN }

data class UsageEvent(
    val time: Long,
    val type: UsageEventType,
    val packageName: String? = null,
    val className: String? = null,
)

fun interface UsageEventSource {
    /** Relevant events with [from] <= time < [until], in system order. */
    fun between(from: Long, until: Long): List<UsageEvent>
}

/**
 * Works out which app is in front from usage events. Each query overlaps the previous one by [marginMillis]
 * because events can be recorded late; the overlap is replayed in time order, so late events land where they belong
 * and repeated ones change nothing. Not thread-safe.
 */
class ForegroundTracker(
    private val marginMillis: Long = 5_000,
    private val lookbackMillis: Long = 12 * 60 * 60_000L,
) {
    private data class Activity(val packageName: String, val className: String?)

    private data class State(
        /** Most recently resumed last. Several can be resumed during a transition or in split screen. */
        val resumed: List<Activity> = emptyList(),
        val pausedAt: Map<Activity, Long> = emptyMap(),
        val lastPaused: Pair<String, Long>? = null,
    )

    /** State before [horizon]; everything later is kept in [recent] so it can be replayed. */
    private var settled = State()
    private var recent = emptyList<UsageEvent>()
    private var horizon: Long? = null

    /** Start of the next query. */
    fun queryFrom(now: Long): Long {
        val from = horizon
        return when {
            from == null || now - from > lookbackMillis -> now - lookbackMillis
            now < from -> now - marginMillis // the clock was set back
            else -> from
        }
    }

    /** Takes the events since [queryFrom] and returns the package in front, or null if there is none. */
    fun update(events: List<UsageEvent>, now: Long): String? {
        val from = queryFrom(now)
        val previous = horizon
        if (previous != null && now - previous > lookbackMillis) {
            settled = State()
            recent = emptyList()
        } else if (previous != null && now < previous) {
            settled = recent.fold(settled, ::apply)
            recent = emptyList()
        }
        val merged = (recent + events.filter { it.time >= from }).distinct().sortedBy { it.time }
        val state = merged.fold(settled, ::apply)
        val newHorizon = now - marginMillis
        val (old, keep) = merged.partition { it.time < newHorizon }
        settled = old.fold(settled, ::apply)
        recent = keep
        horizon = newHorizon
        return state.resumed.lastOrNull()?.packageName
            // Between two screens of one app nothing is resumed for a moment; that is not leaving the app.
            ?: state.lastPaused?.takeIf { now - it.second in 0 until TRANSITION_MILLIS }?.first
    }

    private fun apply(state: State, event: UsageEvent): State {
        val packageName = event.packageName
        return when (event.type) {
            UsageEventType.SCREEN_OFF, UsageEventType.KEYGUARD_SHOWN, UsageEventType.SHUTDOWN -> State()
            UsageEventType.RESUMED -> {
                val activity = Activity(packageName ?: return state, event.className)
                state.copy(resumed = state.resumed - activity + activity, lastPaused = null)
            }
            UsageEventType.PAUSED -> {
                val activity = Activity(packageName ?: return state, event.className)
                state.copy(
                    resumed = state.resumed - activity,
                    pausedAt = state.pausedAt.filterValues { event.time - it <= STOP_AFTER_PAUSE_MILLIS } + (activity to event.time),
                    lastPaused = packageName to event.time,
                )
            }
            UsageEventType.STOPPED -> {
                val activity = Activity(packageName ?: return state, event.className)
                val pausedAt = state.pausedAt[activity]
                // Events carry no instance id. After "pause X, resume X", a stop belongs to the older instance of X.
                val olderInstance = pausedAt != null && event.time - pausedAt <= STOP_AFTER_PAUSE_MILLIS
                state.copy(
                    resumed = if (olderInstance) state.resumed else state.resumed - activity,
                    pausedAt = state.pausedAt - activity,
                )
            }
        }
    }

    private companion object {
        const val STOP_AFTER_PAUSE_MILLIS = 15_000L
        const val TRANSITION_MILLIS = 1_000L
    }
}
