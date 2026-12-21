package com.example.afree

import android.content.Context
import android.content.SharedPreferences

/**
 * Ultra-lightweight SharedPreferences persistence (zero DataStore/Room overhead).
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

  fun loadSpeedPreset(): SpeedPreset =
    runCatching { SpeedPreset.valueOf(prefs.getString(KEY_SPEED, SpeedPreset.FAST.name).orEmpty()) }
      .getOrDefault(SpeedPreset.FAST)

  fun saveSpeedPreset(preset: SpeedPreset) {
    prefs.edit().putString(KEY_SPEED, preset.name).apply()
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

  fun loadCalibration(): AFreeCalibration = AFreeCalibration(
    shortsHeartXRatio = prefs.getFloat(KEY_SX, 0.916f),
    shortsHeartYRatio = prefs.getFloat(KEY_SY, 0.495f),
    videoPillXRatio = prefs.getFloat(KEY_VX, 0.275f),
    videoPillYRatio = prefs.getFloat(KEY_VY, 0.594f),
    videoCloseXRatio = prefs.getFloat(KEY_CX, 0.925f),
    videoCloseYRatio = prefs.getFloat(KEY_CY, 0.088f),
  ).clamped()

  fun saveCalibration(cal: AFreeCalibration) {
    val c = cal.clamped()
    prefs.edit()
      .putFloat(KEY_SX, c.shortsHeartXRatio)
      .putFloat(KEY_SY, c.shortsHeartYRatio)
      .putFloat(KEY_VX, c.videoPillXRatio)
      .putFloat(KEY_VY, c.videoPillYRatio)
      .putFloat(KEY_CX, c.videoCloseXRatio)
      .putFloat(KEY_CY, c.videoCloseYRatio)
      .apply()
  }

  private companion object {
    const val KEY_MODE = "mode"
    const val KEY_SPEED = "speed"
    const val KEY_SHOW_OVERLAY = "show_overlay"
    const val KEY_MAX_LIKES = "max_likes"
    const val KEY_TOTAL_LIKES = "total_likes"
    const val KEY_SX = "shorts_hx"
    const val KEY_SY = "shorts_hy"
    const val KEY_VX = "video_px"
    const val KEY_VY = "video_py"
    const val KEY_CX = "video_cx"
    const val KEY_CY = "video_cy"
  }
}
