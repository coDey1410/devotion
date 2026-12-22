package com.bibletounlock.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bibletounlock.app.R
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.domain.ThemeMode

// The palette. Every other colour in the app is a lighter or darker tint of one of these five.
private val Olive = Color(0xFF635B49)
private val Rust = Color(0xFFA34E10)
private val Stone = Color(0xFFA49B84)
private val Sand = Color(0xFFE3C496)
private val Sky = Color(0xFF8BA6A9)

private val Ink = Color(0xFF28241B)
private val Cream = Color(0xFFFBF6ED)

/*
 * The three container colours are the loud blocks of the design and stay the same in light and dark:
 * rust for the main thing on a screen, sand for what is chosen or done, sky for extras.
 */
internal val LightColors = lightColorScheme(
    primary = Rust, onPrimary = Cream,
    primaryContainer = Rust, onPrimaryContainer = Cream,
    inversePrimary = Sand,
    secondary = Olive, onSecondary = Cream,
    secondaryContainer = Sand, onSecondaryContainer = Ink,
    tertiary = Color(0xFF42595C), onTertiary = Cream,
    tertiaryContainer = Sky, onTertiaryContainer = Ink,
    error = Color(0xFF7F3A08), onError = Cream,
    errorContainer = Color(0xFFEFCDB2), onErrorContainer = Color(0xFF451E03),
    background = Cream, onBackground = Ink,
    surface = Cream, onSurface = Ink, surfaceTint = Rust,
    surfaceVariant = Color(0xFFDDD5C3), onSurfaceVariant = Olive,
    surfaceBright = Cream, surfaceDim = Color(0xFFE2DACA),
    surfaceContainerLowest = Color(0xFFFFFCF6), surfaceContainerLow = Color(0xFFF7F0E4),
    surfaceContainer = Color(0xFFF2EADB), surfaceContainerHigh = Color(0xFFEDE4D3),
    surfaceContainerHighest = Color(0xFFEDE4D3),
    inverseSurface = Color(0xFF3B3629), inverseOnSurface = Cream,
    outline = Color(0xFF7F775F), outlineVariant = Color(0xFFCFC7B4),
)

internal val DarkColors = darkColorScheme(
    primary = Sand, onPrimary = Ink,
    primaryContainer = Rust, onPrimaryContainer = Cream,
    inversePrimary = Rust,
    secondary = Stone, onSecondary = Ink,
    secondaryContainer = Sand, onSecondaryContainer = Ink,
    tertiary = Sky, onTertiary = Ink,
    tertiaryContainer = Sky, onTertiaryContainer = Ink,
    error = Color(0xFFE9A679), onError = Color(0xFF451E03),
    errorContainer = Color(0xFF6B3109), onErrorContainer = Color(0xFFF7DDC8),
    background = Color(0xFF1B1812), onBackground = Color(0xFFF4ECDE),
    surface = Color(0xFF1B1812), onSurface = Color(0xFFF4ECDE), surfaceTint = Sand,
    surfaceVariant = Color(0xFF4A4436), onSurfaceVariant = Color(0xFFC6BDA8),
    surfaceBright = Color(0xFF423D30), surfaceDim = Color(0xFF1B1812),
    surfaceContainerLowest = Color(0xFF13110C), surfaceContainerLow = Color(0xFF221F17),
    surfaceContainer = Color(0xFF29251C), surfaceContainerHigh = Color(0xFF332E23),
    surfaceContainerHighest = Color(0xFF332E23),
    inverseSurface = Color(0xFFF4ECDE), inverseOnSurface = Ink,
    outline = Stone, outlineVariant = Olive,
)

@OptIn(ExperimentalTextApi::class)
private fun outfit(weight: FontWeight) =
    Font(R.font.outfit, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

/** For everything except scripture, which keeps a serif face for long reading. */
val Outfit = FontFamily(
    outfit(FontWeight.Normal), outfit(FontWeight.Medium), outfit(FontWeight.SemiBold),
    outfit(FontWeight.Bold), outfit(FontWeight.ExtraBold),
)

private fun TextStyle.outfit(weight: FontWeight, tight: Boolean = false) =
    copy(fontFamily = Outfit, fontWeight = weight, letterSpacing = if (tight) (-0.02).em else 0.em)

private val AppTypography = Typography().run {
    copy(
        displayLarge = displayLarge.outfit(FontWeight.ExtraBold, tight = true).copy(fontSize = 88.sp, lineHeight = 88.sp),
        displayMedium = displayMedium.outfit(FontWeight.ExtraBold, tight = true).copy(lineHeight = 48.sp),
        displaySmall = displaySmall.outfit(FontWeight.ExtraBold, tight = true).copy(lineHeight = 40.sp),
        headlineLarge = headlineLarge.outfit(FontWeight.ExtraBold, tight = true).copy(lineHeight = 36.sp),
        headlineMedium = headlineMedium.outfit(FontWeight.ExtraBold, tight = true).copy(lineHeight = 32.sp),
        headlineSmall = headlineSmall.outfit(FontWeight.Bold, tight = true),
        titleLarge = titleLarge.outfit(FontWeight.Bold, tight = true),
        titleMedium = titleMedium.outfit(FontWeight.Bold).copy(fontSize = 17.sp),
        titleSmall = titleSmall.outfit(FontWeight.Bold).copy(fontSize = 15.sp),
        bodyLarge = bodyLarge.outfit(FontWeight.Normal),
        bodyMedium = bodyMedium.outfit(FontWeight.Normal).copy(fontSize = 15.sp, lineHeight = 21.sp),
        bodySmall = bodySmall.outfit(FontWeight.Normal).copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = labelLarge.outfit(FontWeight.SemiBold).copy(fontSize = 15.sp),
        labelMedium = labelMedium.outfit(FontWeight.SemiBold).copy(fontSize = 13.sp),
        labelSmall = labelSmall.outfit(FontWeight.SemiBold),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.AMOLED -> true
}

@Composable
fun AppTheme(mode: ThemeMode = ThemeMode.SYSTEM, dynamicColor: Boolean = false, content: @Composable () -> Unit) {
    val dark = mode.isDark()
    val context = LocalContext.current
    var scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    if (mode == ThemeMode.AMOLED) {
        scheme = scheme.copy(
            background = Color.Black, surface = Color.Black,
            surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF100E0A),
            surfaceContainer = Color(0xFF181510), surfaceContainerHigh = Color(0xFF221F17),
            surfaceContainerHighest = Color(0xFF221F17),
        )
    }
    MaterialTheme(colorScheme = scheme, shapes = AppShapes, typography = AppTypography, content = content)
}

/** Translucent marker colours. Weaker on dark surfaces, where the light text has to stay legible. */
@Composable
@ReadOnlyComposable
fun HighlightColor.wash(): Color = wash(dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f)

fun HighlightColor.wash(dark: Boolean): Color = when (this) {
    HighlightColor.AMBER -> Sand.copy(alpha = if (dark) 0.38f else 0.85f)
    HighlightColor.SAGE -> Stone.copy(alpha = if (dark) 0.42f else 0.55f)
    HighlightColor.SKY -> Sky.copy(alpha = if (dark) 0.42f else 0.6f)
    HighlightColor.ROSE -> Rust.copy(alpha = if (dark) 0.6f else 0.32f)
}
