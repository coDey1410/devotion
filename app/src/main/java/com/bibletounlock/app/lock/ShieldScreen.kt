package com.bibletounlock.app.lock

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bibletounlock.app.R
import kotlinx.coroutines.delay

@Composable
internal fun ShieldScreen(state: ShieldState.Visible, actions: ShieldOverlay.Actions) {
    val pauseSeconds = state.pauseSeconds.coerceIn(3, 5)
    var secondsLeft by remember(state.id) { mutableIntStateOf(pauseSeconds) }
    LaunchedEffect(state.id) {
        while (secondsLeft > 0) {
            delay(1_000)
            secondsLeft--
        }
    }
    val ready = secondsLeft == 0

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primaryContainer) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    BreathingCircle(state.id, pauseSeconds)
                    val spoken = pluralStringResource(R.plurals.lock_pause_seconds, secondsLeft, secondsLeft)
                    Text(
                        if (ready) "" else "$secondsLeft",
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = if (ready) Modifier else Modifier.semantics { contentDescription = spoken },
                    )
                }
                Spacer(Modifier.size(32.dp))
                Message(state)
                Spacer(Modifier.size(28.dp))
                Choices(state, ready, actions)
            }
        }
    }
}

@Composable
private fun Message(state: ShieldState.Visible) {
    val app = state.label
    val (title, body) = when (state.reason) {
        ShieldReason.BANK_EMPTY -> R.string.lock_empty_title to R.string.lock_empty_body
        ShieldReason.QUIET_WINDOW -> R.string.lock_quiet_title to R.string.lock_quiet_body
        ShieldReason.CONSCIOUS_PAUSE -> R.string.lock_pause_title to R.string.lock_pause_body
    }
    Text(
        stringResource(title, app),
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.displaySmall,
        textAlign = TextAlign.Center,
    )
    state.opensToday?.takeIf { it > 0 }?.let { opens ->
        Spacer(Modifier.size(8.dp))
        Text(
            pluralStringResource(R.plurals.lock_opens_today, opens, app, opens),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
    Spacer(Modifier.size(12.dp))
    Text(stringResource(body, app), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
}

@Composable
private fun Choices(state: ShieldState.Visible, ready: Boolean, actions: ShieldOverlay.Actions) {
    val waiting = stringResource(R.string.lock_button_waiting)
    val button = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    val gated = if (ready) button else button.semantics { stateDescription = waiting }
    val onBlock = LocalContentColor.current
    val main = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        disabledContainerColor = onBlock.copy(alpha = 0.16f),
        disabledContentColor = onBlock.copy(alpha = 0.7f),
    )
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        if (state.reason == ShieldReason.CONSCIOUS_PAUSE) {
            Button(actions::continueUse, gated, enabled = ready, colors = main) { ButtonText(continueLabel(state.balanceSeconds)) }
        } else {
            val read = if (state.reason == ShieldReason.QUIET_WINDOW) R.string.lock_read_and_bank else R.string.lock_read_to_unlock
            Button(actions::read, gated, enabled = ready, colors = main) { ButtonText(stringResource(read)) }
            if (state.peeksLeft > 0) {
                OutlinedButton(
                    actions::peek, gated, enabled = ready,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = onBlock, disabledContentColor = onBlock.copy(alpha = 0.7f)),
                    border = BorderStroke(2.dp, onBlock.copy(alpha = 0.5f)),
                ) {
                    ButtonText(pluralStringResource(R.plurals.lock_peek, state.peekMinutes, state.peekMinutes))
                }
            }
            Text(
                if (state.peeksLeft > 0) {
                    pluralStringResource(R.plurals.lock_peeks_left, state.peeksLeft, state.peeksLeft)
                } else {
                    stringResource(R.string.lock_no_peeks_left)
                },
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
        // Leaving is never delayed.
        TextButton(actions::goHome, button, colors = ButtonDefaults.textButtonColors(contentColor = onBlock)) { ButtonText(stringResource(R.string.lock_leave)) }
    }
}

@Composable
private fun ButtonText(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)

@Composable
private fun continueLabel(balanceSeconds: Long): String {
    val minutes = (balanceSeconds / 60).toInt()
    return if (minutes == 0) {
        stringResource(R.string.lock_continue_under_minute)
    } else {
        pluralStringResource(R.plurals.lock_continue, minutes, minutes)
    }
}

/** One slow breath that lasts as long as the pause; still when the user has turned animations off. */
@Composable
private fun BreathingCircle(id: Long, seconds: Int) {
    val context = LocalContext.current
    val animate = remember(id) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val size = remember(id) { Animatable(if (animate) SMALL else 1f) }
    LaunchedEffect(id) {
        if (animate) {
            val half = tween<Float>(seconds * 500, easing = FastOutSlowInEasing)
            size.animateTo(1f, half)
            size.animateTo(SMALL, half)
        }
    }
    Box(
        Modifier.size(168.dp)
            .graphicsLayer { scaleX = size.value; scaleY = size.value }
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
    )
}

private const val SMALL = 0.6f
