package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.TextStyle
import com.example.afree.CustomizationSettings

private fun scaledStyle(style: TextStyle, factor: Float): TextStyle =
  style.copy(
    fontSize = style.fontSize * factor,
    lineHeight = style.lineHeight * factor,
  )

private fun scaledTypography(base: Typography, factor: Float): Typography {
  if (factor == 1f) return base
  return Typography(
    displaySmall = scaledStyle(base.displaySmall, factor),
    headlineMedium = scaledStyle(base.headlineMedium, factor),
    titleLarge = scaledStyle(base.titleLarge, factor),
    titleMedium = scaledStyle(base.titleMedium, factor),
    bodyLarge = scaledStyle(base.bodyLarge, factor),
    bodyMedium = scaledStyle(base.bodyMedium, factor),
    labelLarge = scaledStyle(base.labelLarge, factor),
    labelMedium = scaledStyle(base.labelMedium, factor),
    labelSmall = scaledStyle(base.labelSmall, factor),
  )
}

@Composable
fun AFreeBotTheme(
  customization: CustomizationSettings = CustomizationSettings(),
  content: @Composable () -> Unit,
) {
  val spec = AFreeThemes.byId(customization.themeId)
  val scale = (customization.fontScalePercent.coerceIn(85, 130)) / 100f
  val colorScheme = if (spec.isDark) {
    darkColorScheme(
      primary = spec.primary,
      onPrimary = spec.onPrimary,
      primaryContainer = spec.primarySoft,
      onPrimaryContainer = spec.primaryLight,
      secondary = spec.secondary,
      onSecondary = spec.bg,
      background = spec.bg,
      onBackground = spec.textPrimary,
      surface = spec.surface,
      onSurface = spec.textPrimary,
      surfaceVariant = spec.surfaceHigh,
      onSurfaceVariant = spec.textSecondary,
      outline = spec.border,
      error = spec.danger,
    )
  } else {
    lightColorScheme(
      primary = spec.primary,
      onPrimary = spec.onPrimary,
      primaryContainer = spec.primarySoft,
      onPrimaryContainer = spec.primaryLight,
      secondary = spec.secondary,
      onSecondary = spec.bg,
      background = spec.bg,
      onBackground = spec.textPrimary,
      surface = spec.surface,
      onSurface = spec.textPrimary,
      surfaceVariant = spec.surfaceHigh,
      onSurfaceVariant = spec.textSecondary,
      outline = spec.border,
      error = spec.danger,
    )
  }

  CompositionLocalProvider(
    LocalAFreeTheme provides spec,
    LocalAFreeCustomization provides customization,
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = scaledTypography(TaskPilotTypography, scale),
      content = content,
    )
  }
}
