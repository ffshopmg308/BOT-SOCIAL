package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.afree.CustomizationSettings

@Immutable
data class AFreeThemeSpec(
  val id: String,
  val name: String,
  val categoryLabel: String,
  val isDark: Boolean,
  val bg: Color,
  val bgSecondary: Color,
  val surface: Color,
  val surfaceHigh: Color,
  val border: Color,
  val primary: Color,
  val primaryLight: Color,
  val secondary: Color,
  val amber: Color,
  val danger: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textMuted: Color,
) {
  val primarySoft: Color get() = primary.copy(alpha = if (isDark) 0.19f else 0.13f)
  val secondarySoft: Color get() = secondary.copy(alpha = if (isDark) 0.18f else 0.13f)
  val amberSoft: Color get() = amber.copy(alpha = if (isDark) 0.18f else 0.13f)
  val dangerSoft: Color get() = danger.copy(alpha = if (isDark) 0.18f else 0.13f)
  val onPrimary: Color get() = if (isColorBright(primary)) Color(0xFF0A0D12) else Color.White
}

private fun isColorBright(c: Color): Boolean {
  val lum = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
  return lum > 0.62f
}

private fun darkTheme(
  id: String,
  name: String,
  category: String,
  bg: Long,
  bg2: Long,
  surface: Long,
  surfaceHigh: Long,
  border: Long,
  primary: Long,
  primaryLight: Long,
  secondary: Long = 0xFF10B981,
  amber: Long = 0xFFF59E0B,
  danger: Long = 0xFFEF4444,
  textPrimary: Long = 0xFFF8FAFC,
  textSecondary: Long = 0xFFCBD5E1,
  textMuted: Long = 0xFF94A3B8,
) = AFreeThemeSpec(
  id = id,
  name = name,
  categoryLabel = category,
  isDark = true,
  bg = Color(bg),
  bgSecondary = Color(bg2),
  surface = Color(surface),
  surfaceHigh = Color(surfaceHigh),
  border = Color(border),
  primary = Color(primary),
  primaryLight = Color(primaryLight),
  secondary = Color(secondary),
  amber = Color(amber),
  danger = Color(danger),
  textPrimary = Color(textPrimary),
  textSecondary = Color(textSecondary),
  textMuted = Color(textMuted),
)

private fun lightTheme(
  id: String,
  name: String,
  category: String,
  bg: Long,
  bg2: Long,
  surface: Long,
  surfaceHigh: Long,
  border: Long,
  primary: Long,
  primaryLight: Long,
  secondary: Long = 0xFF059669,
  amber: Long = 0xFFD97706,
  danger: Long = 0xFFDC2626,
  textPrimary: Long = 0xFF0F172A,
  textSecondary: Long = 0xFF334155,
  textMuted: Long = 0xFF64748B,
) = AFreeThemeSpec(
  id = id,
  name = name,
  categoryLabel = category,
  isDark = false,
  bg = Color(bg),
  bgSecondary = Color(bg2),
  surface = Color(surface),
  surfaceHigh = Color(surfaceHigh),
  border = Color(border),
  primary = Color(primary),
  primaryLight = Color(primaryLight),
  secondary = Color(secondary),
  amber = Color(amber),
  danger = Color(danger),
  textPrimary = Color(textPrimary),
  textSecondary = Color(textSecondary),
  textMuted = Color(textMuted),
)

/**
 * 36 thèmes complets : 18 styles Dark Mode distincts + 18 thèmes Clairs & Colorés.
 */
object AFreeThemes {
  val all: List<AFreeThemeSpec> = listOf(
    // ==================== 18 DARK MODE STYLES ====================
    darkTheme(
      id = "obsidian_orange", name = "Obsidian Braise", category = "Sombre Pro",
      bg = 0xFF0B0E14, bg2 = 0xFF141018, surface = 0xFF141923, surfaceHigh = 0xFF1D2433, border = 0xFF283246,
      primary = 0xFFFF7A00, primaryLight = 0xFFFF9A2E,
    ),
    darkTheme(
      id = "amoled_pure", name = "AMOLED Noir Pur", category = "Sombre OLED",
      bg = 0xFF000000, bg2 = 0xFF070709, surface = 0xFF0C0D10, surfaceHigh = 0xFF16181D, border = 0xFF242730,
      primary = 0xFF00E5FF, primaryLight = 0xFF67E8F9, secondary = 0xFF22C55E,
    ),
    darkTheme(
      id = "midnight_ocean", name = "Océan Minuit", category = "Sombre Bleu",
      bg = 0xFF07111E, bg2 = 0xFF0D1D33, surface = 0xFF0F1D31, surfaceHigh = 0xFF172B47, border = 0xFF233F66,
      primary = 0xFF0EA5E9, primaryLight = 0xFF38BDF8, secondary = 0xFF2DD4BF,
    ),
    darkTheme(
      id = "cyberpunk_2077", name = "Cyberpunk 2077", category = "Sombre Néon",
      bg = 0xFF0D0817, bg2 = 0xFF1B0E2E, surface = 0xFF161026, surfaceHigh = 0xFF23193B, border = 0xFF3B2863,
      primary = 0xFFFF2E93, primaryLight = 0xFFFF6BB5, secondary = 0xFF00F5D4, amber = 0xFFFEE440,
    ),
    darkTheme(
      id = "matrix_terminal", name = "Terminal Matrix", category = "Sombre Hacker",
      bg = 0xFF040B06, bg2 = 0xFF08190D, surface = 0xFF0A140D, surfaceHigh = 0xFF112416, border = 0xFF1D4025,
      primary = 0xFF00E676, primaryLight = 0xFF69F0AE, secondary = 0xFF14B8A6, textSecondary = 0xFFA7F3D0, textMuted = 0xFF6EE7B7,
    ),
    darkTheme(
      id = "crimson_carbon", name = "Carbone Carmin", category = "Sombre Sport",
      bg = 0xFF110A0C, bg2 = 0xFF1E0E13, surface = 0xFF1A1013, surfaceHigh = 0xFF26171C, border = 0xFF3D222B,
      primary = 0xFFF43F5E, primaryLight = 0xFFFB7185, secondary = 0xFF34D399,
    ),
    darkTheme(
      id = "nord_frost", name = "Nord Polaire", category = "Sombre Doux",
      bg = 0xFF242933, bg2 = 0xFF2E3440, surface = 0xFF2E3440, surfaceHigh = 0xFF3B4252, border = 0xFF4C566A,
      primary = 0xFF88C0D0, primaryLight = 0xFF8FBCBB, secondary = 0xFFA3BE8C, amber = 0xFFEBCB8B, danger = 0xFFBF616A,
    ),
    darkTheme(
      id = "dracula_velvet", name = "Dracula Velours", category = "Sombre Studio",
      bg = 0xFF1E1F29, bg2 = 0xFF282A36, surface = 0xFF282A36, surfaceHigh = 0xFF343746, border = 0xFF44475A,
      primary = 0xFFBD93F9, primaryLight = 0xFFD6ACFF, secondary = 0xFF50FA7B, amber = 0xFFFFB86C, danger = 0xFFFF5555,
    ),
    darkTheme(
      id = "monokai_studio", name = "Monokai Studio", category = "Sombre Code",
      bg = 0xFF1B1C17, bg2 = 0xFF272822, surface = 0xFF272822, surfaceHigh = 0xFF33342C, border = 0xFF49483E,
      primary = 0xFFA6E22E, primaryLight = 0xFFC5F467, secondary = 0xFF66D9EF, amber = 0xFFFD971F, danger = 0xFFF92672,
    ),
    darkTheme(
      id = "catppuccin_mocha", name = "Catppuccin Mocha", category = "Sombre Pastel",
      bg = 0xFF11111B, bg2 = 0xFF1E1E2E, surface = 0xFF1E1E2E, surfaceHigh = 0xFF313244, border = 0xFF45475A,
      primary = 0xFFCBA6F7, primaryLight = 0xFFF5C2E7, secondary = 0xFFA6E3A1, amber = 0xFFF9E2AF, danger = 0xFFF38BA8,
    ),
    darkTheme(
      id = "tokyo_night", name = "Tokyo Night", category = "Sombre Néon",
      bg = 0xFF16161E, bg2 = 0xFF1A1B26, surface = 0xFF1F2335, surfaceHigh = 0xFF292E42, border = 0xFF3B4261,
      primary = 0xFF7AA2F7, primaryLight = 0xFF7DCFFF, secondary = 0xFF9ECE6A, amber = 0xFFE0AF68, danger = 0xFFF7768E,
    ),
    darkTheme(
      id = "synthwave_84", name = "Synthwave '84", category = "Sombre Rétro",
      bg = 0xFF17102A, bg2 = 0xFF241B3E, surface = 0xFF22173B, surfaceHigh = 0xFF2F2152, border = 0xFF4D3480,
      primary = 0xFFFF7EDB, primaryLight = 0xFFFFA8E9, secondary = 0xFF36F9F6, amber = 0xFFFEDE5D, danger = 0xFFFE4450,
    ),
    darkTheme(
      id = "emerald_forest", name = "Forêt Émeraude", category = "Sombre Nature",
      bg = 0xFF071410, bg2 = 0xFF0C221B, surface = 0xFF0E1F19, surfaceHigh = 0xFF152E25, border = 0xFF234B3D,
      primary = 0xFF10B981, primaryLight = 0xFF34D399, secondary = 0xFF38BDF8,
    ),
    darkTheme(
      id = "royal_black_gold", name = "Noir & Or Royal", category = "Sombre Luxe",
      bg = 0xFF09090B, bg2 = 0xFF17140C, surface = 0xFF141316, surfaceHigh = 0xFF211E18, border = 0xFF3D3422,
      primary = 0xFFF59E0B, primaryLight = 0xFFFBBF24, secondary = 0xFF10B981,
    ),
    darkTheme(
      id = "graphite_minimal", name = "Graphite Minimal", category = "Sombre Sobre",
      bg = 0xFF121316, bg2 = 0xFF191B20, surface = 0xFF1C1E24, surfaceHigh = 0xFF272A32, border = 0xFF363A45,
      primary = 0xFFE2E8F0, primaryLight = 0xFFFFFFFF, secondary = 0xFF38BDF8,
    ),
    darkTheme(
      id = "volcano_magma", name = "Magma Volcanique", category = "Sombre Chaud",
      bg = 0xFF140906, bg2 = 0xFF240F09, surface = 0xFF1F100C, surfaceHigh = 0xFF2E1711, border = 0xFF4D2419,
      primary = 0xFFFF5722, primaryLight = 0xFFFF8A65, secondary = 0xFF34D399,
    ),
    darkTheme(
      id = "aurora_borealis", name = "Aurore Boréale", category = "Sombre Cosmique",
      bg = 0xFF071318, bg2 = 0xFF12192E, surface = 0xFF0E1B24, surfaceHigh = 0xFF162836, border = 0xFF254257,
      primary = 0xFF2DD4BF, primaryLight = 0xFF5EEAD4, secondary = 0xFFA78BFA,
    ),
    darkTheme(
      id = "espresso_dark", name = "Espresso Grillé", category = "Sombre Doux",
      bg = 0xFF16110E, bg2 = 0xFF211813, surface = 0xFF221A16, surfaceHigh = 0xFF2F241E, border = 0xFF4A382E,
      primary = 0xFFD97706, primaryLight = 0xFFF59E0B, secondary = 0xFF34D399, textPrimary = 0xFFFAF5F0, textSecondary = 0xFFE7DCD3, textMuted = 0xFFB8A699,
    ),

    // ==================== 18 LIGHT & VIBRANT THEMES ====================
    lightTheme(
      id = "daylight_crisp", name = "Lumière Jour", category = "Clair Net",
      bg = 0xFFF8FAFC, bg2 = 0xFFEFF6FF, surface = 0xFFFFFFFF, surfaceHigh = 0xFFF1F5F9, border = 0xFFCBD5E1,
      primary = 0xFFFF6B00, primaryLight = 0xFFEA580C,
    ),
    lightTheme(
      id = "afree_sunshine", name = "AFree Soleil", category = "Clair Signature",
      bg = 0xFFFFF8F3, bg2 = 0xFFFFEDD5, surface = 0xFFFFFFFF, surfaceHigh = 0xFFFFF1E6, border = 0xFFFED7AA,
      primary = 0xFFFF7A00, primaryLight = 0xFFC2410C,
    ),
    lightTheme(
      id = "nordic_snow", name = "Neige Nordique", category = "Clair Glacé",
      bg = 0xFFECEFF4, bg2 = 0xFFE5E9F0, surface = 0xFFFFFFFF, surfaceHigh = 0xFFE5E9F0, border = 0xFFD8DEE9,
      primary = 0xFF0284C7, primaryLight = 0xFF0369A1,
    ),
    lightTheme(
      id = "mint_breeze", name = "Brise Menthe", category = "Clair Frais",
      bg = 0xFFF0FDF4, bg2 = 0xFFDCFCE7, surface = 0xFFFFFFFF, surfaceHigh = 0xFFE6F9EE, border = 0xFFBBF7D0,
      primary = 0xFF059669, primaryLight = 0xFF047857, secondary = 0xFF0284C7,
    ),
    lightTheme(
      id = "peach_sorbet", name = "Sorbet Pêche", category = "Clair Doux",
      bg = 0xFFFFF5F2, bg2 = 0xFFFFE4DE, surface = 0xFFFFFFFF, surfaceHigh = 0xFFFFECE8, border = 0xFFFECACA,
      primary = 0xFFF97316, primaryLight = 0xFFEA580C,
    ),
    lightTheme(
      id = "lavender_cloud", name = "Nuage Lavande", category = "Clair Pastel",
      bg = 0xFFF5F3FF, bg2 = 0xFFEDE9FE, surface = 0xFFFFFFFF, surfaceHigh = 0xFFEDE9FE, border = 0xFFDDD6FE,
      primary = 0xFF7C3AED, primaryLight = 0xFF6D28D9,
    ),
    lightTheme(
      id = "rose_quartz", name = "Quartz Rose", category = "Clair Élégant",
      bg = 0xFFFFF1F2, bg2 = 0xFFFFE4E6, surface = 0xFFFFFFFF, surfaceHigh = 0xFFFFE4E6, border = 0xFFFECDD3,
      primary = 0xFFE11D48, primaryLight = 0xFFBE123C,
    ),
    lightTheme(
      id = "azure_horizon", name = "Horizon Azur", category = "Clair Pro",
      bg = 0xFFF0F9FF, bg2 = 0xFFE0F2FE, surface = 0xFFFFFFFF, surfaceHigh = 0xFFE0F2FE, border = 0xFFBAE6FD,
      primary = 0xFF0284C7, primaryLight = 0xFF0369A1,
    ),
    lightTheme(
      id = "solar_sand", name = "Sable Doré", category = "Clair Chaleur",
      bg = 0xFFFEFCE8, bg2 = 0xFFFEF3C7, surface = 0xFFFFFFFF, surfaceHigh = 0xFFFEF9C3, border = 0xFFFDE68A,
      primary = 0xFFD97706, primaryLight = 0xFFB45309,
    ),
    lightTheme(
      id = "paper_ink", name = "Papier & Encre", category = "Clair Lecture",
      bg = 0xFFFAF9F6, bg2 = 0xFFF1EFEA, surface = 0xFFFFFFFF, surfaceHigh = 0xFFF3F1EC, border = 0xFFD6D3CD,
      primary = 0xFF1E293B, primaryLight = 0xFF0F172A, secondary = 0xFF0F766E,
    ),
    lightTheme(
      id = "sakura_blossom", name = "Fleur Sakura", category = "Clair Japonais",
      bg = 0xFFFDF2F8, bg2 = 0xFFFCE7F3, surface = 0xFFFFFFFF, surfaceHigh = 0xFFFCE7F3, border = 0xFFFBCFE8,
      primary = 0xFFDB2777, primaryLight = 0xFFBE185D,
    ),
    lightTheme(
      id = "matcha_zen", name = "Matcha Zen", category = "Clair Nature",
      bg = 0xFFF4F7F0, bg2 = 0xFFE6EEDD, surface = 0xFFFFFFFF, surfaceHigh = 0xFFEAF1E3, border = 0xFFCDE0BC,
      primary = 0xFF4D7C0F, primaryLight = 0xFF3F6212,
    ),
    lightTheme(
      id = "ocean_foam", name = "Écume Turquoise", category = "Clair Lagon",
      bg = 0xFFF0FDFA, bg2 = 0xFFCCFBF1, surface = 0xFFFFFFFF, surfaceHigh = 0xFFCCFBF1, border = 0xFF99F6E4,
      primary = 0xFF0D9488, primaryLight = 0xFF0F766E,
    ),
    lightTheme(
      id = "citrus_burst", name = "Agrume Éclat", category = "Clair Dynamique",
      bg = 0xFFF7FEE7, bg2 = 0xFFECFCCB, surface = 0xFFFFFFFF, surfaceHigh = 0xFFECFCCB, border = 0xFFD9F99D,
      primary = 0xFF65A30D, primaryLight = 0xFF4D7C0F,
    ),
    lightTheme(
      id = "terracotta_warm", name = "Terre Cuite", category = "Clair Méditerranée",
      bg = 0xFFFCF7F4, bg2 = 0xFFF7EAE2, surface = 0xFFFFFFFF, surfaceHigh = 0xFFF6EBE4, border = 0xFFE7CFC0,
      primary = 0xFFC2410C, primaryLight = 0xFF9A3412,
    ),
    lightTheme(
      id = "violet_pop", name = "Violet Pop", category = "Clair Créatif",
      bg = 0xFFFAF5FF, bg2 = 0xFFF3E8FF, surface = 0xFFFFFFFF, surfaceHigh = 0xFFF3E8FF, border = 0xFFE9D5FF,
      primary = 0xFF9333EA, primaryLight = 0xFF7E22CE,
    ),
    lightTheme(
      id = "frosted_glass", name = "Verre Givré", category = "Clair Cristal",
      bg = 0xFFF1F5F9, bg2 = 0xFFE2E8F0, surface = 0xFFFFFFFF, surfaceHigh = 0xFFE2E8F0, border = 0xFFCBD5E1,
      primary = 0xFF2563EB, primaryLight = 0xFF1D4ED8,
    ),
    lightTheme(
      id = "coral_sunset", name = "Coucher Corail", category = "Clair Chaleureux",
      bg = 0xFFFFF7ED, bg2 = 0xFFFFE7D4, surface = 0xFFFFFFFF, surfaceHigh = 0xFFFFEDD5, border = 0xFFFED7AA,
      primary = 0xFFE11D48, primaryLight = 0xFFBE123C, secondary = 0xFFEA580C,
    ),
  )

  fun byId(id: String?): AFreeThemeSpec =
    all.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: all.first()
}

val LocalAFreeTheme = staticCompositionLocalOf { AFreeThemes.all.first() }
val LocalAFreeCustomization = staticCompositionLocalOf { CustomizationSettings() }
