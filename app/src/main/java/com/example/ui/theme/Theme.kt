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

private val TimbreLightColorScheme = lightColorScheme(
    primary = SignalEmerald,
    onPrimary = Color.White,
    primaryContainer = SignalEmeraldContainer,
    onPrimaryContainer = OnSignalEmeraldContainer,
    secondary = SlateObsidian,
    onSecondary = Color.White,
    secondaryContainer = StoneSurfaceVariant,
    onSecondaryContainer = SlateObsidian,
    tertiary = TerracottaAmber,
    onTertiary = Color.White,
    tertiaryContainer = TerracottaContainer,
    onTertiaryContainer = OnTerracottaContainer,
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = OnCrimsonContainer,
    background = StoneAlabaster,
    onBackground = SlateObsidian,
    surface = StoneSurface,
    onSurface = SlateObsidian,
    surfaceVariant = StoneSurfaceVariant,
    onSurfaceVariant = SlateMuted,
    outline = StoneOutline,
    outlineVariant = Color(0xFFE2DDD3),
)

private val TimbreDarkColorScheme = darkColorScheme(
    primary = DarkEmerald,
    onPrimary = Color(0xFF042F2E),
    primaryContainer = DarkEmeraldContainer,
    onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = Color(0xFFCBD5E1),
    onSecondary = SlateObsidian,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = Color(0xFFF1F5F9),
    tertiary = DarkAmber,
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = DarkAmberContainer,
    onTertiaryContainer = Color(0xFFFEF3C7),
    error = DarkCrimson,
    onError = Color(0xFF450A0A),
    errorContainer = DarkCrimsonContainer,
    onErrorContainer = Color(0xFFFEE2E2),
    background = DarkCanvas,
    onBackground = Color(0xFFF8FAFC),
    surface = DarkSurface,
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = DarkOutline,
    outlineVariant = Color(0xFF1E293B),
)

val TimbreShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun TimbreQRTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) TimbreDarkColorScheme else TimbreLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = TimbreShapes,
        content = content
    )
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) = TimbreQRTheme(darkTheme = darkTheme, content = content)
