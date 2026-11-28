package com.tumba.ai.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.tumba.ai.domain.model.ThemeMode

private val DarkColors = darkColorScheme(
    primary = TumbaSilver,
    onPrimary = TumbaBlack,
    primaryContainer = TumbaSurfaceRaised,
    onPrimaryContainer = TumbaText,
    secondary = TumbaSilverDeep,
    onSecondary = TumbaBlack,
    secondaryContainer = TumbaSurfaceRaised,
    onSecondaryContainer = TumbaText,
    tertiary = TumbaSilver,
    onTertiary = TumbaBlack,
    background = TumbaBlack,
    onBackground = TumbaText,
    surface = TumbaSurface,
    onSurface = TumbaText,
    surfaceVariant = TumbaSurfaceRaised,
    onSurfaceVariant = TumbaTextSecondary,
    surfaceTint = TumbaSilver,
    surfaceDim = TumbaBlack,
    surfaceBright = TumbaSurfaceElevated,
    surfaceContainerLowest = TumbaBlack,
    surfaceContainerLow = TumbaSurfaceLow,
    surfaceContainer = TumbaSurface,
    surfaceContainerHigh = TumbaSurfaceRaised,
    surfaceContainerHighest = TumbaSurfaceElevated,
    outline = TumbaOutline,
    outlineVariant = TumbaOutlineSoft,
    error = TumbaError,
    onError = Color(0xFF2A0F10),
    errorContainer = Color(0xFF261A1A),
    onErrorContainer = TumbaError,
    inverseSurface = TumbaText,
    inverseOnSurface = TumbaBlack,
    scrim = Color.Black,
)

private val LightColors = lightColorScheme(
    primary = PaperAccent,
    onPrimary = Color.White,
    primaryContainer = PaperSurfaceRaised,
    onPrimaryContainer = PaperText,
    secondary = PaperAccentDeep,
    onSecondary = Color.White,
    secondaryContainer = PaperSurfaceRaised,
    onSecondaryContainer = PaperText,
    tertiary = PaperAccent,
    onTertiary = Color.White,
    background = PaperBackground,
    onBackground = PaperText,
    surface = PaperSurface,
    onSurface = PaperText,
    surfaceVariant = PaperSurfaceRaised,
    onSurfaceVariant = PaperTextSecondary,
    surfaceTint = PaperAccent,
    surfaceDim = PaperSurfaceRaised,
    surfaceBright = PaperBackground,
    surfaceContainerLowest = PaperBackground,
    surfaceContainerLow = PaperSurfaceLow,
    surfaceContainer = PaperSurface,
    surfaceContainerHigh = PaperSurfaceRaised,
    surfaceContainerHighest = PaperSurfaceElevated,
    outline = PaperOutline,
    outlineVariant = PaperOutlineSoft,
    error = PaperError,
    onError = Color.White,
    errorContainer = Color(0xFFF7E7E7),
    onErrorContainer = PaperError,
    inverseSurface = PaperText,
    inverseOnSurface = PaperBackground,
    scrim = PaperText,
)

@Composable
fun TumbaTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = TumbaTypography,
        shapes = TumbaShapes,
        content = content,
    )
}
