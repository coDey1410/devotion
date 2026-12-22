package com.bibletounlock.app.data.repo

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.bibletounlock.app.domain.Familiarity
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsPreferencesTest {
    @Test fun `empty preferences give the defaults`() = assertEquals(Settings(), mutablePreferencesOf().toSettings())

    @Test fun `every field round trips`() {
        val settings = Settings(
            onboardingDone = true, familiarity = Familiarity.WELL, dailyMinutes = 20, planId = "john",
            lockingEnabled = true, rewardMinutes = 20, bankCapMinutes = 90, peekMinutes = 2, peeksPerDay = 0,
            pauseSeconds = 5, themeMode = ThemeMode.AMOLED, dynamicColor = false, textScale = 1.3f, speechRate = 1.5f,
            homeTourDone = true, readerTourDone = true,
        )
        val preferences = mutablePreferencesOf().apply { write(settings) }
        assertEquals(settings, preferences.toSettings())
        assertEquals(16, preferences.asMap().size)
    }

    @Test fun `unknown enum names fall back`() {
        val preferences = mutablePreferencesOf(SettingsKeys.themeMode to "SEPIA", SettingsKeys.familiarity to "")
        assertEquals(Settings(), preferences.toSettings())
    }

    @Test fun `values are kept in range`() {
        val low = mutablePreferencesOf().apply { write(Settings(false, Familiarity.BASICS, 0, "mark", false, 0, 0, 0, -1, 0, textScale = 0f)) }
        with(low.toSettings()) {
            assertEquals(listOf(5, 5, 15, 1, 0, 3), listOf(dailyMinutes, rewardMinutes, bankCapMinutes, peekMinutes, peeksPerDay, pauseSeconds))
            assertEquals(0.8f, textScale)
        }
        val high = mutablePreferencesOf(
            SettingsKeys.dailyMinutes to 999, SettingsKeys.bankCapMinutes to 999, SettingsKeys.textScale to Float.NaN,
        )
        with(high.toSettings()) {
            assertEquals(60, dailyMinutes)
            assertEquals(180, bankCapMinutes)
            assertEquals(1f, textScale)
        }
    }
}
