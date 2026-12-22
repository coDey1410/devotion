package com.bibletounlock.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.ui.nav.AppNav
import com.bibletounlock.app.ui.theme.AppTheme
import com.bibletounlock.app.ui.theme.isDark
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val openReader = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            val settings: Settings? by appContainer.settings.settings.collectAsStateWithLifecycle(null)
            val openReaderNow by openReader.collectAsStateWithLifecycle()
            // Null only for the moment before settings load; drawing nothing avoids flashing onboarding.
            settings?.let { s ->
                val dark = s.themeMode.isDark()
                LaunchedEffect(dark) {
                    val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, SCRIM)
                    enableEdgeToEdge(bars, bars)
                }
                AppTheme(s.themeMode, s.dynamicColor) {
                    AppNav(
                        onboardingDone = s.onboardingDone,
                        openReader = openReaderNow,
                        onReaderOpened = { openReader.value = false },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        // Permissions may have changed while we were away.
        lifecycleScope.launch { appContainer.lock.sync() }
    }

    private fun handle(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_READER, false) == true) openReader.value = true
    }

    companion object {
        /** Behind the navigation buttons on Android 8.0 only, which cannot draw them dark. */
        private const val SCRIM = 0x66000000
        /** Set by the lock shield: open the next plan chapter straight away. */
        const val EXTRA_OPEN_READER = "open_reader"
    }
}
