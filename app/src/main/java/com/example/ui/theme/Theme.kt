package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme =
  darkColorScheme(
    primary = TurbineViolet,
    onPrimary = Color.White,
    primaryContainer = TurbineVioletDeep,
    onPrimaryContainer = Color.White,
    secondary = IceCyan,
    onSecondary = CosmosBg,
    secondaryContainer = CosmosSurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = MintEmerald,
    onTertiary = CosmosBg,
    tertiaryContainer = MintEmeraldMuted,
    onTertiaryContainer = MintEmerald,
    background = CosmosBg,
    onBackground = TextPrimary,
    surface = CosmosSurface,
    onSurface = TextPrimary,
    surfaceVariant = CosmosSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = CosmosBorder,
    error = CrimsonPulse,
    onError = Color.White,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = TurbineViolet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = TurbineVioletDeep,
    secondary = Color(0xFF0891B2),
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightTextPrimary,
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = Color(0xFFC4B5FD),
    error = CrimsonPulse,
    onError = Color.White,
  )

@Composable
fun TaskPilotTheme(
  darkTheme: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(
    colorScheme = colorScheme,
    typography = TaskPilotTypography,
    content = content,
  )
}
