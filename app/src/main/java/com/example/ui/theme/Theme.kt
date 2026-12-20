package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StuGemDarkColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = CyanOnPrimary,
    primaryContainer = CyanContainer,
    onPrimaryContainer = CyanPrimary,
    secondary = EmeraldSuccess,
    onSecondary = ObsidianCanvas,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = EmeraldSuccess,
    tertiary = AmberWarning,
    onTertiary = ObsidianCanvas,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberWarning,
    error = RoseError,
    onError = ObsidianCanvas,
    errorContainer = RoseContainer,
    onErrorContainer = RoseError,
    background = ObsidianCanvas,
    onBackground = TextPrimary,
    surface = PanelSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedCard,
    onSurfaceVariant = TextSecondary,
    outline = BorderHairline,
    outlineVariant = SurfaceHighlight
)

private val StuGemShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp)
)

@Composable
fun StuGemTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = StuGemDarkColorScheme,
        typography = StuGemTypography,
        shapes = StuGemShapes,
        content = content
    )
}
