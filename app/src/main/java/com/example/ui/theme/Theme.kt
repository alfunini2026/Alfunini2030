package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = BrandBlueStrong,
    onPrimary = Color.White,
    primaryContainer = BrandBlueContainer,
    onPrimaryContainer = OnBrandBlueContainer,
    secondary = BrandGoldDeep,
    onSecondary = Color.White,
    secondaryContainer = BrandGoldContainer,
    onSecondaryContainer = OnBrandGoldContainer,
    tertiary = SlateNavy,
    onTertiary = Color.White,
    tertiaryContainer = SlateNavyContainer,
    onTertiaryContainer = OnSlateNavyContainer,
    background = OffWhiteBackground,
    onBackground = InkPrimary,
    surface = SurfacePure,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = InkSecondary,
    outline = OutlineCool,
    outlineVariant = OutlineSubtle,
    error = DebitCrimson,
    onError = Color.White,
    errorContainer = DebitCrimsonBg,
    onErrorContainer = DebitCrimson
)

private val DarkColorScheme = darkColorScheme(
    primary = BrandBlue,
    onPrimary = Color(0xFF072B47),
    primaryContainer = BrandBlueDeep,
    onPrimaryContainer = Color(0xFFCDE6FA),
    secondary = BrandGold,
    onSecondary = Color(0xFF3A2F00),
    secondaryContainer = Color(0xFF5A4A0B),
    onSecondaryContainer = Color(0xFFFAF0C0),
    tertiary = Color(0xFF9AC0E8),
    onTertiary = Color(0xFF0D233D),
    tertiaryContainer = SlateNavy,
    onTertiaryContainer = Color(0xFFD9E6F5),
    background = DarkCanvas,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceHigh,
    onSurfaceVariant = DarkInkMuted,
    outline = DarkOutline,
    outlineVariant = Color(0xFF1F354A),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC)
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AlFoniniTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    // Force native RTL layout across the entire Arabic agency app
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
