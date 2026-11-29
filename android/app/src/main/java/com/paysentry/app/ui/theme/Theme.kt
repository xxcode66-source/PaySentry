package com.paysentry.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Light color scheme — same tokens as the live web theme (see Color.kt). */
private val PaySentryLightColors = lightColorScheme(
    primary = CaramelDark,
    onPrimary = Color.White,
    secondary = Caramel,
    onSecondary = Ink,
    tertiary = CaramelMid,
    onTertiary = Color.White,
    background = WarmWhite,
    onBackground = Ink,
    surface = CardWhite,
    onSurface = Ink,
    surfaceVariant = Cream,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = CardWhite,
    surfaceContainerLow = CardWhite,
    surfaceContainer = Cream,
    surfaceContainerHigh = Cream,
    error = Red,
    onError = Color.White,
    outline = CreamBorder,
    outlineVariant = GlassBorder,
)

@Composable
fun PaySentryTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PaySentryLightColors,
        typography = PaySentryTypography,
        shapes = PaySentryShapes,
        content = content,
    )
}
