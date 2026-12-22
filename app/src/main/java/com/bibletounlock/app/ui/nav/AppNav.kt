package com.bibletounlock.app.ui.nav

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.ui.apps.AppsScreen
import com.bibletounlock.app.ui.checklist.ChecklistScreen
import com.bibletounlock.app.ui.home.HomeScreen
import com.bibletounlock.app.ui.library.LibraryScreen
import com.bibletounlock.app.ui.notes.NotesScreen
import com.bibletounlock.app.ui.onboarding.OnboardingScreen
import com.bibletounlock.app.ui.reader.ReaderScreen
import com.bibletounlock.app.ui.settings.SettingsScreen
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
)

private val tabs = listOf(
    Tab(Routes.HOME, R.string.nav_today, Icons.Default.Home),
    Tab(Routes.LIBRARY, R.string.nav_bible, drawable = R.drawable.ic_notification),
    Tab(Routes.NOTES, R.string.nav_notes, Icons.Default.Edit),
    Tab(Routes.SETTINGS, R.string.nav_settings, Icons.Default.Settings),
)

@Composable
fun AppNav(onboardingDone: Boolean, openReader: Boolean, onReaderOpened: () -> Unit) {
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val container = LocalContext.current.appContainer
    // Fixed for this session: finishing onboarding navigates explicitly instead of swapping the graph.
    val start = rememberSaveable { if (onboardingDone) Routes.HOME else Routes.ONBOARDING }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route

    suspend fun openNextChapter() {
        val next = container.reading.planStatus.first().next
        if (next != null) nav.navigate(Routes.reader(next)) { launchSingleTop = true } else nav.openTab(Routes.LIBRARY)
    }

    LaunchedEffect(openReader) {
        if (openReader) {
            if (onboardingDone) openNextChapter()
            onReaderOpened()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar {
                    tabs.forEach { tab ->
                        val painter = tab.icon?.let { rememberVectorPainter(it) } ?: painterResource(tab.drawable)
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { nav.openTab(tab.route) },
                            icon = { Icon(painter, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
            val openChapter: (ChapterRef) -> Unit = { nav.navigate(Routes.reader(it)) { launchSingleTop = true } }
            NavHost(nav, startDestination = start) {
                composable(Routes.ONBOARDING) {
                    OnboardingScreen(onDone = { startReading ->
                        nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                        if (startReading) scope.launch { openNextChapter() }
                    })
                }
                composable(Routes.HOME) {
                    HomeScreen(openChapter, { nav.navigate(Routes.APPS) }, { nav.navigate(Routes.CHECKLIST) })
                }
                composable(Routes.LIBRARY) { LibraryScreen(openChapter) }
                composable(Routes.NOTES) {
                    // NotesScreen hands the exact verse to the reader itself; the route only needs the chapter.
                    NotesScreen(onOpenVerse = { openChapter(ChapterRef(it.bookId, it.chapter)) })
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen({ nav.navigate(Routes.APPS) }, { nav.navigate(Routes.CHECKLIST) })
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
        }
    }
}

private fun NavHostController.openTab(route: String) = navigate(route) {
    // After onboarding the graph's start destination is gone from the stack, so fall back to Home.
    val root = if (graph.findStartDestination().route == Routes.ONBOARDING) Routes.HOME else graph.findStartDestination().route
    root?.let { popUpTo(it) { saveState = true } }
    launchSingleTop = true
    restoreState = true
}
