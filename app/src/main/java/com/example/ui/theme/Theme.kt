package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle

private fun scaledTypography(base: Typography, scale: Float): Typography {
  val f = scale.coerceIn(0.85f, 1.25f)
  if (f == 1f) return base
  fun TextStyle.s() = copy(fontSize = fontSize * f, lineHeight = lineHeight * f)
  return base.copy(
    displaySmall = base.displaySmall.s(),
    headlineMedium = base.headlineMedium.s(),
    titleLarge = base.titleLarge.s(),
    titleMedium = base.titleMedium.s(),
    bodyLarge = base.bodyLarge.s(),
    bodyMedium = base.bodyMedium.s(),
    labelLarge = base.labelLarge.s(),
    labelMedium = base.labelMedium.s(),
    labelSmall = base.labelSmall.s(),
  )
}

@Composable
fun TaskPilotTheme(
  darkTheme: Boolean = false,
  customization: CustomizationSettings = CustomizationSettings(
    themeId = if (darkTheme) "obsidian_cyan" else PrTurboThemes.DEFAULT_ID,
  ),
  content: @Composable () -> Unit,
) {
  val spec = remember(customization.themeId) { PrTurboThemes.byId(customization.themeId) }
  val colorScheme = remember(spec) {
    if (spec.isDark) {
      darkColorScheme(
        primary = spec.primary,
        onPrimary = spec.onPrimary,
        primaryContainer = spec.primarySoft,
        onPrimaryContainer = spec.primaryLight,
        secondary = spec.secondary,
        onSecondary = spec.onPrimary,
        secondaryContainer = spec.secondarySoft,
        onSecondaryContainer = spec.secondary,
        tertiary = spec.amber,
        onTertiary = spec.onPrimary,
        tertiaryContainer = spec.amberSoft,
        onTertiaryContainer = spec.amber,
        background = spec.bg,
        onBackground = spec.textPrimary,
        surface = spec.surface,
        onSurface = spec.textPrimary,
        surfaceVariant = spec.surfaceHigh,
        onSurfaceVariant = spec.textSecondary,
        outline = spec.border,
        error = spec.danger,
        onError = spec.onPrimary,
        errorContainer = spec.dangerSoft,
        onErrorContainer = spec.danger,
      )
    } else {
      lightColorScheme(
        primary = spec.primary,
        onPrimary = spec.onPrimary,
        primaryContainer = spec.primarySoft,
        onPrimaryContainer = spec.primary,
        secondary = spec.secondary,
        onSecondary = spec.onPrimary,
        secondaryContainer = spec.secondarySoft,
        onSecondaryContainer = spec.secondary,
        tertiary = spec.amber,
        onTertiary = spec.onPrimary,
        tertiaryContainer = spec.amberSoft,
        onTertiaryContainer = spec.amber,
        background = spec.bg,
        onBackground = spec.textPrimary,
        surface = spec.surface,
        onSurface = spec.textPrimary,
        surfaceVariant = spec.surfaceHigh,
        onSurfaceVariant = spec.textSecondary,
        outline = spec.border,
        error = spec.danger,
        onError = spec.onPrimary,
        errorContainer = spec.dangerSoft,
        onErrorContainer = spec.danger,
      )
    }
  }
  val typography = remember(customization.fontScale) {
    scaledTypography(TaskPilotTypography, customization.fontScale)
  }

  CompositionLocalProvider(
    LocalPrTurboTheme provides spec,
    LocalPrTurboCustomization provides customization,
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = typography,
      content = content,
    )
  }
}
