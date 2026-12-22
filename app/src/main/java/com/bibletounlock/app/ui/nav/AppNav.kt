package com.bibletounlock.app.ui.nav

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.ui.apps.AppsScreen
import com.bibletounlock.app.ui.checklist.ChecklistScreen
import com.bibletounlock.app.ui.home.HomeScreen
import com.bibletounlock.app.ui.library.LibraryScreen
import com.bibletounlock.app.ui.notes.NotesScreen
import com.bibletounlock.app.ui.onboarding.OnboardingScreen
import com.bibletounlock.app.ui.reader.ReaderScreen
import com.bibletounlock.app.ui.settings.SettingsScreen
import com.bibletounlock.app.ui.theme.bouncy
import com.bibletounlock.app.ui.tour.CoachMarks
import com.bibletounlock.app.ui.tour.LocalTourTargets
import com.bibletounlock.app.ui.tour.Tour
import com.bibletounlock.app.ui.tour.TourStop
import com.bibletounlock.app.ui.tour.TourTargets
import com.bibletounlock.app.ui.tour.tourTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val LIBRARY = "library"
    const val NOTES = "notes"
    const val SETTINGS = "settings"
    const val APPS = "apps"
    const val CHECKLIST = "checklist"
    const val READER = "reader/{book}/{chapter}"
    fun reader(ref: ChapterRef) = "reader/${ref.bookId}/${ref.chapter}"
}

private class Tab(
    val route: String,
    @param:StringRes val label: Int,
    val icon: ImageVector? = null,
    @param:DrawableRes val drawable: Int = 0,
    val stop: TourStop? = null,
)

private val tabs = listOf(
    Tab(Routes.HOME, R.string.nav_today, Icons.Default.Home),
    Tab(Routes.LIBRARY, R.string.nav_bible, drawable = R.drawable.ic_notification, stop = TourStop.BIBLE),
    Tab(Routes.NOTES, R.string.nav_notes, Icons.Default.Edit, stop = TourStop.NOTES),
    Tab(Routes.SETTINGS, R.string.nav_settings, Icons.Default.Settings, stop = TourStop.SETTINGS),
)

@Composable
fun AppNav(settings: Settings, openReader: Boolean, onReaderOpened: () -> Unit) {
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val container = LocalContext.current.appContainer
    // Fixed for this session: finishing onboarding navigates explicitly instead of swapping the graph.
    val start = rememberSaveable { if (settings.onboardingDone) Routes.HOME else Routes.ONBOARDING }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route

    suspend fun openNextChapter() {
        val next = container.reading.planStatus.first().next
        if (next != null) nav.navigate(Routes.reader(next)) { launchSingleTop = true } else nav.openTab(Routes.LIBRARY)
    }

    LaunchedEffect(openReader) {
        if (openReader) {
            if (settings.onboardingDone) openNextChapter()
            onReaderOpened()
        }
    }

    // The bar floats above the screens, so showing or hiding it never lays them out again in the middle of a transition.
    var barHeight by remember { mutableIntStateOf(0) }
    val tabRoom = Modifier
        .padding(bottom = with(LocalDensity.current) { barHeight.toDp() })
        .consumeWindowInsets(WindowInsets.navigationBars)
    val openChapter: (ChapterRef) -> Unit = { nav.navigate(Routes.reader(it)) { launchSingleTop = true } }

    val targets = remember { TourTargets() }
    val tour = when (route) {
        Routes.HOME -> Tour.HOME.takeUnless { settings.homeTourDone }
        Routes.READER -> Tour.READER.takeUnless { settings.readerTourDone }
        else -> null
    }
    var showing by remember { mutableStateOf<Tour?>(null) }
    LaunchedEffect(tour) {
        showing = null
        if (tour != null) {
            // Not before the screen has arrived and has something to point at.
            delay(TOUR_DELAY)
            snapshotFlow { tour.isReady(targets) }.first { it }
            showing = tour
        }
    }
    val touring = tour != null && tour == showing

    CompositionLocalProvider(LocalTourTargets provides targets) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            // TalkBack must not wander off to what is dimmed.
            Box(if (touring) Modifier.clearAndSetSemantics {} else Modifier) {
                NavHost(
                    nav,
                    startDestination = start,
                    enterTransition = { if (betweenTabs()) fadeIn(tween(180)) + scaleIn(tween(220), 0.98f) else slideIn(1) },
                    exitTransition = { if (betweenTabs()) fadeOut(tween(90)) else slideOut(-1) },
                    popEnterTransition = { if (betweenTabs()) fadeIn(tween(180)) else slideIn(-1) },
                    popExitTransition = { if (betweenTabs()) fadeOut(tween(90)) else slideOut(1) },
                ) {
                    composable(Routes.ONBOARDING) {
                        OnboardingScreen(onDone = { startReading ->
                            nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                            if (startReading) scope.launch { openNextChapter() }
                        })
                    }
                    composable(Routes.HOME) {
                        Box(tabRoom) { HomeScreen(openChapter, { nav.navigate(Routes.APPS) }, { nav.navigate(Routes.CHECKLIST) }) }
                    }
                    composable(Routes.LIBRARY) { Box(tabRoom) { LibraryScreen(openChapter) } }
                    composable(Routes.NOTES) {
                        // NotesScreen hands the exact verse to the reader itself; the route only needs the chapter.
                        Box(tabRoom) { NotesScreen(onOpenVerse = { openChapter(ChapterRef(it.bookId, it.chapter)) }) }
                    }
                    composable(Routes.SETTINGS) {
                        Box(tabRoom) {
                            SettingsScreen({ nav.navigate(Routes.APPS) }, { nav.navigate(Routes.CHECKLIST) }) {
                                scope.launch {
                                    container.settings.update { it.copy(homeTourDone = false, readerTourDone = false) }
                                    nav.openTab(Routes.HOME)
                                }
                            }
                        }
                    }
                    composable(Routes.APPS) { AppsScreen(onBack = { nav.popBackStack() }) }
                    composable(Routes.CHECKLIST) { ChecklistScreen(onBack = { nav.popBackStack() }) }
                    composable(Routes.READER) { entry ->
                        val ref = ChapterRef(
                            entry.arguments?.getString("book").orEmpty(),
                            entry.arguments?.getString("chapter")?.toIntOrNull() ?: 1,
                        )
                        ReaderScreen(
                            ref = ref,
                            onBack = { nav.popBackStack() },
                            onOpenChapter = { nextRef ->
                                nav.navigate(Routes.reader(nextRef)) { popUpTo(Routes.READER) { inclusive = true } }
                            },
                        )
                    }
                }
                AnimatedVisibility(
                    visible = isTab(route),
                    enter = slideInVertically(tween(MOVE)) { it } + fadeIn(),
                    exit = slideOutVertically(tween(MOVE)) { it } + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) { TabBar(route, { nav.openTab(it) }, { barHeight = it }) }
            }
            if (touring && tour != null) {
                CoachMarks(tour, targets) {
                    scope.launch {
                        container.settings.update {
                            if (tour == Tour.HOME) it.copy(homeTourDone = true) else it.copy(readerTourDone = true)
                        }
                    }
                }
            }
        }
    }
}

private const val MOVE = 320
private const val TOUR_DELAY = 600L

private fun isTab(route: String?) = tabs.any { it.route == route }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs() =
    isTab(initialState.destination.route) && isTab(targetState.destination.route)

/** [from] is 1 for the right-hand side and -1 for the left. */
private fun slideIn(from: Int) = slideInHorizontally(tween(MOVE)) { it / 5 * from } + fadeIn(tween(MOVE))

private fun slideOut(to: Int) = slideOutHorizontally(tween(MOVE)) { it / 5 * to } + fadeOut(tween(MOVE / 2))

@Composable
private fun TabBar(current: String?, onOpen: (String) -> Unit, onHeight: (Int) -> Unit) {
    val ground = MaterialTheme.colorScheme.background
    Column {
        // Lets the content fade out above the bar instead of being cut off.
        Box(Modifier.fillMaxWidth().height(28.dp).background(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground))))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { onHeight(it.height) }
                .background(ground)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(6.dp).selectableGroup()) {
                    tabs.forEach { tab ->
                        val place = Modifier.weight(1f)
                        TabItem(tab, tab.route == current, tab.stop?.let { place.tourTarget(it) } ?: place) { onOpen(tab.route) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabItem(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val fill by animateColorAsState(if (selected) colors.secondaryContainer else colors.surfaceContainerHigh, label = "fill")
    val tint by animateColorAsState(if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant, label = "tint")
    val painter = tab.icon?.let { rememberVectorPainter(it) } ?: painterResource(tab.drawable)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .bouncy(source, pressed = 0.92f)
            .clip(MaterialTheme.shapes.large)
            .background(fill)
            .selectable(selected, source, ripple(), role = Role.Tab, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Icon(painter, contentDescription = null, tint = tint)
        // Shrinks rather than cuts off a label when the phone's text size is large.
        BasicText(
            stringResource(tab.label),
            style = MaterialTheme.typography.labelMedium.copy(color = tint),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 13.sp, stepSize = 0.5.sp),
        )
    }
}

private fun NavHostController.openTab(route: String) = navigate(route) {
    // After onboarding the graph's start destination is gone from the stack, so fall back to Home.
    val root = if (graph.findStartDestination().route == Routes.ONBOARDING) Routes.HOME else graph.findStartDestination().route
    root?.let { popUpTo(it) { saveState = true } }
    launchSingleTop = true
    restoreState = true
}
