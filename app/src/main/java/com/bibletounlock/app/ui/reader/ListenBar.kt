package com.bibletounlock.app.ui.reader

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bibletounlock.app.R
import com.bibletounlock.app.speech.NarrationState
import com.bibletounlock.app.speech.NarrationStatus
import com.bibletounlock.app.speech.Narrator
import java.text.NumberFormat

class ListenActions(
    val onPlay: () -> Unit,
    val onPause: () -> Unit,
    val onSkip: (seconds: Int) -> Unit,
    val onRate: (Float) -> Unit,
    val onClose: () -> Unit,
)

@Composable
fun ListenBar(state: NarrationState, actions: ListenActions) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0), bottomEnd = CornerSize(0)),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 12.dp)) {
            when (state.status) {
                NarrationStatus.NO_VOICE -> Problem(R.string.reader_listen_no_voice, showSettings = true)
                NarrationStatus.FAILED -> Problem(R.string.reader_listen_failed, showSettings = false)
                else -> Unit
            }
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val canSkip = state.status in setOf(NarrationStatus.PLAYING, NarrationStatus.PAUSED, NarrationStatus.FINISHED)
                SpeedButton(state.rate, actions.onRate)
                SkipButton(R.drawable.ic_back_10, R.string.reader_listen_back, canSkip) { actions.onSkip(-Narrator.SKIP_SECONDS) }
                PlayButton(state.status, actions)
                SkipButton(
                    R.drawable.ic_forward_10, R.string.reader_listen_forward,
                    enabled = canSkip && state.status != NarrationStatus.FINISHED,
                ) { actions.onSkip(Narrator.SKIP_SECONDS) }
                IconButton(onClick = actions.onClose) {
                    Icon(Icons.Default.Close, stringResource(R.string.reader_listen_close))
                }
            }
        }
    }
}

@Composable
private fun PlayButton(status: NarrationStatus, actions: ListenActions) {
    val active = status == NarrationStatus.PLAYING || status == NarrationStatus.PREPARING
    FilledIconButton(onClick = if (active) actions.onPause else actions.onPlay, modifier = Modifier.size(64.dp)) {
        when (status) {
            NarrationStatus.PREPARING -> {
                val label = stringResource(R.string.reader_listen_preparing)
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp).semantics { contentDescription = label },
                )
            }
            NarrationStatus.PLAYING -> Icon(painterResource(R.drawable.ic_pause), stringResource(R.string.reader_listen_pause))
            else -> Icon(Icons.Default.PlayArrow, stringResource(R.string.reader_listen_play))
        }
    }
}

@Composable
private fun SkipButton(@DrawableRes icon: Int, @StringRes label: Int, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), stringResource(label, Narrator.SKIP_SECONDS), Modifier.size(32.dp))
    }
}

@Composable
private fun SpeedButton(rate: Float, onRate: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val description = stringResource(R.string.reader_listen_speed, format(rate))
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = description }) {
            Text(stringResource(R.string.reader_listen_rate, format(rate)))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Narrator.RATES.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.reader_listen_rate, format(option))) },
                    trailingIcon = {
                        if (option == rate) Icon(Icons.Default.Check, stringResource(R.string.reader_listen_rate_selected))
                    },
                    onClick = { open = false; onRate(option) },
                )
            }
        }
    }
}

@Composable
private fun Problem(@StringRes message: Int, showSettings: Boolean) {
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = 12.dp)) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
        if (showSettings) {
            TextButton(onClick = { openVoiceSettings(context) }) { Text(stringResource(R.string.reader_listen_settings)) }
        }
    }
}

private fun format(rate: Float): String = NumberFormat.getNumberInstance().format(rate.toDouble())

/** Not a public constant, but the long-standing way in; the general settings are the fallback. */
private fun openVoiceSettings(context: Context) {
    try {
        context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
    }
}
