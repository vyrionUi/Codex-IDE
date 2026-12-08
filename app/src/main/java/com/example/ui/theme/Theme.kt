package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.AppThemeMode

@Immutable
data class CodeXExtendedColors(
    val background: Color,
    val panel: Color,
    val panelSecondary: Color,
    val border: Color,
    val accent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val info: Color,
    val isDark: Boolean
)

val LocalCodeXColors = staticCompositionLocalOf {
    CodeXExtendedColors(
        background = CodexDarkBg,
        panel = CodexDarkPanel,
        panelSecondary = CodexDarkPanelSecondary,
        border = CodexDarkBorder,
        accent = CodexAccent,
        textPrimary = CodexDarkTextPrimary,
        textSecondary = CodexDarkTextSecondary,
        success = CodexSuccess,
        warning = CodexWarning,
        error = CodexError,
        info = CodexInfo,
        isDark = true
    )
}

private val CodexDarkColorScheme = darkColorScheme(
    primary = CodexAccent,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = CodexAccentMuted,
    onPrimaryContainer = CodexDarkTextPrimary,
    secondary = CodexDarkTextSecondary,
    onSecondary = CodexDarkBg,
    secondaryContainer = CodexDarkPanelSecondary,
    onSecondaryContainer = CodexDarkTextPrimary,
    background = CodexDarkBg,
    onBackground = CodexDarkTextPrimary,
    surface = CodexDarkPanel,
    onSurface = CodexDarkTextPrimary,
    surfaceVariant = CodexDarkPanelSecondary,
    onSurfaceVariant = CodexDarkTextSecondary,
    outline = CodexDarkBorder,
    outlineVariant = CodexDarkBorder,
    error = CodexError,
    onError = Color(0xFFFFFFFF)
)

private val CodexLightColorScheme = lightColorScheme(
    primary = CodexLightAccent,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = CodexLightTextPrimary,
    secondary = CodexLightTextSecondary,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = CodexLightPanelSecondary,
    onSecondaryContainer = CodexLightTextPrimary,
    background = CodexLightBg,
    onBackground = CodexLightTextPrimary,
    surface = CodexLightPanel,
    onSurface = CodexLightTextPrimary,
    surfaceVariant = CodexLightPanelSecondary,
    onSurfaceVariant = CodexLightTextSecondary,
    outline = CodexLightBorder,
    outlineVariant = CodexLightBorder,
    error = CodexError,
    onError = Color(0xFFFFFFFF)
)

private val CodexShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp)
)

@Composable
fun CodeXTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val extendedColors = if (isDark) {
        CodeXExtendedColors(
            background = CodexDarkBg,
            panel = CodexDarkPanel,
            panelSecondary = CodexDarkPanelSecondary,
            border = CodexDarkBorder,
            accent = CodexAccent,
            textPrimary = CodexDarkTextPrimary,
            textSecondary = CodexDarkTextSecondary,
            success = CodexSuccess,
            warning = CodexWarning,
            error = CodexError,
            info = CodexInfo,
            isDark = true
        )
    } else {
        CodeXExtendedColors(
            background = CodexLightBg,
            panel = CodexLightPanel,
            panelSecondary = CodexLightPanelSecondary,
            border = CodexLightBorder,
            accent = CodexLightAccent,
            textPrimary = CodexLightTextPrimary,
            textSecondary = CodexLightTextSecondary,
            success = CodexSuccessDark,
            warning = CodexWarning,
            error = CodexError,
            info = CodexLightAccent,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalCodeXColors provides extendedColors) {
        MaterialTheme(
            colorScheme = if (isDark) CodexDarkColorScheme else CodexLightColorScheme,
            typography = CodeXTypography,
            shapes = CodexShapes,
            content = content
        )
    }
}
