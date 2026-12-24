package com.example.afree

import android.content.Context
import android.content.SharedPreferences

/**
 * Persistance des réglages du bot (timings en ms 0..+∞, objectifs Shorts/Vidéos, alternance, thèmes, profil).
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

  fun loadTaskSchedule(): AFreeTaskSchedule =
    runCatching {
      AFreeTaskSchedule.valueOf(prefs.getString(KEY_TASK_SCHEDULE, AFreeTaskSchedule.STAY_CURRENT.name).orEmpty())
    }.getOrDefault(AFreeTaskSchedule.STAY_CURRENT)

  fun saveTaskSchedule(schedule: AFreeTaskSchedule) {
    prefs.edit().putString(KEY_TASK_SCHEDULE, schedule.name).apply()
  }

  fun loadShortsTargetLimit(): Int = prefs.getInt(KEY_SHORTS_TARGET, 0).coerceAtLeast(0)
  fun saveShortsTargetLimit(limit: Int) {
    prefs.edit().putInt(KEY_SHORTS_TARGET, limit.coerceAtLeast(0)).apply()
  }

  fun loadVideosTargetLimit(): Int = prefs.getInt(KEY_VIDEOS_TARGET, 0).coerceAtLeast(0)
  fun saveVideosTargetLimit(limit: Int) {
    prefs.edit().putInt(KEY_VIDEOS_TARGET, limit.coerceAtLeast(0)).apply()
  }

  fun loadSpeedPercent(): Int {
    if (prefs.contains(KEY_SPEED_PERCENT)) {
      return prefs.getInt(KEY_SPEED_PERCENT, SpeedProfile.DEFAULT_SPEED_PERCENT)
        .coerceIn(SpeedProfile.MIN_SPEED_PERCENT, SpeedProfile.MAX_SPEED_PERCENT)
    }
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

  fun loadUseCustomTimings(): Boolean = prefs.getBoolean(KEY_USE_CUSTOM_TIMINGS, false)
  fun saveUseCustomTimings(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_USE_CUSTOM_TIMINGS, enabled).apply()
  }

  fun loadCustomTimings(): CustomTimingsMs {
    val fallback = SpeedProfile.fromPercent(loadSpeedPercent()).toCustomTimings()
    return CustomTimingsMs(
      tapDurationMs = prefs.getLong(KEY_MS_TAP, fallback.tapDurationMs).coerceAtLeast(0L),
      initialVerifyDelayMs = prefs.getLong(KEY_MS_INIT_VERIFY, fallback.initialVerifyDelayMs).coerceAtLeast(0L),
      verifyPollMs = prefs.getLong(KEY_MS_VERIFY_POLL, fallback.verifyPollMs).coerceAtLeast(0L),
      verifyMaxWaitMs = prefs.getLong(KEY_MS_VERIFY_MAX, fallback.verifyMaxWaitMs).coerceAtLeast(0L),
      scrollSettleMs = prefs.getLong(KEY_MS_SCROLL_SETTLE, fallback.scrollSettleMs).coerceAtLeast(0L),
      loopDelayMs = prefs.getLong(KEY_MS_LOOP_DELAY, fallback.loopDelayMs).coerceAtLeast(0L),
      swipeMs = prefs.getLong(KEY_MS_SWIPE, fallback.swipeMs).coerceAtLeast(0L),
      videoOpenPollMs = prefs.getLong(KEY_MS_VIDEO_OPEN, fallback.videoOpenPollMs).coerceAtLeast(0L),
      videoReturnSettleMs = prefs.getLong(KEY_MS_VIDEO_RETURN, fallback.videoReturnSettleMs).coerceAtLeast(0L),
    )
  }

  fun saveCustomTimings(t: CustomTimingsMs) {
    prefs.edit()
      .putLong(KEY_MS_TAP, t.tapDurationMs.coerceAtLeast(0L))
      .putLong(KEY_MS_INIT_VERIFY, t.initialVerifyDelayMs.coerceAtLeast(0L))
      .putLong(KEY_MS_VERIFY_POLL, t.verifyPollMs.coerceAtLeast(0L))
      .putLong(KEY_MS_VERIFY_MAX, t.verifyMaxWaitMs.coerceAtLeast(0L))
      .putLong(KEY_MS_SCROLL_SETTLE, t.scrollSettleMs.coerceAtLeast(0L))
      .putLong(KEY_MS_LOOP_DELAY, t.loopDelayMs.coerceAtLeast(0L))
      .putLong(KEY_MS_SWIPE, t.swipeMs.coerceAtLeast(0L))
      .putLong(KEY_MS_VIDEO_OPEN, t.videoOpenPollMs.coerceAtLeast(0L))
      .putLong(KEY_MS_VIDEO_RETURN, t.videoReturnSettleMs.coerceAtLeast(0L))
      .apply()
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

  fun loadCustomization(): CustomizationSettings = CustomizationSettings(
    themeId = prefs.getString(KEY_THEME_ID, "obsidian_orange").orEmpty().ifBlank { "obsidian_orange" },
    displayStyle = DisplayStyle.fromId(prefs.getString(KEY_DISPLAY_STYLE, DisplayStyle.MODERN.id)),
    cornerRadiusDp = prefs.getInt(KEY_CORNER_RADIUS, 18).coerceIn(6, 28),
    fontScalePercent = prefs.getInt(KEY_FONT_SCALE, 100).coerceIn(85, 118),
    gradientBackground = prefs.getBoolean(KEY_GRADIENT_BG, true),
    hapticFeedback = prefs.getBoolean(KEY_HAPTIC, true),
  )

  fun saveCustomization(c: CustomizationSettings) {
    prefs.edit()
      .putString(KEY_THEME_ID, c.themeId)
      .putString(KEY_DISPLAY_STYLE, c.displayStyle.id)
      .putInt(KEY_CORNER_RADIUS, c.cornerRadiusDp.coerceIn(6, 28))
      .putInt(KEY_FONT_SCALE, c.fontScalePercent.coerceIn(85, 118))
      .putBoolean(KEY_GRADIENT_BG, c.gradientBackground)
      .putBoolean(KEY_HAPTIC, c.hapticFeedback)
      .apply()
  }

  fun loadProfilePseudo(): String =
    prefs.getString(KEY_PROFILE_PSEUDO, "").orEmpty().ifBlank {
      "Bot-${(1000..9999).random().also { saveProfilePseudo("Bot-$it") }}"
    }

  fun saveProfilePseudo(pseudo: String) {
    prefs.edit().putString(KEY_PROFILE_PSEUDO, pseudo.trim().take(24)).apply()
  }

  fun loadProfileBio(): String = prefs.getString(KEY_PROFILE_BIO, "").orEmpty()
  fun saveProfileBio(bio: String) {
    prefs.edit().putString(KEY_PROFILE_BIO, bio.trim().take(160)).apply()
  }

  fun loadProfileEmoji(): String = prefs.getString(KEY_PROFILE_EMOJI, "🤖").orEmpty().ifBlank { "🤖" }
  fun saveProfileEmoji(emoji: String) {
    prefs.edit().putString(KEY_PROFILE_EMOJI, emoji.ifBlank { "🤖" }).apply()
  }

  fun loadBotId(): String = prefs.getString(KEY_BOT_ID, "").orEmpty()
  fun saveBotId(botId: String) {
    prefs.edit().putString(KEY_BOT_ID, botId.trim()).apply()
  }

  private companion object {
    const val KEY_MODE = "mode"
    const val KEY_TASK_SCHEDULE = "task_schedule"
    const val KEY_SHORTS_TARGET = "shorts_target_limit"
    const val KEY_VIDEOS_TARGET = "videos_target_limit"
    const val KEY_SPEED = "speed"
    const val KEY_SPEED_PERCENT = "speed_percent"
    const val KEY_USE_CUSTOM_TIMINGS = "use_custom_timings"
    const val KEY_MS_TAP = "ms_tap"
    const val KEY_MS_INIT_VERIFY = "ms_init_verify"
    const val KEY_MS_VERIFY_POLL = "ms_verify_poll"
    const val KEY_MS_VERIFY_MAX = "ms_verify_max"
    const val KEY_MS_SCROLL_SETTLE = "ms_scroll_settle"
    const val KEY_MS_LOOP_DELAY = "ms_loop_delay"
    const val KEY_MS_SWIPE = "ms_swipe"
    const val KEY_MS_VIDEO_OPEN = "ms_video_open"
    const val KEY_MS_VIDEO_RETURN = "ms_video_return"
    const val KEY_SHOW_OVERLAY = "show_overlay"
    const val KEY_MAX_LIKES = "max_likes"
    const val KEY_TOTAL_LIKES = "total_likes"
    const val KEY_THEME_ID = "theme_id"
    const val KEY_DISPLAY_STYLE = "display_style"
    const val KEY_CORNER_RADIUS = "corner_radius"
    const val KEY_FONT_SCALE = "font_scale"
    const val KEY_GRADIENT_BG = "gradient_bg"
    const val KEY_HAPTIC = "haptic"
    const val KEY_PROFILE_PSEUDO = "profile_pseudo"
    const val KEY_PROFILE_BIO = "profile_bio"
    const val KEY_PROFILE_EMOJI = "profile_emoji"
    const val KEY_BOT_ID = "bot_id"
  }
}
