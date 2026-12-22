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

private val PearlColorScheme = lightColorScheme(
    primary = ArstarSapphire,
    onPrimary = ArstarWhite,
    primaryContainer = ArstarSapphireContainer,
    onPrimaryContainer = ArstarSapphireHover,
    secondary = ArstarGold,
    onSecondary = ArstarBlack,
    secondaryContainer = ArstarGoldContainer,
    onSecondaryContainer = ArstarBlack,
    tertiary = ArstarSapphireHover,
    onTertiary = ArstarWhite,
    tertiaryContainer = ArstarSurfaceTint,
    onTertiaryContainer = ArstarBlack,
    background = ArstarPaper,
    onBackground = ArstarBlack,
    surface = ArstarWhite,
    onSurface = ArstarBlack,
    surfaceVariant = ArstarSurfaceTint,
    onSurfaceVariant = ArstarQuiet,
    outline = ArstarLine,
    outlineVariant = Color(0xFFE1E9F6),
    error = StatusRose,
    onError = ArstarWhite,
    errorContainer = StatusRoseBgLight,
    onErrorContainer = Color(0xFF881337)
)

private val ObsidianColorScheme = darkColorScheme(
    primary = ArstarSapphireLight,
    onPrimary = Color(0xFF051A3B),
    primaryContainer = ArstarSapphireDarkContainer,
    onPrimaryContainer = Color(0xFFD8E7FF),
    secondary = ArstarGold,
    onSecondary = ArstarBlack,
    secondaryContainer = ArstarGoldDarkContainer,
    onSecondaryContainer = Color(0xFFFFEAB3),
    tertiary = StatusCyan,
    onTertiary = Color(0xFF00232C),
    tertiaryContainer = Color(0xFF0E2B36),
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
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun ArstarcomTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ObsidianColorScheme else PearlColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ArstarcomTypography,
        shapes = ArstarcomShapes,
        content = content
    )
}
