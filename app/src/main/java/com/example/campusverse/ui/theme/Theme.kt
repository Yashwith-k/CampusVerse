package com.example.campusverse.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The screens are designed on a light surface, so the app always uses this
// light scheme instead of following the system theme or wallpaper colours.
private val CampusColorScheme = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    secondary = Teal,
    tertiary = Violet,
    background = Surface0,
    onBackground = InkStrong,
    surface = Color.White,
    onSurface = InkStrong,
    onSurfaceVariant = InkMuted,
    outline = Outline,
    error = Danger
)

@Composable
fun CampusVerseTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CampusColorScheme,
        typography = Typography,
        content = content
    )
}
