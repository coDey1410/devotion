package com.bibletounlock.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.ui.checklist.AndroidPermissionReader
import com.bibletounlock.app.ui.settings.ShellTopBar
import com.bibletounlock.app.widget.refreshBankWidget

@Composable
fun HomeScreen(onOpenChapter: (ChapterRef) -> Unit, onOpenApps: () -> Unit, onOpenChecklist: () -> Unit) {
    val context = LocalContext.current
    val viewModel: HomeViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = context.applicationContext
                app.appContainer.run {
                    HomeViewModel(
                        bible, reading, rules, settings, bank, lock,
                        AndroidPermissionReader(app, usage),
                        clock = { System.currentTimeMillis() },
                    )
                }
            }
        },
    )
    val loaded by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    Scaffold(
        topBar = { ShellTopBar(stringResource(R.string.shell_home_title)) },
        // The outer scaffold already leaves room for the bottom bar.
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    ) { padding ->
        val state = loaded ?: return@Scaffold
        LaunchedEffect(state.balanceSeconds / 60, state.streakDays, state.verse) { refreshBankWidget(context) }
        Column(
            Modifier
                .fillMaxSize()
                // Before the scrolling, so that nothing focused can end up behind the title.
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NoticeCard(state.notice, viewModel::turnLockingOn, viewModel::refresh, onOpenChecklist)
            BankCard(state)
            PlanCard(state, onOpenChapter, viewModel::choosePlan)
            StatTiles(state)
            state.verse?.let { VerseCard(it, onOpenChapter) }
            LockedAppsSection(state, onOpenApps)
            ActivitySection(state)
        }
    }
}
