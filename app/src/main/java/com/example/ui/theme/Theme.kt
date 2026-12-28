package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val StudioHubDarkColorScheme =
  darkColorScheme(
    primary = AiStudioBlue,
    onPrimary = ObsidianBackground,
    primaryContainer = AiStudioBlueContainer,
    onPrimaryContainer = AiStudioBlue,
    secondary = GitHubLight,
    onSecondary = ObsidianBackground,
    secondaryContainer = GitHubContainer,
    onSecondaryContainer = GitHubLight,
    tertiary = AiStudioBlue,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = ObsidianBackground,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurface,
    onSurfaceVariant = TextSecondary,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceElevated,
    outline = ObsidianBorder,
    outlineVariant = ObsidianDivider,
    error = StatusError,
  )

@Composable
fun StudioHubTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = StudioHubDarkColorScheme,
    typography = Typography,
    content = content,
  )
}
