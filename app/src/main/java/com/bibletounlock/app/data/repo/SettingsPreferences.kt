package com.bibletounlock.app.data.repo

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.bibletounlock.app.domain.Familiarity
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.ThemeMode

internal object SettingsKeys {
    val onboardingDone = booleanPreferencesKey("onboarding_done")
    val familiarity = stringPreferencesKey("familiarity")
    val dailyMinutes = intPreferencesKey("daily_minutes")
    val planId = stringPreferencesKey("plan_id")
    val lockingEnabled = booleanPreferencesKey("locking_enabled")
    val rewardMinutes = intPreferencesKey("reward_minutes")
    val bankCapMinutes = intPreferencesKey("bank_cap_minutes")
    val peekMinutes = intPreferencesKey("peek_minutes")
    val peeksPerDay = intPreferencesKey("peeks_per_day")
    val pauseSeconds = intPreferencesKey("pause_seconds")
    val themeMode = stringPreferencesKey("theme_mode")
    val dynamicColor = booleanPreferencesKey("wallpaper_colors")
    val textScale = floatPreferencesKey("text_scale")
    val speechRate = floatPreferencesKey("speech_rate")
    val homeTourDone = booleanPreferencesKey("home_tour_done")
    val readerTourDone = booleanPreferencesKey("reader_tour_done")
}

internal fun Settings.inRange(): Settings = copy(
    dailyMinutes = dailyMinutes.coerceIn(5, 60),
    rewardMinutes = rewardMinutes.coerceIn(5, 30),
    bankCapMinutes = bankCapMinutes.coerceIn(15, 180),
    peekMinutes = peekMinutes.coerceIn(1, 3),
    peeksPerDay = peeksPerDay.coerceIn(0, 5),
    pauseSeconds = pauseSeconds.coerceIn(3, 5),
    textScale = if (textScale.isNaN()) 1f else textScale.coerceIn(0.8f, 1.6f),
    speechRate = if (speechRate.isNaN()) 1f else speechRate.coerceIn(0.75f, 2f),
)

internal fun Preferences.toSettings(): Settings {
    val default = Settings()
    return Settings(
        onboardingDone = this[SettingsKeys.onboardingDone] ?: default.onboardingDone,
        familiarity = enumOrNull<Familiarity>(this[SettingsKeys.familiarity]) ?: default.familiarity,
        dailyMinutes = this[SettingsKeys.dailyMinutes] ?: default.dailyMinutes,
        planId = this[SettingsKeys.planId] ?: default.planId,
        lockingEnabled = this[SettingsKeys.lockingEnabled] ?: default.lockingEnabled,
        rewardMinutes = this[SettingsKeys.rewardMinutes] ?: default.rewardMinutes,
        bankCapMinutes = this[SettingsKeys.bankCapMinutes] ?: default.bankCapMinutes,
        peekMinutes = this[SettingsKeys.peekMinutes] ?: default.peekMinutes,
        peeksPerDay = this[SettingsKeys.peeksPerDay] ?: default.peeksPerDay,
        pauseSeconds = this[SettingsKeys.pauseSeconds] ?: default.pauseSeconds,
        themeMode = enumOrNull<ThemeMode>(this[SettingsKeys.themeMode]) ?: default.themeMode,
        dynamicColor = this[SettingsKeys.dynamicColor] ?: default.dynamicColor,
        textScale = this[SettingsKeys.textScale] ?: default.textScale,
        speechRate = this[SettingsKeys.speechRate] ?: default.speechRate,
        homeTourDone = this[SettingsKeys.homeTourDone] ?: default.homeTourDone,
        readerTourDone = this[SettingsKeys.readerTourDone] ?: default.readerTourDone,
    ).inRange()
}

internal fun MutablePreferences.write(settings: Settings) {
    val s = settings.inRange()
    this[SettingsKeys.onboardingDone] = s.onboardingDone
    this[SettingsKeys.familiarity] = s.familiarity.name
    this[SettingsKeys.dailyMinutes] = s.dailyMinutes
    this[SettingsKeys.planId] = s.planId
    this[SettingsKeys.lockingEnabled] = s.lockingEnabled
    this[SettingsKeys.rewardMinutes] = s.rewardMinutes
    this[SettingsKeys.bankCapMinutes] = s.bankCapMinutes
    this[SettingsKeys.peekMinutes] = s.peekMinutes
    this[SettingsKeys.peeksPerDay] = s.peeksPerDay
    this[SettingsKeys.pauseSeconds] = s.pauseSeconds
    this[SettingsKeys.themeMode] = s.themeMode.name
    this[SettingsKeys.dynamicColor] = s.dynamicColor
    this[SettingsKeys.textScale] = s.textScale
    this[SettingsKeys.speechRate] = s.speechRate
    this[SettingsKeys.homeTourDone] = s.homeTourDone
    this[SettingsKeys.readerTourDone] = s.readerTourDone
}
