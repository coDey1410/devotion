package com.bibletounlock.app.ui.home

import android.content.pm.PackageManager
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.bibletounlock.app.ui.theme.BigButton
import com.bibletounlock.app.ui.theme.ColorBlock
import com.bibletounlock.app.ui.theme.FatBar
import com.bibletounlock.app.ui.theme.RollingNumber
import com.bibletounlock.app.ui.tour.TourStop
import com.bibletounlock.app.ui.tour.tourTarget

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
    val minutes = (state.balanceSeconds / 60).toInt()
    val under = state.balanceSeconds in 1..59
    val spoken = if (under) stringResource(R.string.shell_home_banked_under) else stringResource(R.string.shell_home_banked, minutes)
    val room = stringResource(R.string.shell_home_cap, state.bankCapMinutes)
    ColorBlock(
        Modifier.fillMaxWidth().tourTarget(TourStop.BANK).clearAndSetSemantics { contentDescription = "$spoken. $room" },
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        padding = PaddingValues(24.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            RollingNumber(minutes, MaterialTheme.typography.displayLarge) { if (it == 0 && under) "<1" else "$it" }
            Text(
                stringResource(R.string.shell_home_banked_unit),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 10.dp, bottom = 14.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        FatBar(
            state.balanceSeconds / (state.bankCapMinutes * 60f),
            color = MaterialTheme.colorScheme.secondaryContainer,
            track = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.22f),
        )
        Spacer(Modifier.height(8.dp))
        Text(room, style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanCard(state: HomeUiState, onOpenChapter: (ChapterRef) -> Unit, onChoosePlan: (ReadingPlan) -> Unit) {
    val status = state.plan
    val next = status.next
    ColorBlock(Modifier.fillMaxWidth()) {
        if (next == null) {
            SectionTitle(stringResource(R.string.shell_home_plan_done, planTitle(status.plan)))
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.otherPlans.forEach { plan ->
                    FilledTonalButton(onClick = { onChoosePlan(plan) }) { Text(planTitle(plan)) }
                }
            }
            return@ColorBlock
        }
        Text(
            stringResource(R.string.shell_home_next, planTitle(status.plan)),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            status.nextLabel.orEmpty(),
            style = MaterialTheme.typography.displaySmall,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(16.dp))
        BigButton(pluralStringResource(R.plurals.shell_home_read_for, state.rewardMinutes, state.rewardMinutes), { onOpenChapter(next) }, Modifier.tourTarget(TourStop.READ))
        Spacer(Modifier.height(20.dp))
        FatBar(status.completedChapters / status.plan.chapters.size.toFloat())
        Spacer(Modifier.height(8.dp))
        val read = stringResource(R.string.shell_home_plan_progress, status.completedChapters, status.plan.chapters.size)
        val left = status.estimatedDaysLeft
        Text(
            if (left > 0) "$read. ${pluralStringResource(R.plurals.shell_home_plan_left, left, left)}" else read,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun StatTiles(state: HomeUiState) {
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatTile(
            state.streakDays, pluralStringResource(R.plurals.shell_home_streak_unit, state.streakDays),
            MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, Modifier.weight(1f),
        )
        StatTile(
            state.peeksLeft, pluralStringResource(R.plurals.shell_home_peeks_unit, state.peeksLeft),
            MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatTile(value: Int, unit: String, color: Color, contentColor: Color, modifier: Modifier) {
    ColorBlock(modifier.fillMaxHeight().clearAndSetSemantics { contentDescription = "$value $unit" }, color, contentColor) {
        RollingNumber(value, MaterialTheme.typography.displayMedium)
        Text(unit, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun VerseCard(verse: DailyVerse, onOpenChapter: (ChapterRef) -> Unit) {
    ColorBlock(
        Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        onClick = { onOpenChapter(ChapterRef(verse.ref.bookId, verse.ref.chapter)) },
        padding = PaddingValues(24.dp),
    ) {
        Text(
            stringResource(R.string.shell_home_verse),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(12.dp))
        Text(verse.text, style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, lineHeight = 31.sp))
        Spacer(Modifier.height(12.dp))
        Text(verse.reference, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun LockedAppsSection(state: HomeUiState, onOpenApps: () -> Unit) {
    ColorBlock(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.shell_home_apps), Modifier.weight(1f))
            TextButton(onClick = onOpenApps, modifier = Modifier.tourTarget(TourStop.APPS)) {
                Text(
                    stringResource(
                        if (state.lockedApps.isEmpty()) R.string.shell_home_apps_choose else R.string.shell_home_apps_manage,
                    ),
                )
            }
        }
        if (state.lockedApps.isEmpty()) {
            Text(stringResource(R.string.shell_home_apps_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
                Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(app.packageName)
                Spacer(Modifier.width(16.dp))
                RowText(app.label, lockState, Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun ActivitySection(state: HomeUiState) {
    ColorBlock(Modifier.fillMaxWidth()) {
        SectionTitle(stringResource(R.string.shell_home_activity), Modifier.padding(bottom = 8.dp))
        if (state.activity.isEmpty()) {
            Text(stringResource(R.string.shell_home_activity_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.activity.forEach { row ->
            val time = DateUtils.getRelativeTimeSpanString(
                row.timestamp.coerceAtMost(state.now), state.now, DateUtils.MINUTE_IN_MILLIS,
            ).toString()
            val amount = LocalResources.current.durationText(row.seconds)
            val earned = row.type == LedgerType.EARN_READING
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) {},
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
                Text(
                    stringResource(if (earned) R.string.shell_home_earned else R.string.shell_home_spent, amount),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (earned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
