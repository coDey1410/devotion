package com.bibletounlock.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.domain.ThemeMode

private val Light = lightColorScheme(
    primary = Color(0xFF2F5D50), onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E6DE), onPrimaryContainer = Color(0xFF0B2019),
    secondary = Color(0xFF7A5C22), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3E3C3), onSecondaryContainer = Color(0xFF281A00),
    background = Color(0xFFFAFAF7), onBackground = Color(0xFF1B1C1A),
    surface = Color(0xFFFAFAF7), onSurface = Color(0xFF1B1C1A),
    surfaceVariant = Color(0xFFE4E5DF), onSurfaceVariant = Color(0xFF474943),
    surfaceContainer = Color(0xFFF0F1EC), surfaceContainerLow = Color(0xFFF5F5F1),
    surfaceContainerHigh = Color(0xFFEAEBE6), outline = Color(0xFF777972),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA3CFC0), onPrimary = Color(0xFF07372B),
    primaryContainer = Color(0xFF214C40), onPrimaryContainer = Color(0xFFC9E9DD),
    secondary = Color(0xFFE2C48A), onSecondary = Color(0xFF402D05),
    secondaryContainer = Color(0xFF574319), onSecondaryContainer = Color(0xFFF8E3BB),
    background = Color(0xFF121412), onBackground = Color(0xFFE3E3DF),
    surface = Color(0xFF121412), onSurface = Color(0xFFE3E3DF),
    surfaceVariant = Color(0xFF444741), onSurfaceVariant = Color(0xFFC5C8C0),
    surfaceContainer = Color(0xFF1E201E), surfaceContainerLow = Color(0xFF1A1C1A),
    surfaceContainerHigh = Color(0xFF282B28), outline = Color(0xFF8F928A),
)

@Composable
fun AppTheme(mode: ThemeMode = ThemeMode.SYSTEM, dynamicColor: Boolean = true, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val context = LocalContext.current
    var scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    if (mode == ThemeMode.AMOLED) {
        scheme = scheme.copy(
            background = Color.Black, surface = Color.Black,
            surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0C0D0C),
            surfaceContainer = Color(0xFF121312), surfaceContainerHigh = Color(0xFF1A1C1A),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Subtle translucent washes, legible over light, dark and black surfaces. */
fun HighlightColor.wash(): Color = when (this) {
    HighlightColor.AMBER -> Color(0x66E0A526)
    HighlightColor.SAGE -> Color(0x6675A76B)
    HighlightColor.SKY -> Color(0x665B9BC7)
    HighlightColor.ROSE -> Color(0x66CF7486)
}
