package com.bibletounlock.app.ui.tour

import androidx.annotation.StringRes
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.bibletounlock.app.R

/** One thing the tour points at, in the order it is shown. */
enum class TourStop(@param:StringRes val title: Int, @param:StringRes val body: Int) {
    BANK(R.string.tour_bank_title, R.string.tour_bank_body),
    READ(R.string.tour_read_title, R.string.tour_read_body),
    APPS(R.string.tour_apps_title, R.string.tour_apps_body),
    BIBLE(R.string.tour_bible_title, R.string.tour_bible_body),
    NOTES(R.string.tour_notes_title, R.string.tour_notes_body),
    SETTINGS(R.string.tour_settings_title, R.string.tour_settings_body),
    TEXT(R.string.tour_text_title, R.string.tour_text_body),
    LISTEN(R.string.tour_listen_title, R.string.tour_listen_body),
    TEXT_SIZE(R.string.tour_size_title, R.string.tour_size_body),
    EZRA(R.string.tour_ezra_title, R.string.tour_ezra_body),
}

/** Each is shown once, the first time its screen is open. */
enum class Tour(val stops: List<TourStop>, private val needed: Set<TourStop>) {
    // The read button is missing once a plan is finished.
    HOME(TourStop.entries.subList(0, 6), setOf(TourStop.BANK, TourStop.APPS, TourStop.SETTINGS)),
    READER(TourStop.entries.subList(6, 10), setOf(TourStop.TEXT, TourStop.LISTEN, TourStop.EZRA)),
    ;

    fun isReady(targets: TourTargets) = needed.all { it in targets }
}

/** Where the things the tour points at are on screen. */
class TourTargets {
    class Target(val requester: BringIntoViewRequester) {
        var coordinates: LayoutCoordinates? = null
        private var moves by mutableIntStateOf(0)

        fun place(at: LayoutCoordinates) { coordinates = at; moves++ }

        /** Observable: changes when the target moves. */
        fun bounds(): Rect? {
            moves
            return coordinates?.takeIf { it.isAttached }?.boundsInRoot()?.takeUnless { it.isEmpty }
        }
    }

    private val targets = mutableStateMapOf<TourStop, Target>()

    operator fun get(stop: TourStop): Target? = targets[stop]
    operator fun contains(stop: TourStop) = stop in targets
    fun add(stop: TourStop, target: Target) { targets[stop] = target }

    /** During a transition the next screen may already have put its own in place. */
    fun remove(stop: TourStop, target: Target) { if (targets[stop] === target) targets.remove(stop) }
}

val LocalTourTargets = staticCompositionLocalOf<TourTargets?> { null }

@Composable
fun Modifier.tourTarget(stop: TourStop): Modifier {
    val targets = LocalTourTargets.current ?: return this
    val target = remember { TourTargets.Target(BringIntoViewRequester()) }
    DisposableEffect(targets, stop) {
        targets.add(stop, target)
        onDispose { targets.remove(stop, target) }
    }
    return bringIntoViewRequester(target.requester).onGloballyPositioned(target::place)
}
