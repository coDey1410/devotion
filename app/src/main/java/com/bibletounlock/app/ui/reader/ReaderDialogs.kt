package com.bibletounlock.app.ui.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.bibletounlock.app.R
import kotlin.math.roundToInt

@Composable
fun TextSizeDialog(current: Float, onChange: (Float) -> Unit, onClose: () -> Unit) {
    var scale by remember { mutableFloatStateOf(current) }
    val label = stringResource(R.string.reader_text_size)
    val percent = stringResource(R.string.reader_text_size_value, (scale * 100).roundToInt())
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.reader_text_size_sample),
                    fontFamily = FontFamily.Serif,
                    fontSize = (19 * scale).sp,
                    lineHeight = (30 * scale).sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Slider(
                    value = scale,
                    onValueChange = { scale = it },
                    onValueChangeFinished = { onChange(scale) },
                    valueRange = ReaderViewModel.TEXT_SCALE_RANGE,
                    steps = 7,
                    modifier = Modifier.semantics {
                        contentDescription = label
                        stateDescription = percent
                    },
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.reader_close)) } },
    )
}

@Composable
fun IntroDialog(intro: BookIntro, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { IntroCard(intro) } },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.reader_close)) } },
    )
}
