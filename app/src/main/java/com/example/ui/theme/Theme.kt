package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val PulseDarkColorScheme = darkColorScheme(
    primary = PulseBlurple,
    onPrimary = Color.White,
    primaryContainer = PulseBlurpleContainer,
    onPrimaryContainer = PulseOnBlurpleContainer,
    secondary = PulseMint,
    onSecondary = Color(0xFF042219),
    secondaryContainer = PulseMintContainer,
    onSecondaryContainer = PulseOnMintContainer,
    tertiary = PulseAmber,
    onTertiary = Color(0xFF231600),
    background = PulseBg,
    onBackground = PulseTextPrimary,
    surface = PulseSurface,
    onSurface = PulseTextPrimary,
    surfaceVariant = PulseSurfaceElevated,
    onSurfaceVariant = PulseTextSecondary,
    surfaceContainerLowest = PulseRailBg,
    surfaceContainerLow = PulseBg,
    surfaceContainer = PulseSurface,
    surfaceContainerHigh = PulseSurfaceElevated,
    surfaceContainerHighest = PulseSurfaceHigh,
    outline = PulseBorder,
    outlineVariant = PulseSurfaceHigh,
    error = PulseCoral,
    onError = Color.White,
    errorContainer = PulseCoralContainer,
    onErrorContainer = Color(0xFFFFD6DA),
)

val PulseShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PulseTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = PulseDarkColorScheme,
        typography = PulseTypography,
        shapes = PulseShapes,
        content = content,
    )
}
