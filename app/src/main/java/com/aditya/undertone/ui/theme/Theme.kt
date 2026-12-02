package com.aditya.undertone.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** One fixed dark scheme (warm ink + champagne gold); no dynamic color so the look stays consistent. */
private val StegoDarkColorScheme = darkColorScheme(
    primary = Gold,
    onPrimary = OnGold,
    primaryContainer = GoldContainer,
    onPrimaryContainer = OnGoldContainer,
    secondary = Gold,
    onSecondary = OnGold,
    secondaryContainer = GoldContainer,
    onSecondaryContainer = OnGoldContainer,
    tertiary = GoldWarn,
    onTertiary = OnGold,
    background = Ink,
    onBackground = OffWhite,
    surface = Ink,
    onSurface = OffWhite,
    surfaceVariant = InkRaised3,
    onSurfaceVariant = OffWhite60,
    surfaceContainerLowest = Ink,
    surfaceContainerLow = InkRaised1,
    surfaceContainer = InkRaised2,
    surfaceContainerHigh = InkRaised3,
    surfaceContainerHighest = InkRaised4,
    outline = Color(0x33FFFFFF),
    outlineVariant = Color(0x1FFFFFFF),
    error = Rose,
    onError = Ink,
    errorContainer = RoseContainer,
    onErrorContainer = OnRoseContainer,
)

@Composable
fun UndertoneTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // The UI is always dark, so system bar icons must be light regardless of system theme.
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
        }
    }
    MaterialTheme(
        colorScheme = StegoDarkColorScheme,
        typography = Typography,
        content = content,
    )
}
