package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val AFreeLightColorScheme =
  lightColorScheme(
    primary = AFreeOrange,
    onPrimary = Color.White,
    primaryContainer = AFreeOrangeSoft,
    onPrimaryContainer = AFreeOrangeDark,
    secondary = AFreeGreen,
    onSecondary = Color.White,
    secondaryContainer = AFreeGreenSoft,
    onSecondaryContainer = AFreeGreen,
    tertiary = AFreeRed,
    onTertiary = Color.White,
    tertiaryContainer = AFreeRedSoft,
    onTertiaryContainer = AFreeRed,
    background = AFreeBg,
    onBackground = AFreeTextPrimary,
    surface = AFreeSurface,
    onSurface = AFreeTextPrimary,
    surfaceVariant = AFreeSurfaceMuted,
    onSurfaceVariant = AFreeTextSecondary,
    outline = AFreeBorder,
    error = AFreeRed,
    onError = Color.White,
  )

@Composable
fun TaskPilotTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = AFreeLightColorScheme,
    typography = TaskPilotTypography,
    content = content,
  )
}
