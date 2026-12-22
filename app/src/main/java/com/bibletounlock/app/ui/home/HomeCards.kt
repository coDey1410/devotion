package com.bibletounlock.app.ui.home

import android.content.pm.PackageManager
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bibletounlock.app.R
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.DailyVerse
import com.bibletounlock.app.domain.LedgerType
import com.bibletounlock.app.domain.LockedApp
import com.bibletounlock.app.domain.ReadingPlan
import com.bibletounlock.app.ui.apps.AppIcon
import com.bibletounlock.app.ui.settings.RowText
import com.bibletounlock.app.ui.settings.SectionTitle
import com.bibletounlock.app.ui.settings.planTitle

@Composable
fun NoticeCard(notice: HomeNotice, onTurnOn: () -> Unit, onRetry: () -> Unit, onOpenChecklist: () -> Unit) {
    val (title, body) = when (notice) {
        HomeNotice.NONE -> return
        HomeNotice.LOCKING_OFF -> R.string.shell_warn_off_title to R.string.shell_warn_off_body
        HomeNotice.USAGE_MISSING -> R.string.shell_warn_permission_title to R.string.shell_warn_usage
        HomeNotice.OVERLAY_MISSING -> R.string.shell_warn_permission_title to R.string.shell_warn_overlay
        HomeNotice.BOTH_MISSING -> R.string.shell_warn_permission_title to R.string.shell_warn_both
        HomeNotice.NOT_RUNNING -> R.string.shell_warn_service_title to R.string.shell_warn_service_body
    }
    val colors = if (notice == HomeNotice.LOCKING_OFF) {
        CardDefaults.cardColors()
    } else {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    Card(Modifier.fillMaxWidth(), colors = colors) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(body))
            when (notice) {
                HomeNotice.LOCKING_OFF -> Button(onClick = onTurnOn) {
                    Text(stringResource(R.string.shell_warn_off_turn_on))
                }
                HomeNotice.NOT_RUNNING -> {
                    Button(onClick = onRetry) { Text(stringResource(R.string.shell_warn_service_retry)) }
                    Button(onClick = onOpenChecklist) { Text(stringResource(R.string.shell_warn_checklist)) }
                }
                else -> Button(onClick = onOpenChecklist) { Text(stringResource(R.string.shell_warn_fix)) }
            }
        }
    }
}

@Composable
fun BankCard(state: HomeUiState) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (state.balanceSeconds in 1..59) {
                    stringResource(R.string.shell_home_banked_under)
                } else {
                    stringResource(R.string.shell_home_banked, (state.balanceSeconds / 60).toInt())
                },
                style = MaterialTheme.typography.displaySmall,
            )
            Text(pluralStringResource(R.plurals.shell_home_peeks, state.peeksLeft, state.peeksLeft))
            if (state.streakDays > 0) {
                Text(pluralStringResource(R.plurals.shell_home_streak, state.streakDays, state.streakDays))
            }
        }
    }
}

@Composable
fun PlanCard(state: HomeUiState, onOpenChapter: (ChapterRef) -> Unit, onChoosePlan: (ReadingPlan) -> Unit) {
    val status = state.plan
    val next = status.next
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (next == null) {
            SectionTitle(stringResource(R.string.shell_home_plan_done, planTitle(status.plan)))
            state.otherPlans.forEach { plan ->
                OutlinedButton(onClick = { onChoosePlan(plan) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(planTitle(plan))
                }
            }
            return@Column
        }
        SectionTitle(stringResource(R.string.shell_home_next, planTitle(status.plan)))
        Button(onClick = { onOpenChapter(next) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(
                stringResource(R.string.shell_home_read, status.nextLabel.orEmpty()),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Text(pluralStringResource(R.plurals.shell_home_reward, state.rewardMinutes, state.rewardMinutes))
        Text(
            stringResource(R.string.shell_home_plan_progress, status.completedChapters, status.plan.chapters.size),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (status.estimatedDaysLeft > 0) {
            Text(
                pluralStringResource(R.plurals.shell_home_plan_left, status.estimatedDaysLeft, status.estimatedDaysLeft),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun VerseCard(verse: DailyVerse, onOpenChapter: (ChapterRef) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(stringResource(R.string.shell_home_verse))
            Text(verse.text, style = MaterialTheme.typography.bodyLarge)
            Text(verse.reference, style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = { onOpenChapter(ChapterRef(verse.ref.bookId, verse.ref.chapter)) }) {
                Text(stringResource(R.string.shell_home_verse_open))
            }
        }
    }
}

@Composable
fun LockedAppsSection(state: HomeUiState, onOpenApps: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.shell_home_apps))
        if (state.lockedApps.isEmpty()) Text(stringResource(R.string.shell_home_apps_empty))
        val lockState = stringResource(
            when (state.lockState) {
                AppLockState.LOCKING_OFF -> R.string.shell_state_off
                AppLockState.NOT_WORKING -> R.string.shell_state_not_working
                AppLockState.QUIET -> R.string.shell_state_quiet
                AppLockState.FREE -> R.string.shell_state_free
                AppLockState.OPEN -> R.string.shell_state_open
                AppLockState.LOCKED_EMPTY -> R.string.shell_state_empty
            },
        )
        state.lockedApps.forEach { app ->
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(app.packageName)
                Spacer(Modifier.width(16.dp))
                RowText(app.label, lockState, Modifier.weight(1f))
            }
        }
        TextButton(onClick = onOpenApps) {
            Text(
                stringResource(
                    if (state.lockedApps.isEmpty()) R.string.shell_home_apps_choose else R.string.shell_home_apps_manage,
                ),
            )
        }
    }
}

@Composable
fun ActivitySection(state: HomeUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.shell_home_activity))
        if (state.activity.isEmpty()) Text(stringResource(R.string.shell_home_activity_empty))
        state.activity.forEach { row ->
            val time = DateUtils.getRelativeTimeSpanString(
                row.timestamp.coerceAtMost(state.now), state.now, DateUtils.MINUTE_IN_MILLIS,
            ).toString()
            val amount = LocalResources.current.durationText(row.seconds)
            val earned = row.type == LedgerType.EARN_READING
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowText(
                    if (earned) {
                        stringResource(R.string.shell_home_activity_reading)
                    } else {
                        appLabel(row.packageName, state.lockedApps)
                    },
                    time,
                    Modifier.weight(1f),
                )
                Text(stringResource(if (earned) R.string.shell_home_earned else R.string.shell_home_spent, amount))
            }
        }
    }
}

/** An app may have been removed from the list, or uninstalled, since the entry was written. */
@Composable
private fun appLabel(packageName: String?, lockedApps: List<LockedApp>): String {
    val packages = LocalContext.current.packageManager
    val label = remember(packageName, lockedApps) {
        lockedApps.find { it.packageName == packageName }?.label ?: packageName?.let {
            try {
                packages.getApplicationLabel(packages.getApplicationInfo(it, 0)).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
    }
    return label ?: stringResource(R.string.shell_home_activity_unknown_app)
}
