package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TempoSyncDarkScheme = darkColorScheme(
    primary = TrackACyan,
    onPrimary = ObsidianBg,
    primaryContainer = TrackACyanDim,
    onPrimaryContainer = TextPrimary,
    secondary = TrackBCoral,
    onSecondary = ObsidianBg,
    secondaryContainer = TrackBCoralDim,
    onSecondaryContainer = TextPrimary,
    tertiary = AiViolet,
    onTertiary = TextPrimary,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = GraphiteSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedDeck,
    onSurfaceVariant = TextSecondary,
    outline = HairlineBorder,
    error = ErrorCrimson,
    onError = TextPrimary
)

private val TempoSyncShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun TempoSyncTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TempoSyncDarkScheme,
        typography = TempoSyncTypography,
        shapes = TempoSyncShapes,
        content = content
    )
}
