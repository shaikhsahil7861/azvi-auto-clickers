package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val AzviDarkColorScheme = darkColorScheme(
    primary = AzviCyan,
    onPrimary = AzviMidnight,
    primaryContainer = AzviCardElevated,
    onPrimaryContainer = AzviTextPrimary,
    secondary = AzviEmerald,
    onSecondary = AzviMidnight,
    secondaryContainer = AzviEmeraldContainer,
    onSecondaryContainer = AzviEmerald,
    tertiary = AzviAmber,
    onTertiary = AzviMidnight,
    tertiaryContainer = AzviAmberContainer,
    onTertiaryContainer = AzviAmber,
    background = AzviMidnight,
    onBackground = AzviTextPrimary,
    surface = AzviSlate,
    onSurface = AzviTextPrimary,
    surfaceVariant = AzviCard,
    onSurfaceVariant = AzviTextSecondary,
    outline = AzviBorder,
    outlineVariant = Color(0xFF1B2B52),
    error = AzviRed,
    onError = Color.White,
    errorContainer = AzviRedContainer,
    onErrorContainer = AzviRed
)

private val AzviLightColorScheme = lightColorScheme(
    primary = AzviLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EEFF),
    onPrimaryContainer = Color(0xFF00253A),
    secondary = AzviLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5F5E8),
    onSecondaryContainer = Color(0xFF003824),
    tertiary = Color(0xFFB26A00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE6BF),
    onTertiaryContainer = Color(0xFF422300),
    background = AzviLightBg,
    onBackground = AzviLightTextPrimary,
    surface = AzviLightSurface,
    onSurface = AzviLightTextPrimary,
    surfaceVariant = AzviLightCard,
    onSurfaceVariant = AzviLightTextSecondary,
    outline = Color(0xFFC8D4EA),
    outlineVariant = Color(0xFFE0E8F5),
    error = Color(0xFFC62828),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

val AzviShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

@Composable
fun AzviTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (isDark) AzviDarkColorScheme else AzviLightColorScheme,
        typography = AzviTypography,
        shapes = AzviShapes,
        content = content
    )
}
