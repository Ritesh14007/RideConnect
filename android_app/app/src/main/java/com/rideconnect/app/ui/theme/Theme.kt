package com.rideconnect.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = PrimaryGreen,
    onPrimary = TextOnPrimary,
    secondary = AccentOrangeLight,
    onSecondary = TextOnPrimary,
    background = DarkBackground,
    surface = SurfaceColor,
    surfaceVariant = SurfaceContainerHigh,
    outline = SurfaceStroke,
    error = ErrorRed,
    onError = Color.White,
    onBackground = TextOnSurface,
    onSurface = TextOnSurface,
    onSurfaceVariant = TextOnSurfaceVariant
)

@Composable
fun RideConnectTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
