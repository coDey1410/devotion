package com.bibletounlock.app.ui.checklist

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.ui.settings.CheckRow
import com.bibletounlock.app.ui.settings.ShellTopBar
import kotlinx.coroutines.launch

@Composable
fun ChecklistScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel: ChecklistViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = context.applicationContext
                val container = app.appContainer
                ChecklistViewModel(
                    vendor = classifyOem(Build.MANUFACTURER),
                    permissions = AndroidPermissionReader(app, container.usage),
                    confirmations = PrefsConfirmationStore(app),
                    lock = container.lock,
                )
            }
        },
    )
    val steps by viewModel.steps.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val failed = stringResource(R.string.shell_check_open_failed)
    fun report(opened: Boolean) {
        if (!opened) scope.launch { snackbar.showSnackbar(failed) }
    }
    val requestNotifications = rememberNotificationRequest(viewModel::refresh)

    Scaffold(
        topBar = { ShellTopBar(stringResource(R.string.shell_check_title), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.shell_check_intro))
            Text(
                stringResource(R.string.shell_check_progress, steps.count { it.done }, steps.size),
                style = MaterialTheme.typography.titleMedium,
            )
            steps.forEach { step ->
                StepCard(
                    step = step,
                    vendor = viewModel.vendor,
                    onOpen = {
                        when (step.item) {
                            ChecklistItem.USAGE -> report(context.openUsageAccess())
                            ChecklistItem.OVERLAY -> report(context.openOverlaySettings())
                            ChecklistItem.BATTERY -> report(context.openBatterySettings())
                            ChecklistItem.AUTOSTART -> report(context.openAutostart(viewModel.vendor))
                            ChecklistItem.NOTIFICATIONS -> requestNotifications()
                        }
                    },
                    onConfirm = viewModel::confirmAutostart,
                )
            }
            if (Build.VERSION.SDK_INT >= 33) {
                Text(
                    stringResource(R.string.shell_check_restricted),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { report(context.openAppDetails()) }) {
                Text(stringResource(R.string.shell_check_app_info))
            }
        }
    }
}

@Composable
private fun StepCard(step: ChecklistStep, vendor: OemVendor, onOpen: () -> Unit, onConfirm: (Boolean) -> Unit) {
    val app = stringResource(R.string.app_name)
    val (title, body) = when (step.item) {
        ChecklistItem.USAGE -> R.string.shell_check_usage_title to R.string.shell_check_usage_body
        ChecklistItem.OVERLAY -> R.string.shell_check_overlay_title to R.string.shell_check_overlay_body
        ChecklistItem.BATTERY -> R.string.shell_check_battery_title to R.string.shell_check_battery_body
        ChecklistItem.NOTIFICATIONS -> R.string.shell_check_notif_title to R.string.shell_check_notif_body
        ChecklistItem.AUTOSTART -> when (vendor) {
            OemVendor.SAMSUNG -> R.string.shell_check_samsung_title to R.string.shell_check_samsung_body
            OemVendor.XIAOMI -> R.string.shell_check_xiaomi_title to R.string.shell_check_xiaomi_body
            OemVendor.VIVO -> R.string.shell_check_vivo_title to R.string.shell_check_vivo_body
            OemVendor.OPLUS, OemVendor.OTHER -> R.string.shell_check_oplus_title to R.string.shell_check_oplus_body
        }
    }
    val status = when {
        step.done -> R.string.shell_check_done
        step.item == ChecklistItem.NOTIFICATIONS -> R.string.shell_check_optional
        else -> R.string.shell_check_todo
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(status),
                style = MaterialTheme.typography.labelLarge,
                color = if (step.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(stringResource(body, app))
            if (step.item == ChecklistItem.AUTOSTART) {
                Text(
                    stringResource(R.string.shell_check_confirm_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!step.done || step.item == ChecklistItem.AUTOSTART) {
                FilledTonalButton(onClick = onOpen) { Text(stringResource(R.string.shell_check_open)) }
            }
            if (step.item == ChecklistItem.AUTOSTART) {
                CheckRow(stringResource(R.string.shell_check_confirm), step.done, onConfirm)
            }
        }
    }
}
