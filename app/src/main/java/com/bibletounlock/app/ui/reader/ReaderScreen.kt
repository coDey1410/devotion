package com.bibletounlock.app.ui.reader

import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.explain.ExplainPrompt
import com.bibletounlock.app.reading.ReadingMemory
import com.bibletounlock.app.reading.SelectedPassage
import com.bibletounlock.app.speech.AndroidSpeechEngine
import com.bibletounlock.app.speech.NarrationStatus
import com.bibletounlock.app.ui.theme.BigButton
import com.bibletounlock.app.ui.tour.TourStop
import com.bibletounlock.app.ui.tour.tourTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TICK_MS = 1_000L

@Composable
fun ReaderScreen(ref: ChapterRef, onBack: () -> Unit, onOpenChapter: (ChapterRef) -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val container = appContext.appContainer
    val viewModel: ReaderViewModel = viewModel(
        key = "reader/${ref.bookId}/${ref.chapter}",
        factory = viewModelFactory {
            initializer {
                ReaderViewModel(
                    ref, container.bible, container.reading, container.annotations, container.settings, container.bank,
                    createSavedStateHandle(), ReadingMemory.shared,
                    AndroidSpeechEngine(appContext), SystemClock::elapsedRealtime,
                )
            }
        },
    )
    val explain: ExplainViewModel = viewModel(
        key = "explain/${ref.bookId}/${ref.chapter}",
        factory = viewModelFactory { initializer { ExplainViewModel(container.explainer, container.apiKeys) } },
    )
    val canAsk by explain.available.collectAsStateWithLifecycle()
    CountReadingTime(viewModel)
    val narration by viewModel.narration.collectAsStateWithLifecycle()
    ListeningEffects(playing = narration.status == NarrationStatus.PLAYING, onLeave = viewModel::pauseListening)

    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val ready = ui as? ReaderUi.Ready
    var showTextSize by rememberSaveable { mutableStateOf(false) }
    var showIntro by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            ReaderTopBar(
                title = ready?.title.orEmpty(),
                onBack = onBack,
                onIntro = ready?.intro?.let { { showIntro = true } },
                onListen = (viewModel::startListening).takeIf { ready != null && narration.status == NarrationStatus.OFF },
                onTextSize = { showTextSize = true },
                canAsk = canAsk && ready != null,
                onAsk = { viewModel.topicForChapter()?.let(explain::open) },
            )
        },
        bottomBar = {
            if (narration.status != NarrationStatus.OFF) {
                ListenBar(
                    narration,
                    ListenActions(
                        onPlay = viewModel::resumeListening,
                        onPause = viewModel::pauseListening,
                        onSkip = viewModel::skipListening,
                        onRate = viewModel::setSpeechRate,
                        onClose = viewModel::stopListening,
                    ),
                )
            }
        },
        modifier = Modifier.pointerInput(viewModel) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    viewModel.onInteraction()
                }
            }
        },
    ) { padding ->
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize().tourTarget(TourStop.TEXT),
        ) {
            val currentPrefs = prefs
            when (val state = ui) {
                ReaderUi.Unavailable -> Unavailable(viewModel::load)
                ReaderUi.Loading -> Loading()
                is ReaderUi.Ready ->
                    if (currentPrefs == null) Loading() else ChapterPager(state, currentPrefs, viewModel, explain, canAsk, onBack, onOpenChapter)
            }
        }
    }

    prefs?.let { current ->
        if (showTextSize) TextSizeDialog(current.textScale, viewModel::setTextScale) { showTextSize = false }
    }
    if (showIntro) ready?.intro?.let { IntroDialog(it) { showIntro = false } }

    val sheet by viewModel.sheet.collectAsStateWithLifecycle()
    sheet?.let {
        VerseSheet(
            state = it,
            intro = ready?.intro,
            introOpenByDefault = prefs?.introOpenByDefault == true,
            onColor = viewModel::setColor,
            onNote = viewModel::setNote,
            onSave = viewModel::saveVerse,
            onAsk = {
                viewModel.dismissSheet()
                viewModel.topicForVerse(it.verse)?.let(explain::open)
                Unit
            }.takeIf { canAsk },
            onDismiss = viewModel::dismissSheet,
        )
    }

    val explaining by explain.open.collectAsStateWithLifecycle()
    val conversation by explain.state.collectAsStateWithLifecycle()
    conversation?.takeIf { explaining }?.let {
        ExplainSheet(it, onAsk = explain::ask, onRetry = explain::retry, onDismiss = explain::close)
    }
}

/** Keeps the screen on while the voice reads, and pauses when the reader leaves the screen, but not on rotation. */
@Composable
private fun ListeningEffects(playing: Boolean, onLeave: () -> Unit) {
    val view = LocalView.current
    DisposableEffect(view, playing) {
        view.keepScreenOn = playing
        onDispose { view.keepScreenOn = false }
    }
    val activity = LocalActivity.current
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (activity?.isChangingConfigurations != true) onLeave()
    }
}

@Composable
private fun CountReadingTime(viewModel: ReaderViewModel) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.onResume()
            try {
                while (true) {
                    delay(TICK_MS)
                    viewModel.onTick()
                }
            } finally {
                viewModel.onPause()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderTopBar(
    title: String,
    onBack: () -> Unit,
    onIntro: (() -> Unit)?,
    onListen: (() -> Unit)?,
    onTextSize: () -> Unit,
    canAsk: Boolean,
    onAsk: () -> Unit,
) {
    TopAppBar(
        // Shrinks before it cuts off, because a long title ends with the chapter number.
        title = {
            Text(
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.titleLarge.fontSize),
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.reader_back))
            }
        },
        actions = {
            if (onIntro != null) {
                IconButton(onClick = onIntro) { Icon(Icons.Outlined.Info, stringResource(R.string.reader_intro_show)) }
            }
            if (onListen != null) {
                IconButton(onClick = onListen, modifier = Modifier.tourTarget(TourStop.LISTEN)) {
                    Icon(painterResource(R.drawable.ic_listen), stringResource(R.string.reader_listen))
                }
            }
            val label = stringResource(R.string.reader_text_size)
            TextButton(onClick = onTextSize, modifier = Modifier.tourTarget(TourStop.TEXT_SIZE).semantics { contentDescription = label }) {
                Text(stringResource(R.string.reader_text_size_button), style = MaterialTheme.typography.titleMedium)
            }
            val ask = stringResource(R.string.explain_ask, ExplainPrompt.NAME)
            val whyNot = stringResource(R.string.explain_needs_key)
            IconButton(
                onClick = onAsk,
                enabled = canAsk,
                modifier = Modifier.tourTarget(TourStop.EZRA).semantics {
                    contentDescription = ask
                    if (!canAsk) stateDescription = whyNot
                },
            ) { EzraBadge(34.dp, canAsk) }
        },
    )
}

@Composable
private fun ChapterPager(
    state: ReaderUi.Ready,
    prefs: ReaderPrefs,
    viewModel: ReaderViewModel,
    explain: ExplainViewModel,
    canAsk: Boolean,
    onBack: () -> Unit,
    onOpenChapter: (ChapterRef) -> Unit,
) {
    val pager = rememberPagerState(initialPage = state.start.page) { state.pages.size }
    val scope = rememberCoroutineScope()
    val goToPage: (Int) -> Unit = { page -> scope.launch { pager.animateScrollToPage(page) } }

    val annotations by viewModel.annotationsByVerse.collectAsStateWithLifecycle()
    val introDismissed by viewModel.introDismissed.collectAsStateWithLifecycle()
    val highlights = remember(annotations) {
        buildMap { annotations.forEach { (verse, annotation) -> annotation.color?.let { put(verse, it) } } }
    }
    val noteMarkers = remember(state.content) {
        state.content.blocks.flatMap { it.segments }.mapNotNull { it.noteId }.distinct()
            .mapIndexed { index, id -> id to footnoteMarker(index) }.toMap()
    }
    val narration by viewModel.narration.collectAsStateWithLifecycle()
    val spokenAt = narration.at
    // Follows the voice to the next section, but does not drag the reader back if they look elsewhere meanwhile.
    LaunchedEffect(spokenAt?.page) { spokenAt?.let { if (it.page != pager.currentPage) pager.animateScrollToPage(it.page) } }
    val intro = state.intro.takeIf { prefs.introOpenByDefault && !introDismissed }

    Column(Modifier.fillMaxSize()) {
        ProgressBar(pager)
        HorizontalPager(pager, modifier = Modifier.weight(1f)) { index ->
            val isStart = index == state.start.page
            val introOffset = if (intro != null && index == 0) 1 else 0
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = if (isStart && state.start.block > 0) state.start.block + introOffset else 0,
            )
            ReaderPage(
                page = state.pages[index],
                listState = listState,
                isCurrent = pager.settledPage == index,
                textScale = prefs.textScale,
                highlights = highlights,
                noteMarkers = noteMarkers,
                onVerse = viewModel::openVerse,
                onFootnote = viewModel::openFootnote,
                onBlockVisible = { viewModel.onBlockVisible(index, it) },
                onVerseReached = { viewModel.onPosition(index, it) },
                onEndReached = { viewModel.onPageEnd(index) },
                onScrolled = viewModel::onInteraction,
                spokenBlock = spokenAt?.takeIf { it.page == index }?.block,
                selection = SelectionActions(
                    onAsk = { passage: SelectedPassage -> viewModel.topicFor(passage)?.let(explain::open); Unit }.takeIf { canAsk },
                    onListen = { passage -> viewModel.listenTo(index, passage) },
                    onNote = viewModel::openVerse,
                ),
                intro = intro?.takeIf { index == 0 }?.let { { IntroCard(it, onDismiss = viewModel::dismissIntro) } },
                footer = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (index < state.pages.lastIndex) {
                            SectionControls(index, state.pages.size, goToPage)
                        } else {
                            Completion(state, viewModel, goToPage, onBack, onOpenChapter)
                            if (index > 0) PreviousButton(index, goToPage)
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun ProgressBar(pager: PagerState) {
    val pages = pager.pageCount
    val description = stringResource(R.string.reader_page_of, pager.currentPage + 1, pages)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val fill = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .padding(horizontal = 24.dp, vertical = 4.dp)
            .fillMaxWidth()
            .height(6.dp)
            .semantics { contentDescription = description }
            // Read while drawing: swiping between sections must not recompose the text.
            .drawBehind {
                val done = ((pager.currentPage + pager.currentPageOffsetFraction + 1) / pages).coerceIn(0f, 1f)
                val round = CornerRadius(size.height / 2)
                drawRoundRect(track, cornerRadius = round)
                drawRoundRect(fill, size = Size(size.width * done, size.height), cornerRadius = round)
            },
    )
}

@Composable
private fun SectionControls(index: Int, count: Int, goToPage: (Int) -> Unit) {
    Text(
        stringResource(R.string.reader_page_of, index + 1, count),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    BigButton(stringResource(R.string.reader_next_section), { goToPage(index + 1) })
    if (index > 0) PreviousButton(index, goToPage)
}

@Composable
private fun PreviousButton(index: Int, goToPage: (Int) -> Unit) {
    TextButton(onClick = { goToPage(index - 1) }) { Text(stringResource(R.string.reader_previous_section)) }
}

@Composable
private fun Completion(
    state: ReaderUi.Ready,
    viewModel: ReaderViewModel,
    goToPage: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenChapter: (ChapterRef) -> Unit,
) {
    val gate by viewModel.gate.collectAsStateWithLifecycle()
    val check by viewModel.check.collectAsStateWithLifecycle()
    val takeaway by viewModel.takeaway.collectAsStateWithLifecycle()
    CompletionPanel(
        title = state.title,
        gate = gate,
        check = check,
        takeaway = takeaway,
        next = state.next,
        actions = CompletionActions(
            onGoToPage = goToPage,
            onChoose = viewModel::choose,
            onBackToChoices = viewModel::backToChoices,
            onAnswer = viewModel::answer,
            onTakeawayChange = viewModel::onTakeawayChange,
            onTakeawaySubmit = viewModel::submitTakeaway,
            onRetry = viewModel::retrySave,
            onNext = onOpenChapter,
            onDone = onBack,
        ),
    )
}

@Composable
private fun Loading() {
    val description = stringResource(R.string.reader_loading)
    CircularProgressIndicator(Modifier.semantics { contentDescription = description })
}

@Composable
private fun Unavailable(onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
        Text(stringResource(R.string.reader_unavailable))
        TextButton(onClick = onRetry) { Text(stringResource(R.string.reader_try_again)) }
    }
}
