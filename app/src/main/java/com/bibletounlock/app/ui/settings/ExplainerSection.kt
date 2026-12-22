package com.bibletounlock.app.ui.settings

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.explain.ExplainPrompt
import com.bibletounlock.app.explain.KeyStatus
import com.bibletounlock.app.ui.theme.BigButton

private const val KEY_PAGE = "https://aistudio.google.com/apikey"

/** The only place where the chatbot is set up: a guide to getting a key, and the field to paste it in. */
@Composable
fun ExplainerSection() {
    val container = LocalContext.current.appContainer
    val viewModel: KeyViewModel = viewModel(
        factory = viewModelFactory { initializer { KeyViewModel(container.apiKeys, container.keyChecker) } },
    )
    val status by viewModel.status.collectAsStateWithLifecycle()
    val entry by viewModel.entry.collectAsStateWithLifecycle()
    Group(stringResource(R.string.explain_settings_title, ExplainPrompt.NAME)) {
        when (status) {
            null -> RowText(stringResource(R.string.explain_key_label), null, Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
            KeyStatus.READY -> KeyReady(viewModel::remove)
            KeyStatus.NONE -> KeyGuide(R.string.explain_setup_body, entry, viewModel::onTyping, viewModel::submit)
            KeyStatus.REJECTED -> KeyGuide(R.string.explain_setup_rejected, entry, viewModel::onTyping, viewModel::submit)
        }
    }
}

@Composable
private fun KeyReady(onRemove: () -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        RowText(
            stringResource(R.string.explain_ready_title, ExplainPrompt.NAME),
            stringResource(R.string.explain_ready_body, ExplainPrompt.NAME),
        )
    }
    TextButton(onClick = onRemove, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text(stringResource(R.string.explain_settings_remove))
    }
}

@Composable
fun KeyGuide(@StringRes body: Int, entry: KeyEntry, onTyping: () -> Unit, onSubmit: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val opened = stringResource(if (open) R.string.explain_setup_open else R.string.explain_setup_closed)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button) { open = !open }
            .semantics { stateDescription = opened }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(stringResource(R.string.explain_setup_title, ExplainPrompt.NAME), stringResource(body), Modifier.weight(1f))
        Icon(
            if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    AnimatedVisibility(open) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
        ) {
            val links = LocalUriHandler.current
            Step(1, R.string.explain_step_open) {
                // Fails only on a phone without a browser; the address is in the text for that case.
                FilledTonalButton(onClick = { runCatching { links.openUri(KEY_PAGE) } }) {
                    Text(stringResource(R.string.explain_step_open_button))
                }
            }
            Step(2, R.string.explain_step_create)
            Step(3, R.string.explain_step_copy)
            Step(4, R.string.explain_step_paste) { KeyField(entry, onTyping, onSubmit) }
            Text(
                stringResource(R.string.explain_key_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Step(number: Int, @StringRes text: Int, content: @Composable () -> Unit = {}) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(32.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        ) {
            Text("$number", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f).padding(top = 5.dp)) {
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
            content()
        }
    }
}

@Composable
private fun KeyField(entry: KeyEntry, onTyping: () -> Unit, onSubmit: (String) -> Unit) {
    // Not saveable: a key must not end up in the saved state of the screen.
    var key by remember { mutableStateOf("") }
    val checking = entry == KeyEntry.CHECKING
    val problem = when (entry) {
        KeyEntry.IDLE, KeyEntry.CHECKING -> null
        KeyEntry.NOT_A_KEY -> R.string.explain_key_invalid
        KeyEntry.REJECTED -> R.string.explain_key_rejected
        KeyEntry.OFFLINE -> R.string.explain_key_offline
        KeyEntry.FAILED -> R.string.explain_key_failed
    }
    OutlinedTextField(
        value = key,
        onValueChange = { key = it; onTyping() },
        label = { Text(stringResource(R.string.explain_key_label)) },
        enabled = !checking,
        isError = problem != null,
        supportingText = problem?.let { { Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) } },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit(key) }),
        modifier = Modifier.fillMaxWidth(),
    )
    BigButton(
        stringResource(if (checking) R.string.explain_key_checking else R.string.explain_key_save),
        { onSubmit(key) },
        enabled = key.isNotBlank() && !checking,
    )
}
