package com.example.myapplication.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val GabaiColorScheme = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = BrandSoft,
    onPrimaryContainer = Navy,
    secondary = Navy,
    onSecondary = Color.White,
    secondaryContainer = BrandSoft,
    onSecondaryContainer = Navy,
    tertiary = Indigo,
    onTertiary = Color.White,
    background = Canvas,
    onBackground = Ink,
    surface = Surface,
    onSurface = Ink,
    surfaceVariant = Skeleton,
    onSurfaceVariant = InkMuted,
    surfaceContainer = Surface,
    surfaceContainerLow = Surface,
    surfaceContainerHigh = Surface,
    surfaceContainerHighest = Canvas,
    outline = Line,
    outlineVariant = Line,
    error = Danger,
    onError = Color.White,
    errorContainer = DangerContainer,
    onErrorContainer = Danger
)

val GabaiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),   // text fields, chips
    medium = RoundedCornerShape(16.dp),  // cards, buttons
    large = RoundedCornerShape(24.dp),   // sheets, hero images
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * The app is designed light-only: every screen uses the same light brand palette
 * so it looks identical regardless of the phone's dark-mode setting.
 */
@Composable
fun MyApplicationTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GabaiColorScheme,
        typography = Typography,
        shapes = GabaiShapes,
        content = content
    )
}
