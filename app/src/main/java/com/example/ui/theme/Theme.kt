package com.example.ui.theme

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

private val DarkColorScheme = darkColorScheme(
    primary = TurquoisePrimary,
    onPrimary = Color(0xFF00201E),
    primaryContainer = TurquoiseContainerDark,
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = AtlasGold,
    onSecondary = Color(0xFF1F1600),
    secondaryContainer = SapphireContainerDark,
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiary = EmeraldLive,
    background = JadeSurfaceDark,
    onBackground = TextOnDark,
    surface = JadeCardDark,
    onSurface = TextOnDark,
    surfaceVariant = JadeElevatedDark,
    onSurfaceVariant = TextSecondaryDark,
    error = CoralDanger,
    onError = Color.White,
    errorContainer = CoralContainerDark,
    onErrorContainer = Color(0xFFFFFFFF),
    outline = Color(0xFF285555)
)

private val LightColorScheme = lightColorScheme(
    primary = TurquoiseDeep,
    onPrimary = Color.White,
    primaryContainer = TurquoiseContainerLight,
    onPrimaryContainer = Color(0xFF000000),
    secondary = AtlasGoldLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEAF5F5),
    onSecondaryContainer = Color(0xFF000000),
    tertiary = EmeraldLive,
    background = IvorySurfaceLight,
    onBackground = TextOnLight,
    surface = IvoryCardLight,
    onSurface = TextOnLight,
    surfaceVariant = IvoryElevatedLight,
    onSurfaceVariant = TextSecondaryLight,
    error = Color(0xFFC62828),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF000000),
    outline = Color(0xFF9AC2C2)
)

val ZerekShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ZerekYighinTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ZerekTypography,
            shapes = ZerekShapes,
            content = content
        )
    }
}
