package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AFreeDarkColorScheme = darkColorScheme(
  primary = AFreeOrange,
  onPrimary = AFreeBg,
  primaryContainer = AFreeOrangeSoft,
  onPrimaryContainer = AFreeOrangeLight,
  secondary = AFreeEmerald,
  onSecondary = AFreeBg,
  background = AFreeBg,
  onBackground = AFreeTextPrimary,
  surface = AFreeSurface,
  onSurface = AFreeTextPrimary,
  surfaceVariant = AFreeSurfaceHigh,
  onSurfaceVariant = AFreeTextSecondary,
  outline = AFreeBorder,
  error = AFreeRed,
)

@Composable
fun AFreeBotTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = AFreeDarkColorScheme,
    typography = TaskPilotTypography,
    content = content,
  )
}
