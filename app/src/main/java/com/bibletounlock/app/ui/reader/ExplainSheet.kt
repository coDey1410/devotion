package com.bibletounlock.app.ui.reader

import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bibletounlock.app.R
import com.bibletounlock.app.explain.ChatMessage
import com.bibletounlock.app.explain.ExplainProblem
import com.bibletounlock.app.explain.ExplainPrompt
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExplainSheet(
    state: ExplainState,
    onAsk: (String) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.imePadding().padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 16.dp),
            ) {
                EzraBadge(44.dp)
                Text(ExplainPrompt.NAME, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            }
            Conversation(state, onRetry, Modifier.weight(1f, fill = false))
            if (!state.problem.needsKey) {
                val fresh = state.topic.isWholeChapter && state.messages.isEmpty()
                if (state.writing == null && state.problem == null) Suggestions(fresh, onAsk)
                QuestionField(state.topic.isWholeChapter, enabled = state.writing == null, onAsk)
                Text(
                    stringResource(R.string.explain_caution, ExplainPrompt.NAME),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** The chatbot's face: its initial. Say its name next to it or as a description. */
@Composable
fun EzraBadge(size: Dp, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .background(if (enabled) colors.tertiaryContainer else colors.surfaceVariant, CircleShape)
            .clearAndSetSemantics {},
    ) {
        val letter = with(LocalDensity.current) { (size * 0.5f).toSp() }
        Text(
            ExplainPrompt.NAME.take(1),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = letter, lineHeight = letter),
            color = if (enabled) colors.onTertiaryContainer else colors.onSurfaceVariant.copy(alpha = 0.6f),
        )
    }
}

@Composable
private fun Conversation(state: ExplainState, onRetry: () -> Unit, modifier: Modifier) {
    val scroll = rememberScrollState()
    // A new question goes to the top of what is visible; the answer then grows below it at the reader's own pace.
    LaunchedEffect(state.messages.size, state.problem) {
        if (state.messages.lastOrNull()?.fromReader == true) scroll.animateScrollTo(scroll.maxValue)
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = modifier.verticalScroll(scroll).padding(bottom = 12.dp)) {
        Quote(state.topic)
        state.messages.forEach { Message(it) }
        when {
            state.writing?.isEmpty() == true -> Thinking()
            state.writing != null -> Answer(state.writing)
            state.problem != null -> Problem(state.problem, state.detail, onRetry)
        }
    }
}

@Composable
private fun Quote(topic: ExplainTopic) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(topic.reference, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (topic.isWholeChapter) {
                Text(stringResource(R.string.explain_chapter_intro))
            } else {
                Text(
                    topic.text,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Serif),
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Message(message: ChatMessage) {
    if (!message.fromReader) return Answer(message.text)
    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.large) {
            Text(message.text, Modifier.widthIn(max = 300.dp).padding(horizontal = 18.dp, vertical = 12.dp))
        }
    }
}

@Composable
private fun Answer(text: String) {
    SelectionContainer { Text(text, style = MaterialTheme.typography.bodyLarge) }
}

@Composable
private fun Thinking() {
    val description = stringResource(R.string.explain_thinking, ExplainPrompt.NAME)
    val color = MaterialTheme.colorScheme.primary
    val time = rememberInfiniteTransition(label = "thinking").animateFloat(0f, 1f, infiniteRepeatable(tween(1_000, easing = LinearEasing)), "dots")
    Canvas(
        Modifier.size(52.dp, 28.dp).semantics { contentDescription = description; liveRegion = LiveRegionMode.Polite },
    ) {
        val radius = 5.dp.toPx()
        repeat(3) { dot ->
            val lift = sin((time.value - dot * 0.15f) * 2 * PI.toFloat()).coerceAtLeast(0f)
            drawCircle(color, radius, Offset(radius + dot * radius * 3.4f, size.height / 2 + radius - lift * radius * 1.8f))
        }
    }
}

@Composable
private fun Problem(problem: ExplainProblem, detail: String?, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(problem.messageRes, ExplainPrompt.NAME), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (problem == ExplainProblem.FAILED && detail != null) {
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!problem.needsKey) Button(onClick = onRetry) { Text(stringResource(R.string.reader_try_again)) }
    }
}

/** Trying again cannot help; only a new key, which is added in Settings. */
private val ExplainProblem?.needsKey get() = this == ExplainProblem.NO_KEY || this == ExplainProblem.KEY_REJECTED

@get:StringRes
private val ExplainProblem.messageRes: Int
    get() = when (this) {
        ExplainProblem.NO_KEY, ExplainProblem.KEY_REJECTED -> R.string.explain_problem_key
        ExplainProblem.NO_CREDIT -> R.string.explain_problem_credit
        ExplainProblem.BUSY -> R.string.explain_problem_busy
        ExplainProblem.OFFLINE -> R.string.explain_problem_offline
        ExplainProblem.DECLINED -> R.string.explain_problem_declined
        ExplainProblem.FAILED -> R.string.explain_problem_failed
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(aboutChapter: Boolean, onAsk: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val questions = if (aboutChapter) {
            listOf(R.string.explain_suggest_about, R.string.explain_suggest_people, R.string.explain_suggest_history)
        } else {
            listOf(R.string.explain_suggest_simpler, R.string.explain_suggest_history, R.string.explain_suggest_chapter)
        }
        questions.forEach {
            val question = stringResource(it)
            SuggestionChip(onClick = { onAsk(question) }, label = { Text(question) })
        }
    }
}

@Composable
private fun QuestionField(aboutChapter: Boolean, enabled: Boolean, onAsk: (String) -> Unit) {
    var question by rememberSaveable { mutableStateOf("") }
    val send = {
        if (enabled && question.isNotBlank()) {
            onAsk(question)
            question = ""
        }
    }
    OutlinedTextField(
        value = question,
        onValueChange = { question = it.take(ExplainViewModel.MAX_QUESTION) },
        placeholder = { Text(stringResource(if (aboutChapter) R.string.explain_question_hint_chapter else R.string.explain_question_hint)) },
        trailingIcon = {
            IconButton(onClick = send, enabled = enabled && question.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.explain_send))
            }
        },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { send() }),
        maxLines = 4,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
}
