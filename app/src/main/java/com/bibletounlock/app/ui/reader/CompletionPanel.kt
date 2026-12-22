package com.bibletounlock.app.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.bibletounlock.app.R
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Verification
import com.bibletounlock.app.reading.ChoiceQuestion
import com.bibletounlock.app.reading.QuestionKind
import com.bibletounlock.app.reading.ReadingGate
import com.bibletounlock.app.reading.TakeawayCheck
import com.bibletounlock.app.ui.theme.BigButton
import com.bibletounlock.app.ui.theme.Confetti
import com.bibletounlock.app.ui.theme.butterButton

class CompletionActions(
    val onGoToPage: (Int) -> Unit,
    val onChoose: (Verification) -> Unit,
    val onBackToChoices: () -> Unit,
    val onAnswer: (Int) -> Unit,
    val onTakeawayChange: (String) -> Unit,
    val onTakeawaySubmit: () -> Unit,
    val onRetry: () -> Unit,
    val onNext: (ChapterRef) -> Unit,
    val onDone: () -> Unit,
)

@Composable
fun CompletionPanel(
    title: String,
    gate: ReadingGate?,
    check: CheckState,
    takeaway: String,
    next: NextChapter?,
    actions: CompletionActions,
    modifier: Modifier = Modifier,
) {
    val done = check as? CheckState.Done
    val color by animateColorAsState(
        if (done != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer, label = "panel",
    )
    Surface(
        color = color,
        contentColor = if (done != null) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Box {
            if (done?.credit?.outcome == CreditOutcome.GRANTED || done?.credit?.outcome == CreditOutcome.FILLED_BANK) {
                Celebration(Modifier.matchParentSize())
            }
            Column(Modifier.padding(24.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val heading = if (check is CheckState.Done) {
                    stringResource(R.string.reader_done_title)
                } else {
                    stringResource(R.string.reader_end_title, title)
                }
                Text(heading, style = if (done != null) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                when {
                    check is CheckState.Done -> Finished(check.credit, next, actions)
                    check is CheckState.Saving -> Saving()
                    check is CheckState.SaveFailed -> {
                        Announced(stringResource(R.string.reader_save_failed))
                        Button(onClick = actions.onRetry) { Text(stringResource(R.string.reader_try_again)) }
                    }
                    gate == null || !gate.isMet -> gate?.let { NotYet(it, actions.onGoToPage) }
                    check is CheckState.Choosing -> Choices(check.choiceUnavailable, actions.onChoose)
                    check is CheckState.Question -> QuestionCard(title, check.question, check.afterMiss, actions)
                    check is CheckState.Takeaway -> TakeawayCard(takeaway, check.problem, actions)
                }
            }
        }
    }
}

@Composable
private fun NotYet(gate: ReadingGate, onGoToPage: (Int) -> Unit) {
    if (gate.remainingSeconds >= 60) {
        val minutes = ((gate.remainingSeconds + 59) / 60).toInt()
        Body(pluralStringResource(R.plurals.reader_time_left, minutes, minutes))
    } else if (gate.remainingSeconds > 0) {
        Body(stringResource(R.string.reader_time_left_short))
    }
    gate.unreadPages.firstOrNull()?.let { page ->
        Body(pluralStringResource(R.plurals.reader_sections_left, gate.unreadPages.size, gate.unreadPages.size))
        OutlinedButton(onClick = { onGoToPage(page) }) { Text(stringResource(R.string.reader_go_to_section, page + 1)) }
    }
}

@Composable
private fun Choices(choiceUnavailable: Boolean, onChoose: (Verification) -> Unit) {
    if (choiceUnavailable) {
        Announced(stringResource(R.string.reader_check_unavailable))
    } else {
        Body(stringResource(R.string.reader_choose_check))
        OptionButton(stringResource(R.string.reader_check_phrase)) { onChoose(Verification.KEY_PHRASE) }
        OptionButton(stringResource(R.string.reader_check_recap)) { onChoose(Verification.RECAP) }
    }
    OptionButton(stringResource(R.string.reader_check_takeaway)) { onChoose(Verification.TAKEAWAY) }
}

@Composable
private fun QuestionCard(title: String, question: ChoiceQuestion, afterMiss: Boolean, actions: CompletionActions) {
    if (afterMiss) Announced(stringResource(R.string.reader_question_miss))
    Body(
        when (question.kind) {
            QuestionKind.KEY_PHRASE -> stringResource(R.string.reader_question_phrase, title)
            QuestionKind.LINE_READ -> stringResource(R.string.reader_question_line)
            QuestionKind.CAME_FIRST -> stringResource(R.string.reader_question_first)
        },
    )
    question.options.forEachIndexed { index, option ->
        OptionButton(stringResource(R.string.reader_quoted, option), serif = true) { actions.onAnswer(index) }
    }
    TextButton(onClick = actions.onBackToChoices) { Text(stringResource(R.string.reader_other_check)) }
}

@Composable
private fun TakeawayCard(text: String, problem: TakeawayCheck?, actions: CompletionActions) {
    Body(stringResource(R.string.reader_takeaway_prompt))
    val message = when (problem) {
        TakeawayCheck.TOO_SHORT -> stringResource(R.string.reader_takeaway_short)
        TakeawayCheck.REPETITIVE -> stringResource(R.string.reader_takeaway_repeats)
        TakeawayCheck.OK, null -> null
    }
    OutlinedTextField(
        value = text,
        onValueChange = actions.onTakeawayChange,
        label = { Text(stringResource(R.string.reader_takeaway_label)) },
        isError = message != null,
        supportingText = message?.let { { Announced(it) } },
        minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
    BigButton(stringResource(R.string.reader_takeaway_done), actions.onTakeawaySubmit)
    TextButton(onClick = actions.onBackToChoices) { Text(stringResource(R.string.reader_other_check)) }
}

@Composable
private fun Saving() {
    val description = stringResource(R.string.reader_saving)
    CircularProgressIndicator(Modifier.semantics { contentDescription = description })
}

@Composable
private fun Finished(credit: Credit, next: NextChapter?, actions: CompletionActions) {
    Announced(
        when (credit.outcome) {
            CreditOutcome.GRANTED -> stringResource(R.string.reader_credit_granted, durationText(credit.seconds))
            CreditOutcome.FILLED_BANK -> stringResource(R.string.reader_credit_filled, durationText(credit.seconds))
            CreditOutcome.BANK_FULL -> stringResource(R.string.reader_credit_full)
            CreditOutcome.ALREADY_COUNTED -> stringResource(R.string.reader_credit_already)
        },
    )
    BigButton(stringResource(R.string.reader_done), actions.onDone, colors = butterButton())
    if (next != null) {
        TextButton(
            onClick = { actions.onNext(next.ref) },
            colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.reader_next_chapter, next.label), style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun Celebration(modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    var felt by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!felt) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        felt = true
    }
    Confetti(modifier)
}

@Composable
private fun durationText(seconds: Long): String {
    val minutes = (seconds / 60).toInt()
    val rest = (seconds % 60).toInt()
    val minuteText = pluralStringResource(R.plurals.reader_minutes, minutes, minutes)
    val secondText = pluralStringResource(R.plurals.reader_seconds, rest, rest)
    return when {
        rest == 0 -> minuteText
        minutes == 0 -> secondText
        else -> stringResource(R.string.reader_minutes_and_seconds, minuteText, secondText)
    }
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge)

@Composable
private fun Announced(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyLarge,
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun OptionButton(text: String, serif: Boolean = false, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Text(text, fontFamily = if (serif) FontFamily.Serif else null, modifier = Modifier.weight(1f))
    }
}
