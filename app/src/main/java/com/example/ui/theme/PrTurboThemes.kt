package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class DisplayStyle(val id: String, val label: String, val subtitle: String) {
  MODERN("modern", "Moderne", "Cartes douces et aérées"),
  COMPACT("compact", "Compact", "Densité maximale"),
  NEON_BORDER("neon", "Néon Cyber", "Bordures lumineuses accentuées"),
  MINIMAL("minimal", "Épuré", "Surfaces légères minimalistes");

  companion object {
    fun fromId(id: String?): DisplayStyle =
      entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MODERN
  }
}

@Immutable
data class CustomizationSettings(
  val themeId: String = "cyan_daylight",
  val displayStyle: DisplayStyle = DisplayStyle.MODERN,
  val fontScale: Float = 1.0f,
  val avatarEmoji: String = "⚡",
  val bio: String = "",
)

@Immutable
data class PrTurboThemeSpec(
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
  val onPrimary: Color get() = if (isBrightColor(primary)) Color(0xFF0A0D12) else Color.White
}

private fun isBrightColor(c: Color): Boolean =
  (0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue) > 0.62f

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
) = PrTurboThemeSpec(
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
) = PrTurboThemeSpec(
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

object PrTurboThemes {
  val DEFAULT_ID = "cyan_daylight"

  val ALL: List<PrTurboThemeSpec> = listOf(
    // --- NOIR ET BLANC (ÉLÉGANCE MONOCHROME) ---
    darkTheme(
      id = "monochrome_dark",
      name = "Noir et Blanc (Sombre)",
      category = "Noir & Blanc",
      bg = 0xFF000000,
      bg2 = 0xFF0A0A0A,
      surface = 0xFF111111,
      surfaceHigh = 0xFF1C1C1C,
      border = 0xFF2E2E2E,
      primary = 0xFFFFFFFF,
      primaryLight = 0xFFD4D4D4,
      secondary = 0xFF22C55E,
      amber = 0xFFEAB308,
      danger = 0xFFEF4444,
      textPrimary = 0xFFFFFFFF,
      textSecondary = 0xFFD4D4D4,
      textMuted = 0xFF8C8C8C,
    ),
    lightTheme(
      id = "monochrome_light",
      name = "Noir et Blanc (Clair)",
      category = "Noir & Blanc",
      bg = 0xFFFFFFFF,
      bg2 = 0xFFF4F4F5,
      surface = 0xFFFAFAFA,
      surfaceHigh = 0xFFEEEEEE,
      border = 0xFFD4D4D8,
      primary = 0xFF0A0A0A,
      primaryLight = 0xFF3F3F46,
      secondary = 0xFF16A34A,
      amber = 0xFFCA8A04,
      danger = 0xFFDC2626,
      textPrimary = 0xFF09090B,
      textSecondary = 0xFF27272A,
      textMuted = 0xFF71717A,
    ),

    // --- CLASSIQUES & CLAIRS PR-TURBO ---
    lightTheme("cyan_daylight", "PR-Turbo Clair", "Clair", 0xFFF4F6FA, 0xFFE9EEF6, 0xFFFFFFFF, 0xFFEDF1F7, 0xFFDCE3EE, 0xFF0891B2, 0xFF22D3EE),
    lightTheme("pure_daylight", "Jour Pur", "Clair", 0xFFF8FAFC, 0xFFEFF6FF, 0xFFFFFFFF, 0xFFF1F5F9, 0xFFCBD5E1, 0xFF0284C7, 0xFF38BDF8),
    lightTheme("paper_warm", "Papier Crème", "Clair", 0xFFFAF6F0, 0xFFF2EAE0, 0xFFFFFFFF, 0xFFF5EDE2, 0xFFE2D4C3, 0xFFC2410C, 0xFFEA580C),
    lightTheme("mint_breeze", "Brise Menthe", "Clair", 0xFFF0FDF4, 0xFFE0F9E9, 0xFFFFFFFF, 0xFFE6FBF0, 0xFFBBF7D0, 0xFF059669, 0xFF10B981),
    lightTheme("sky_horizon", "Horizon Azur", "Clair", 0xFFF0F9FF, 0xFFE0F2FE, 0xFFFFFFFF, 0xFFE6F4FE, 0xFFBAE6FD, 0xFF0369A1, 0xFF0EA5E9),
    lightTheme("lavender_mist", "Brume Lavande", "Clair", 0xFFF5F3FF, 0xFFEDE9FE, 0xFFFFFFFF, 0xFFF1EEFE, 0xFFDDD6FE, 0xFF7C3AED, 0xFFA78BFA),
    lightTheme("peach_blossom", "Pêche Douce", "Clair", 0xFFFFF7ED, 0xFFFFEDD5, 0xFFFFFFFF, 0xFFFFF0DF, 0xFFFED7AA, 0xFFEA580C, 0xFFFB923C),
    lightTheme("sand_dune", "Dune Sable", "Clair", 0xFFFDF8F3, 0xFFF5ECE1, 0xFFFFFFFF, 0xFFF7EFE6, 0xFFE7D8C5, 0xFFB45309, 0xFFD97706),
    lightTheme("sage_garden", "Jardin Sauge", "Clair", 0xFFF3F6F4, 0xFFE5ECE8, 0xFFFFFFFF, 0xFFEAEEEB, 0xFFC8D5CD, 0xFF3F6212, 0xFF65A30D),
    lightTheme("ocean_glass", "Verre Océan", "Clair", 0xFFECFEFF, 0xFFCFFAFE, 0xFFFFFFFF, 0xFFDEF9FC, 0xFFA5F3FC, 0xFF0E7490, 0xFF06B6D4),
    lightTheme("rose_quartz", "Quartz Rose", "Clair", 0xFFFFF1F2, 0xFFFFE4E6, 0xFFFFFFFF, 0xFFFFEAEC, 0xFFFECDD3, 0xFFE11D48, 0xFFFB7185),
    lightTheme("solarized_light", "Solarized Clair", "Clair", 0xFFFDF6E3, 0xFFEEE8D5, 0xFFFFFBF0, 0xFFF4EFE0, 0xFFE0D7C1, 0xFF268BD2, 0xFF2AA198, textPrimary = 0xFF073642, textSecondary = 0xFF586E75),
    lightTheme("nord_snow", "Nord Neige", "Clair", 0xFFECEFF4, 0xFFE5E9F0, 0xFFFFFFFF, 0xFFF0F3F8, 0xFFD8DEE9, 0xFF5E81AC, 0xFF81A1C1, textPrimary = 0xFF2E3440, textSecondary = 0xFF4C566A),
    lightTheme("slate_studio", "Studio Ardoise", "Clair", 0xFFF1F5F9, 0xFFE2E8F0, 0xFFFFFFFF, 0xFFE9EFF6, 0xFFCBD5E1, 0xFF334155, 0xFF64748B),

    // --- DARK MODE CLASSIQUES & PRO ---
    darkTheme("obsidian_cyan", "Obsidian Cyan", "Dark Pro", 0xFF090E17, 0xFF0F172A, 0xFF111A2B, 0xFF19243A, 0xFF26354F, 0xFF06B6D4, 0xFF22D3EE),
    darkTheme("amoled_noir", "AMOLED Noir Pur", "Dark OLED", 0xFF000000, 0xFF050505, 0xFF0B0B0D, 0xFF141418, 0xFF26262E, 0xFF22D3EE, 0xFF67E8F9),
    darkTheme("amoled_orange", "AMOLED Flamme", "Dark OLED", 0xFF000000, 0xFF090604, 0xFF100C09, 0xFF19130E, 0xFF2E2219, 0xFFFF6A1A, 0xFFFF9654),
    darkTheme("amoled_emerald", "AMOLED Matrix", "Dark OLED", 0xFF000000, 0xFF030A06, 0xFF08140C, 0xFF102016, 0xFF1B3A26, 0xFF00E676, 0xFF69F0AE),
    darkTheme("graphite_slate", "Graphite Pro", "Dark Pro", 0xFF0F1115, 0xFF161920, 0xFF1B1F27, 0xFF232833, 0xFF323946, 0xFF38BDF8, 0xFF7DD3FC),
    darkTheme("midnight_violet", "Minuit Violet", "Dark Pro", 0xFF0B0714, 0xFF120C21, 0xFF18112B, 0xFF21173A, 0xFF322354, 0xFF8B5CF6, 0xFFA78BFA),
    darkTheme("catppuccin_mocha", "Catppuccin Mocha", "Développeur", 0xFF1E1E2E, 0xFF181825, 0xFF252538, 0xFF313244, 0xFF45475A, 0xFFCBA6F7, 0xFFF5C2E7, secondary = 0xFFA6E3A1, amber = 0xFFF9E2AF, danger = 0xFFF38BA8, textPrimary = 0xFFCDD6F4, textSecondary = 0xFFBAC2DE),
    darkTheme("dracula", "Dracula", "Développeur", 0xFF21222C, 0xFF191A21, 0xFF282A36, 0xFF343746, 0xFF44475A, 0xFFBD93F9, 0xFFFF79C6, secondary = 0xFF50FA7B, amber = 0xFFF1FA8C, danger = 0xFFFF5555, textPrimary = 0xFFF8F8F2),
    darkTheme("tokyo_night", "Tokyo Night", "Développeur", 0xFF16161E, 0xFF1A1B26, 0xFF1F2335, 0xFF292E42, 0xFF3B4261, 0xFF7AA2F7, 0xFFBB9AF7, secondary = 0xFF9ECE6A, amber = 0xFFE0AF68, danger = 0xFFF7768E, textPrimary = 0xFFC0CAF5),
    darkTheme("nord_frost", "Nord Froid", "Développeur", 0xFF242933, 0xFF2E3440, 0xFF323845, 0xFF3B4252, 0xFF4C566A, 0xFF88C0D0, 0xFF8FBCBB, secondary = 0xFFA3BE8C, amber = 0xFFEBCB8B, danger = 0xFFBF616A, textPrimary = 0xFFECEFF4),
    darkTheme("gruvbox_dark", "Gruvbox Dark", "Développeur", 0xFF1D2021, 0xFF282828, 0xFF32302F, 0xFF3C3836, 0xFF504945, 0xFFFE8019, 0xFFFABD2F, secondary = 0xFFB8BB26, amber = 0xFFD79921, danger = 0xFFFB4934, textPrimary = 0xFFEBDBB2),
    darkTheme("solarized_dark", "Solarized Dark", "Développeur", 0xFF00212B, 0xFF002B36, 0xFF073642, 0xFF0D4250, 0xFF1E5563, 0xFF268BD2, 0xFF2AA198, secondary = 0xFF859900, amber = 0xFFB58900, danger = 0xFFDC322F, textPrimary = 0xFFEEE8D5),
    darkTheme("rose_pine", "Rosé Pine", "Développeur", 0xFF191724, 0xFF1F1D2E, 0xFF232136, 0xFF2A273F, 0xFF403D52, 0xFFEB6F92, 0xFFC4A7E7, secondary = 0xFF31748F, amber = 0xFFF6C177, danger = 0xFFEB6F92, textPrimary = 0xFFE0DEF4),

    // --- NÉON, GAMING & AMBIANCE ---
    darkTheme("synthwave_84", "Synthwave 84", "Néon", 0xFF170B2A, 0xFF21103C, 0xFF261344, 0xFF331B5B, 0xFF4F2A84, 0xFFFF2A85, 0xFF36F9F6, secondary = 0xFF72F1B8, amber = 0xFFFEDE5D),
    darkTheme("cyberpunk_neon", "Cyberpunk 2077", "Néon", 0xFF0D0D12, 0xFF14141D, 0xFF181823, 0xFF232333, 0xFF3E3A1F, 0xFFFCEE0A, 0xFF00F0FF, secondary = 0xFF00F0FF, amber = 0xFFFF9E00, danger = 0xFFFF003C),
    darkTheme("matrix_emerald", "Matrix Code", "Néon", 0xFF040A06, 0xFF07120A, 0xFF0B1C10, 0xFF122A19, 0xFF1E462B, 0xFF00E676, 0xFF69F0AE, textPrimary = 0xFFE8FFF0),
    darkTheme("neon_lime", "Citron Électrique", "Néon", 0xFF090D07, 0xFF10160C, 0xFF151E11, 0xFF1E2B18, 0xFF314427, 0xFFA3E635, 0xFFBEF264),
    darkTheme("deep_ocean", "Abysses Océan", "Ambiance", 0xFF04111D, 0xFF071A2B, 0xFF0B2338, 0xFF10304C, 0xFF1D496E, 0xFF0EA5E9, 0xFF38BDF8),
    darkTheme("crimson_forge", "Forge Carmin", "Ambiance", 0xFF130709, 0xFF1D0B0E, 0xFF250F13, 0xFF33151A, 0xFF4F222A, 0xFFE11D48, 0xFFFB7185),
    darkTheme("coffee_espresso", "Café Espresso", "Ambiance", 0xFF140E0A, 0xFF1D150F, 0xFF261C14, 0xFF33261B, 0xFF4A3728, 0xFFD97706, 0xFFF59E0B, textPrimary = 0xFFFDF3E7),
    darkTheme("sunset_ember", "Coucher Braise", "Ambiance", 0xFF160B12, 0xFF20101A, 0xFF291421, 0xFF381C2E, 0xFF532A45, 0xFFF97316, 0xFFFB7185),
    darkTheme("arctic_night", "Nuit Arctique", "Ambiance", 0xFF061018, 0xFF0B1926, 0xFF102436, 0xFF163149, 0xFF244968, 0xFF2DD4BF, 0xFF5EEAD4),
    darkTheme("royal_indigo", "Indigo Royal", "Ambiance", 0xFF0A0D1F, 0xFF101530, 0xFF151C3D, 0xFF1E2852, 0xFF2F3D73, 0xFF6366F1, 0xFF818CF8),
    darkTheme("velvet_plum", "Prune Velours", "Ambiance", 0xFF140A18, 0xFF1E1024, 0xFF27152E, 0xFF351D3E, 0xFF4F2C5C, 0xFFD946EF, 0xFFE879F9),
  )

  val AVATAR_EMOJIS: List<String> = listOf(
    "⚡", "🚀", "🤖", "🔥", "💎", "👑", "🛡️", "🎯",
    "🦊", "🐺", "🐉", "🦅", "🐯", "🦈", "🐼", "🦁",
    "🌙", "☀️", "⭐", "🌌", "🎮", "💻", "🛰️", "🔮",
  )

  fun byId(id: String?): PrTurboThemeSpec =
    ALL.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ALL.first()
}

val LocalPrTurboTheme = staticCompositionLocalOf { PrTurboThemes.ALL.first() }
val LocalPrTurboCustomization = staticCompositionLocalOf { CustomizationSettings() }
