package com.bibletounlock.app.ui.tour

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bibletounlock.app.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val DIM = Color(0xD914110B)
private val GAP = 8.dp
private val EDGE = 16.dp
private val ARROW_WIDTH = 28.dp
private val ARROW_HEIGHT = 14.dp

/**
 * Dims the screen except for one thing at a time, and explains it in a speech bubble that points at it. A tap anywhere
 * goes on; Back or Skip ends the tour. Has to fill the window, because targets are measured from its corner.
 */
@Composable
fun CoachMarks(tour: Tour, targets: TourTargets, onDone: () -> Unit) {
    val stops = remember(tour) { tour.stops.filter { it in targets } }
    var index by rememberSaveable(tour) { mutableIntStateOf(0) }
    val stop = stops.getOrNull(index)
    val target = stop?.let { targets[it] }
    val currentOnDone by rememberUpdatedState(onDone)
    val next: () -> Unit = { if (index < stops.lastIndex) index += 1 else currentOnDone() }
    BackHandler(onBack = onDone)

    val density = LocalDensity.current
    LaunchedEffect(target) {
        // With some room around it, clear of the fade above the tab bar.
        val size = target?.coordinates?.takeIf { it.isAttached }?.size ?: return@LaunchedEffect
        val room = with(density) { 48.dp.toPx() }
        target.requester.bringIntoView(Rect(0f, -room, size.width.toFloat(), size.height + room))
    }

    Box(Modifier.fillMaxSize().pointerInput(stops) { detectTapGestures { next() } }) {
        val spot = target?.bounds()?.let { with(density) { spotlight(it) } }
        if (stop != null && spot != null) {
            Spotlight(spot)
            key(stop) {
                Bubble(spot) { BubbleContent(stop, index, stops.size, onSkip = onDone, onNext = next) }
            }
        } else {
            // Its target has gone, for example because the screen changed underneath.
            Canvas(Modifier.fillMaxSize()) { drawRect(DIM) }
            LaunchedEffect(stop) { if (stop == null || stop !in targets) next() }
        }
    }
}

/** A circle around small things, a pill around wide ones, and a circle in the middle of whole areas. */
internal fun Density.spotlight(target: Rect): Rect {
    val small = 130.dp.toPx()
    return when {
        target.height > 320.dp.toPx() -> Rect(target.center, 76.dp.toPx())
        target.width <= small && target.height <= small -> Rect(target.center, max(target.width, target.height) / 2 + 6.dp.toPx())
        else -> target.inflate(6.dp.toPx())
    }
}

@Composable
private fun Spotlight(spot: Rect) {
    val shown by animateRectAsState(spot, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow), label = "spot")
    val ring = MaterialTheme.colorScheme.secondaryContainer
    Canvas(Modifier.fillMaxSize()) {
        val circle = abs(shown.width - shown.height) < 1f
        val round = CornerRadius(if (circle) shown.width / 2 else minOf(shown.height / 2, 34.dp.toPx()))
        val hole = RoundRect(shown, round)
        val shade = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, size.width, size.height))
            addRoundRect(hole)
        }
        drawPath(shade, DIM)
        drawRoundRect(ring, shown.topLeft, shown.size, round, Stroke(3.dp.toPx()))
    }
}

internal class BubblePlace(val below: Boolean, val room: Int)

/** On the side with more room, between the screen's [top] and [bottom] edges. */
internal fun bubblePlace(spot: Rect, top: Int, bottom: Int, gap: Int): BubblePlace {
    val above = (spot.top - top).toInt() - gap
    val under = (bottom - spot.bottom).toInt() - gap
    return BubblePlace(under >= above, max(above, under).coerceAtLeast(0))
}

@Composable
private fun Bubble(spot: Rect, content: @Composable () -> Unit) {
    val color = MaterialTheme.colorScheme.secondaryContainer
    val insets = WindowInsets.safeDrawing
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
    Layout(
        content = {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = color,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                content = content,
            )
            Canvas(Modifier.size(ARROW_WIDTH, ARROW_HEIGHT)) {
                drawPath(
                    Path().apply { moveTo(0f, size.height); lineTo(size.width / 2, 0f); lineTo(size.width, size.height); close() },
                    color,
                )
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { (bubbleMeasurable, arrowMeasurable), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val edge = EDGE.roundToPx()
        val arrow = arrowMeasurable.measure(Constraints())
        val place = bubblePlace(
            spot, insets.getTop(this) + edge, height - insets.getBottom(this) - edge, GAP.roundToPx() + arrow.height,
        )
        val left = insets.getLeft(this, LayoutDirection.Ltr) + edge
        val right = width - insets.getRight(this, LayoutDirection.Ltr) - edge
        val bubble = bubbleMeasurable.measure(
            Constraints(maxWidth = minOf(right - left, 340.dp.roundToPx()), maxHeight = place.room),
        )
        val center = spot.center.x.roundToInt()
        val x = (center - bubble.width / 2).coerceIn(left, max(left, right - bubble.width))
        val corner = 24.dp.roundToPx()
        val arrowX = (center - arrow.width / 2).coerceIn(x + corner, max(x + corner, x + bubble.width - corner - arrow.width))
        val arrowY = if (place.below) spot.bottom.roundToInt() + GAP.roundToPx() else spot.top.roundToInt() - GAP.roundToPx() - arrow.height
        val y = if (place.below) arrowY + arrow.height else arrowY - bubble.height
        val tip = (arrowX + arrow.width / 2 - x) / bubble.width.toFloat().coerceAtLeast(1f)
        // Grows out of the thing it talks about.
        val origin = TransformOrigin(tip, if (place.below) 0f else 1f)
        layout(width, height) {
            bubble.placeWithLayer(x, y) {
                transformOrigin = origin
                scaleX = 0.8f + 0.2f * pop.value
                scaleY = scaleX
                alpha = pop.value.coerceIn(0f, 1f)
            }
            // One pixel into the bubble, so that no line shows between them.
            arrow.placeWithLayer(arrowX, if (place.below) arrowY + 1 else arrowY - 1) {
                rotationZ = if (place.below) 0f else 180f
                alpha = pop.value.coerceIn(0f, 1f)
            }
        }
    }
}

@Composable
private fun BubbleContent(stop: TourStop, index: Int, count: Int, onSkip: () -> Unit, onNext: () -> Unit) {
    Column(Modifier.padding(start = 22.dp, end = 14.dp, top = 18.dp, bottom = 10.dp)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(end = 8.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(stringResource(stop.title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(stop.body), style = MaterialTheme.typography.bodyMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.tour_progress, index + 1, count), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            val last = index == count - 1
            if (!last) {
                TextButton(
                    onClick = onSkip,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
                ) { Text(stringResource(R.string.tour_skip)) }
            }
            Button(
                onClick = onNext,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) { Text(stringResource(if (last) R.string.tour_done else R.string.tour_next)) }
        }
    }
}
