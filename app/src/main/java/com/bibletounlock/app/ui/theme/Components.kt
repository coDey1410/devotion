package com.bibletounlock.app.ui.theme

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.random.Random

/*
 * Motion here follows Android's "Remove animations" setting: Compose then jumps straight to the end state.
 * Values that change every frame are read while drawing, so nothing is laid out again during an animation.
 */

/** Gives way a little under the finger and springs back. */
@Composable
fun Modifier.bouncy(source: InteractionSource, pressed: Float = 0.96f): Modifier {
    val down by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (down) pressed else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "press",
    )
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/** The main action of a screen. */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        interactionSource = source,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).bouncy(source),
    ) { Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
}

/** For the main action on top of a rust block. */
@Composable
fun butterButton(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.secondaryContainer,
    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
)

/** A flat, rounded block of colour. */
@Composable
fun ColorBlock(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val press = if (onClick != null) Modifier.bouncy(source, pressed = 0.98f) else Modifier
    Surface(modifier.then(press), shape = MaterialTheme.shapes.large, color = color, contentColor = contentColor) {
        val tap = if (onClick != null) {
            Modifier.clickable(source, indication = ripple(), role = Role.Button, onClick = onClick)
        } else {
            Modifier
        }
        Column(tap.padding(padding), content = content)
    }
}

/** A thick progress bar. Decorative: say the same in words next to it. */
@Composable
fun FatBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    val shown = animateFloatAsState(
        progress.coerceIn(0f, 1f), spring(stiffness = Spring.StiffnessLow), label = "progress",
    )
    Box(
        modifier.fillMaxWidth().defaultMinSize(minHeight = 12.dp).drawBehind {
            val round = CornerRadius(size.height / 2)
            drawRoundRect(track, cornerRadius = round)
            val width = size.width * shown.value.coerceIn(0f, 1f)
            if (width > 0f) drawRoundRect(color, size = Size(width.coerceAtLeast(size.height), size.height), cornerRadius = round)
        },
    )
}

/** Rolls to a new number: up when it grows, down when it shrinks. */
@Composable
fun RollingNumber(value: Int, style: TextStyle, modifier: Modifier = Modifier, text: (Int) -> String = Int::toString) {
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            val way = if (targetState > initialState) 1 else -1
            (slideInVertically(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) { it / 2 * way } + fadeIn()) togetherWith
                (slideOutVertically { -it / 2 * way } + fadeOut(tween(120)))
        },
        label = "number",
        modifier = modifier,
    ) { Text(text(it), style = style, maxLines = 1) }
}

/** A choice between a few views, side by side. */
@Composable
fun PillTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).padding(4.dp).selectableGroup(),
    ) {
        labels.forEachIndexed { index, label ->
            val on = index == selected
            val fill by animateColorAsState(
                if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer, label = "tab",
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(fill)
                    .selectable(on, role = Role.Tab) { onSelect(index) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private class Piece(val x: Float, val delay: Float, val sway: Float, val spin: Float, val size: Float, val color: Int)

/** One short shower of paper that does not repeat when the screen is rotated or scrolled back to. */
@Composable
fun Confetti(modifier: Modifier = Modifier) {
    var played by rememberSaveable { mutableStateOf(false) }
    val time = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        time.animateTo(1f, tween(1_800, easing = LinearEasing))
        played = true
    }
    val colors = listOf(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.tertiaryContainer)
    val pieces = remember {
        val random = Random(7)
        List(28) {
            Piece(
                random.nextFloat(), random.nextFloat() * 0.5f, random.nextFloat() * 2 - 1,
                random.nextFloat() * 720 - 360, 6 + random.nextFloat() * 6, random.nextInt(colors.size),
            )
        }
    }
    Canvas(modifier) {
        if (time.value >= 1f) return@Canvas
        pieces.forEach { piece ->
            val t = ((time.value - piece.delay) / (1 - piece.delay)).coerceIn(0f, 1f)
            if (t == 0f) return@forEach
            val side = piece.size.dp.toPx()
            val at = Offset(piece.x * size.width + piece.sway * 32.dp.toPx() * t, (t * t * 0.4f + t * 0.9f) * size.height - side)
            rotate(piece.spin * t, pivot = at) {
                drawRoundRect(
                    colors[piece.color], topLeft = at, size = Size(side, side * 0.6f), cornerRadius = CornerRadius(side / 5),
                    alpha = ((1 - t) * 2).coerceAtMost(1f),
                )
            }
        }
    }
}
