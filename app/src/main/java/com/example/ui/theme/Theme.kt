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

private val LightColorScheme = lightColorScheme(
    primary = ArstarViolet,
    onPrimary = Color.White,
    primaryContainer = ArstarVioletContainer,
    onPrimaryContainer = ArstarNavyDark,
    secondary = ArstarNavy,
    onSecondary = Color.White,
    secondaryContainer = PearlSurfaceVariant,
    onSecondaryContainer = ArstarNavyDark,
    tertiary = ArstarAmber,
    onTertiary = Color(0xFF2B1700),
    tertiaryContainer = ArstarAmberContainer,
    onTertiaryContainer = Color(0xFF4F2B00),
    background = PearlBackground,
    onBackground = PearlOnSurface,
    surface = PearlSurface,
    onSurface = PearlOnSurface,
    surfaceVariant = PearlSurfaceVariant,
    onSurfaceVariant = PearlOnSurfaceVariant,
    outline = PearlOutline,
    outlineVariant = Color(0xFFE2E8F0),
    error = StatusRose,
    onError = Color.White,
    errorContainer = StatusRoseBgLight,
    onErrorContainer = Color(0xFF881337)
)

private val DarkColorScheme = darkColorScheme(
    primary = ArstarVioletSoft,
    onPrimary = Color(0xFF140529),
    primaryContainer = ArstarVioletDarkContainer,
    onPrimaryContainer = Color(0xFFE7DAFF),
    secondary = ArstarAmber,
    onSecondary = Color(0xFF281500),
    secondaryContainer = ArstarAmberDarkContainer,
    onSecondaryContainer = Color(0xFFFFDEB3),
    tertiary = StatusCyan,
    onTertiary = Color(0xFF00232C),
    tertiaryContainer = StatusCyanBgDark,
    onTertiaryContainer = Color(0xFFB3F0FF),
    background = ObsidianBackground,
    onBackground = ObsidianOnSurface,
    surface = ObsidianSurface,
    onSurface = ObsidianOnSurface,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianOnSurfaceVariant,
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF1F273B),
    error = Color(0xFFFB7185),
    onError = Color(0xFF4C0519),
    errorContainer = StatusRoseBgDark,
    onErrorContainer = Color(0xFFFFD6DF)
)

val ArstarcomShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ArstarcomTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ArstarcomTypography,
        shapes = ArstarcomShapes,
        content = content
    )
}
