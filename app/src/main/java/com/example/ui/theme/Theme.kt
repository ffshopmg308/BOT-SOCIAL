package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PrTurboLightColorScheme = lightColorScheme(
  primary = PrCyan,
  onPrimary = Color.White,
  primaryContainer = PrCyanSoft,
  onPrimaryContainer = PrCyanDark,
  secondary = PrEmerald,
  onSecondary = Color.White,
  secondaryContainer = PrEmeraldSoft,
  onSecondaryContainer = PrEmerald,
  tertiary = PrNavy,
  onTertiary = Color.White,
  tertiaryContainer = PrSurfaceMuted,
  onTertiaryContainer = PrNavy,
  background = PrBg,
  onBackground = PrTextPrimary,
  surface = PrSurface,
  onSurface = PrTextPrimary,
  surfaceVariant = PrSurfaceMuted,
  onSurfaceVariant = PrTextSecondary,
  outline = PrBorder,
  error = PrRed,
  onError = Color.White,
  errorContainer = PrRedSoft,
  onErrorContainer = PrRed,
)

@Composable
fun TaskPilotTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = PrTurboLightColorScheme,
    typography = TaskPilotTypography,
    content = content,
  )
}
