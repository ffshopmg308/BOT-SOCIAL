package com.example.afree

import android.content.Context
import android.content.SharedPreferences

/**
 * Ultra-lightweight SharedPreferences persistence (zero manual coordinate storage).
 */
class AFreePreferences(context: Context) {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences("afree_bot_prefs", Context.MODE_PRIVATE)

  fun loadMode(): AFreeMode =
    runCatching { AFreeMode.valueOf(prefs.getString(KEY_MODE, AFreeMode.SHORTS.name).orEmpty()) }
      .getOrDefault(AFreeMode.SHORTS)

  fun saveMode(mode: AFreeMode) {
    prefs.edit().putString(KEY_MODE, mode.name).apply()
  }

  fun loadSpeedPercent(): Int {
    if (prefs.contains(KEY_SPEED_PERCENT)) {
      return prefs.getInt(KEY_SPEED_PERCENT, SpeedProfile.DEFAULT_SPEED_PERCENT)
        .coerceIn(SpeedProfile.MIN_SPEED_PERCENT, SpeedProfile.MAX_SPEED_PERCENT)
    }
    // Migrate legacy enum value if present
    val legacy = prefs.getString(KEY_SPEED, null)
    return when (legacy) {
      "SAFE" -> SpeedPreset.SAFE.percent
      "TURBO" -> SpeedPreset.TURBO.percent
      "FAST" -> SpeedPreset.FAST.percent
      else -> SpeedProfile.DEFAULT_SPEED_PERCENT
    }
  }

  fun saveSpeedPercent(percent: Int) {
    val safe = percent.coerceIn(SpeedProfile.MIN_SPEED_PERCENT, SpeedProfile.MAX_SPEED_PERCENT)
    prefs.edit().putInt(KEY_SPEED_PERCENT, safe).apply()
  }

  fun loadShowOverlay(): Boolean = prefs.getBoolean(KEY_SHOW_OVERLAY, true)
  fun saveShowOverlay(show: Boolean) {
    prefs.edit().putBoolean(KEY_SHOW_OVERLAY, show).apply()
  }

  fun loadMaxLikes(): Int = prefs.getInt(KEY_MAX_LIKES, 0).coerceAtLeast(0)
  fun saveMaxLikes(limit: Int) {
    prefs.edit().putInt(KEY_MAX_LIKES, limit.coerceAtLeast(0)).apply()
  }

  fun loadTotalLikes(): Int = prefs.getInt(KEY_TOTAL_LIKES, 0).coerceAtLeast(0)
  fun saveTotalLikes(count: Int) {
    prefs.edit().putInt(KEY_TOTAL_LIKES, count.coerceAtLeast(0)).apply()
  }

  private companion object {
    const val KEY_MODE = "mode"
    const val KEY_SPEED = "speed"
    const val KEY_SPEED_PERCENT = "speed_percent"
    const val KEY_SHOW_OVERLAY = "show_overlay"
    const val KEY_MAX_LIKES = "max_likes"
    const val KEY_TOTAL_LIKES = "total_likes"
  }
}
