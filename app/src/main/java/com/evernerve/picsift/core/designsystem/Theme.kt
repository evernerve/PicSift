package com.evernerve.picsift.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val PicSiftDarkScheme = darkColorScheme(
    primary = PicSiftColors.Paper,
    onPrimary = PicSiftColors.Ink,
    secondary = PicSiftColors.Keep,
    onSecondary = PicSiftColors.Ink,
    background = PicSiftColors.Surface,
    onBackground = PicSiftColors.OnSurface,
    surface = PicSiftColors.Surface,
    onSurface = PicSiftColors.OnSurface,
    surfaceVariant = PicSiftColors.SurfaceContainer,
    onSurfaceVariant = PicSiftColors.OnSurfaceVariant,
    surfaceContainerLow = PicSiftColors.SurfaceContainer,
    surfaceContainer = PicSiftColors.SurfaceContainer,
    surfaceContainerHigh = PicSiftColors.SurfaceHigh,
    outline = PicSiftColors.Outline,
    error = PicSiftColors.Delete,
    onError = PicSiftColors.Ink,
)

/**
 * The app is dark-only by design -- it exists to make photos the brightest thing on screen,
 * and a light theme defeats that. There is no light scheme to fall back to, deliberately.
 */
@Composable
fun PicSiftTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PicSiftDarkScheme,
        typography = PicSiftTypography,
        content = content,
    )
}
