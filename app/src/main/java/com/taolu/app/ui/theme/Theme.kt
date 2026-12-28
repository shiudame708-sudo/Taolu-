package com.taolu.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val TaoluColorScheme = darkColorScheme(
    primary = NeonRedPrimaryDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF4A0A0A),
    onPrimaryContainer = Color(0xFFFFB3B8),
    secondary = NeonBlueSecondaryDark,
    onSecondary = Color(0xFF001F24),
    secondaryContainer = Color(0xFF003544),
    onSecondaryContainer = Color(0xFFB3EFFF),
    tertiary = NeonBlueAccentDark,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerHigh = DarkSurfaceElevated,
    outline = DarkOutline,
    error = NeonRedAccentDark
)

val TaoluShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun TaoluTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = TaoluColorScheme.background.toArgb()
            window.navigationBarColor = TaoluColorScheme.surface.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = TaoluColorScheme,
        typography = TaoluTypography,
        shapes = TaoluShapes,
        content = content
    )
}
