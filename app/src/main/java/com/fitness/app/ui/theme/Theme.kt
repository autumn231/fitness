package com.fitness.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.fitness.app.data.prefs.ThemeMode

internal val LightColors = lightColorScheme(
    primary = OrangeAction,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE4D8),
    onPrimaryContainer = Color(0xFF3B0A00),
    secondary = CoralAction,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3E7EE),
    onSecondaryContainer = Color(0xFF151B27),
    tertiary = TealAction,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCFF3F9),
    onTertiaryContainer = Color(0xFF001F26),
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceLowest,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHigh,
    outline = LightOutlineStrong,
    outlineVariant = LightOutline
)

internal val DarkColors = darkColorScheme(
    primary = OrangeLight,
    onPrimary = Color(0xFF4A1500),
    primaryContainer = Color(0xFF6E2A12),
    onPrimaryContainer = Color(0xFFFFDBCE),
    secondary = Coral,
    onSecondary = Color(0xFF1B2433),
    secondaryContainer = Color(0xFF2E3544),
    onSecondaryContainer = Color(0xFFDCE3EF),
    tertiary = Teal,
    onTertiary = Color(0xFF00363D),
    tertiaryContainer = Color(0xFF004F58),
    onTertiaryContainer = Color(0xFFC4F1FB),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceLowest,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHigh,
    outline = DarkOutlineStrong,
    outlineVariant = DarkOutline
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

/** 业务语义色入口：`semanticColors.protein` 等。 */
val semanticColors: SemanticColors
    @Composable @ReadOnlyComposable get() = LocalSemanticColors.current

fun ThemeMode.isDark(systemDark: Boolean) = when (this) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun FitnessTheme(themeMode: ThemeMode, content: @Composable () -> Unit) {
    val dark = themeMode.isDark(isSystemInDarkTheme())
    CompositionLocalProvider(
        LocalSemanticColors provides if (dark) DarkSemanticColors else LightSemanticColors
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = Typography,
            shapes = Shapes,
            content = content
        )
    }
}
