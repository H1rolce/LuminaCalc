package com.luminacalc.android.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT,
}

private val LuminaDarkColorScheme = darkColorScheme(
    primary = Color(0xFF93C5FD),
    onPrimary = Color(0xFF0A2444),
    primaryContainer = Color(0xFF1D3A61),
    onPrimaryContainer = Color(0xFFD6E7FF),
    secondary = Color(0xFF7DD3FC),
    onSecondary = Color(0xFF042D42),
    secondaryContainer = Color(0xFF164359),
    onSecondaryContainer = Color(0xFFC9EEFF),
    tertiary = Color(0xFFC4B5FD),
    onTertiary = Color(0xFF281859),
    tertiaryContainer = Color(0xFF3E2D73),
    onTertiaryContainer = Color(0xFFEAE2FF),
    error = Color(0xFFFF8A96),
    onError = Color(0xFF4F0B16),
    errorContainer = Color(0xFF731926),
    onErrorContainer = Color(0xFFFFD9DD),
    background = Color(0xFF121318),
    onBackground = Color(0xFFE6E8F0),
    surface = Color(0xFF121318),
    onSurface = Color(0xFFE6E8F0),
    surfaceVariant = Color(0xFF232630),
    onSurfaceVariant = Color(0xFFB5BACB),
    surfaceContainerLowest = Color(0xFF0D0E12),
    surfaceContainerLow = Color(0xFF181A21),
    surfaceContainer = Color(0xFF1E2029),
    surfaceContainerHigh = Color(0xFF272A35),
    surfaceContainerHighest = Color(0xFF343947),
    outline = Color(0xFF474C5E),
    outlineVariant = Color(0xFF2F3340),
)

private val LuminaLightColorScheme = lightColorScheme(
    primary = Color(0xFF1E5AA8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD7E6FF),
    onPrimaryContainer = Color(0xFF06254E),
    secondary = Color(0xFF0D6680),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC7EEFF),
    onSecondaryContainer = Color(0xFF002736),
    tertiary = Color(0xFF5D42A6),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE8DDFF),
    onTertiaryContainer = Color(0xFF210C57),
    error = Color(0xFFC42B1C),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD5),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF1A1C23),
    surface = Color(0xFFF6F7FB),
    onSurface = Color(0xFF1A1C23),
    surfaceVariant = Color(0xFFE4E7F0),
    onSurfaceVariant = Color(0xFF4A4F60),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F2F8),
    surfaceContainer = Color(0xFFE9ECF4),
    surfaceContainerHigh = Color(0xFFE2E6F0),
    surfaceContainerHighest = Color(0xFFDADFEB),
    outline = Color(0xFF777D91),
    outlineVariant = Color(0xFFC9CEDC),
)

@Immutable
data class LuminaSyntaxColors(
    val isDark: Boolean,
    val number: Color,
    val variable: Color,
    val assign: Color,
    val constant: Color,
    val function: Color,
    val unit: Color,
    val keyword: Color,
    val operator: Color,
    val punct: Color,
    val lineRef: Color,
    val comment: Color,
    val heading: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val plotColors: List<Color>,
)

val LocalLuminaSyntaxColors = staticCompositionLocalOf {
    buildSyntaxColors(dark = true, scheme = LuminaDarkColorScheme)
}

private fun buildSyntaxColors(dark: Boolean, scheme: ColorScheme): LuminaSyntaxColors =
    if (dark) {
        LuminaSyntaxColors(
            isDark = true,
            number = Color(0xFFFFB978),
            variable = scheme.onSurface,
            assign = scheme.secondary,
            constant = Color(0xFFF49FDC),
            function = scheme.primary,
            unit = Color(0xFF6EE0C8),
            keyword = scheme.tertiary,
            operator = scheme.secondary,
            punct = scheme.onSurfaceVariant,
            lineRef = Color(0xFFF9E2AF),
            comment = Color(0xFF7D8296),
            heading = scheme.primary,
            success = Color(0xFF6CCB5F),
            warning = Color(0xFFFCE100),
            error = scheme.error,
            plotColors = listOf(
                scheme.primary,
                Color(0xFF6CCB5F),
                Color(0xFFFFB978),
                Color(0xFFFF7A8A),
                Color(0xFF6EE0C8),
                Color(0xFFF49FDC),
            ),
        )
    } else {
        LuminaSyntaxColors(
            isDark = false,
            number = Color(0xFFC75200),
            variable = scheme.onSurface,
            assign = scheme.primary,
            constant = Color(0xFFA81D80),
            function = scheme.secondary,
            unit = Color(0xFF0A736E),
            keyword = scheme.tertiary,
            operator = scheme.secondary,
            punct = scheme.onSurfaceVariant,
            lineRef = Color(0xFF9A5B00),
            comment = Color(0xFF767B8C),
            heading = scheme.primary,
            success = Color(0xFF0F7B0F),
            warning = Color(0xFF9D5D00),
            error = scheme.error,
            plotColors = listOf(
                scheme.primary,
                Color(0xFF0F7B0F),
                Color(0xFFD15700),
                Color(0xFFC42B1C),
                Color(0xFF0B7A75),
                Color(0xFFB4208A),
            ),
        )
    }

@Composable
fun isDarkThemeActive(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}

@Composable
fun LuminaCalcTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val darkTheme = isDarkThemeActive(themeMode)
    val context = LocalContext.current

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> LuminaDarkColorScheme
        else -> LuminaLightColorScheme
    }

    val syntaxColors = buildSyntaxColors(dark = darkTheme, scheme = colorScheme)

    CompositionLocalProvider(LocalLuminaSyntaxColors provides syntaxColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LuminaTypography,
            content = content,
        )
    }
}

object LuminaTheme {
    val syntax: LuminaSyntaxColors
        @Composable
        @ReadOnlyComposable
        get() = LocalLuminaSyntaxColors.current
}
