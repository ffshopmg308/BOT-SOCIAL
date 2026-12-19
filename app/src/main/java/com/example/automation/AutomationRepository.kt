package com.example.automation

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aEasyBotDataStore: DataStore<Preferences> by preferencesDataStore(name = "aeasybot_prefs")

data class PersistedSettings(
  val likesCount: Int = 0,
  val alreadyLikedSkippedCount: Int = 0,
  val scrollsCount: Int = 0,
  val failedVerifyCount: Int = 0,
  val likeTargetLimit: Int = 0,
  val likeButtonXRatio: Float = AFreeLikeEngine.DEFAULT_LIKE_X_RATIO,
  val likeButtonYRatio: Float = AFreeLikeEngine.DEFAULT_LIKE_Y_RATIO,
  val autoDetectHeartPosition: Boolean = true,
  val autoRefreshOnStuck: Boolean = true,
  val antiDuplicateEnabled: Boolean = true,
  val showOverlayWhenIdle: Boolean = true,
  val ocrEnabled: Boolean = AutomationConfig.isOcrSupportedOnDevice(),
  val humanModeEnabled: Boolean = true,
  val antiDetectionConfig: AntiDetectionConfig = AntiDetectionConfig(),
  val powerLevelPercent: Int = PerformanceEngine.DEFAULT_POWER_PERCENT,
  val fastDetectionBoost: Boolean = false,
  val rememberedVideos: Set<String> = emptySet(),
  val appOpenCount: Int = 0,
  val lastDonationPopupAtMs: Long = 0L,
)

class AutomationRepository(private val context: Context) {

  private object Keys {
    val LIKES_COUNT = intPreferencesKey("likes_count")
    val SKIPPED_ALREADY_LIKED = intPreferencesKey("skipped_already_liked")
    val SCROLLS_COUNT = intPreferencesKey("scrolls_count")
    val FAILED_VERIFY_COUNT = intPreferencesKey("failed_verify_count")
    val LIKE_TARGET_LIMIT = intPreferencesKey("like_target_limit")
    val LIKE_X_RATIO = floatPreferencesKey("like_x_ratio")
    val LIKE_Y_RATIO = floatPreferencesKey("like_y_ratio")
    val AUTO_DETECT_HEART = booleanPreferencesKey("auto_detect_heart_position")
    val AUTO_REFRESH_ON_STUCK = booleanPreferencesKey("auto_refresh_on_stuck")
    val ANTI_DUPLICATE_ENABLED = booleanPreferencesKey("anti_duplicate_enabled")
    val SHOW_OVERLAY_WHEN_IDLE = booleanPreferencesKey("show_overlay_when_idle")
    val OCR_ENABLED = booleanPreferencesKey("ocr_enabled")
    val HUMAN_MODE_ENABLED = booleanPreferencesKey("human_mode_enabled")
    val AD_ENABLED = booleanPreferencesKey("ad_enabled")
    val AD_LEVEL = stringPreferencesKey("ad_level")
    val AD_ORGANIC_GESTURES = booleanPreferencesKey("ad_organic_gestures")
    val AD_NATURAL_WATCH = booleanPreferencesKey("ad_natural_watch")
    val AD_RANDOM_SKIP = booleanPreferencesKey("ad_random_skip")
    val AD_AUTO_REST = booleanPreferencesKey("ad_auto_rest")
    val AD_HOURLY_CAP_ENABLED = booleanPreferencesKey("ad_hourly_cap_enabled")
    val AD_MAX_LIKES_PER_HOUR = intPreferencesKey("ad_max_likes_per_hour")
    val POWER_LEVEL_PERCENT = intPreferencesKey("power_level_percent")
    val FAST_DETECTION_BOOST = booleanPreferencesKey("fast_detection_boost")
    val REMEMBERED_VIDEOS = stringSetPreferencesKey("remembered_liked_videos")
    val APP_OPEN_COUNT = intPreferencesKey("app_open_count")
    val LAST_DONATION_POPUP_MS = longPreferencesKey("last_donation_popup_ms")
  }

  val settingsFlow: Flow<PersistedSettings> =
    context.aEasyBotDataStore.data.map { prefs ->
      PersistedSettings(
        likesCount = prefs[Keys.LIKES_COUNT] ?: 0,
        alreadyLikedSkippedCount = prefs[Keys.SKIPPED_ALREADY_LIKED] ?: 0,
        scrollsCount = prefs[Keys.SCROLLS_COUNT] ?: 0,
        failedVerifyCount = prefs[Keys.FAILED_VERIFY_COUNT] ?: 0,
        likeTargetLimit = prefs[Keys.LIKE_TARGET_LIMIT] ?: 0,
        likeButtonXRatio = (prefs[Keys.LIKE_X_RATIO] ?: AFreeLikeEngine.DEFAULT_LIKE_X_RATIO).coerceIn(0.75f, 0.96f),
        likeButtonYRatio = (prefs[Keys.LIKE_Y_RATIO] ?: AFreeLikeEngine.DEFAULT_LIKE_Y_RATIO).coerceIn(0.20f, 0.80f),
        autoDetectHeartPosition = prefs[Keys.AUTO_DETECT_HEART] ?: true,
        autoRefreshOnStuck = prefs[Keys.AUTO_REFRESH_ON_STUCK] ?: true,
        antiDuplicateEnabled = prefs[Keys.ANTI_DUPLICATE_ENABLED] ?: true,
        showOverlayWhenIdle = prefs[Keys.SHOW_OVERLAY_WHEN_IDLE] ?: true,
        ocrEnabled =
          if (AutomationConfig.isOcrSupportedOnDevice()) (prefs[Keys.OCR_ENABLED] ?: true)
          else false,
        humanModeEnabled = prefs[Keys.HUMAN_MODE_ENABLED] ?: true,
        antiDetectionConfig =
          AntiDetectionConfig(
            enabled = prefs[Keys.AD_ENABLED] ?: (prefs[Keys.HUMAN_MODE_ENABLED] ?: true),
            level =
              runCatching {
                AntiDetectionLevel.valueOf(prefs[Keys.AD_LEVEL] ?: AntiDetectionLevel.BALANCED.name)
              }.getOrDefault(AntiDetectionLevel.BALANCED),
            organicGestures = prefs[Keys.AD_ORGANIC_GESTURES] ?: true,
            naturalWatchTime = prefs[Keys.AD_NATURAL_WATCH] ?: true,
            randomSkipEnabled = prefs[Keys.AD_RANDOM_SKIP] ?: false,
            autoRestBreaks = prefs[Keys.AD_AUTO_REST] ?: true,
            hourlyLikeCapEnabled = prefs[Keys.AD_HOURLY_CAP_ENABLED] ?: true,
            maxLikesPerHour =
              (prefs[Keys.AD_MAX_LIKES_PER_HOUR] ?: 200)
                .coerceIn(AntiDetectionEngine.MIN_HOURLY_CAP, AntiDetectionEngine.MAX_HOURLY_CAP),
          ),
        powerLevelPercent =
          (prefs[Keys.POWER_LEVEL_PERCENT] ?: PerformanceEngine.DEFAULT_POWER_PERCENT)
            .coerceIn(PerformanceEngine.MIN_POWER_PERCENT, PerformanceEngine.MAX_POWER_PERCENT),
        fastDetectionBoost = prefs[Keys.FAST_DETECTION_BOOST] ?: false,
        rememberedVideos = prefs[Keys.REMEMBERED_VIDEOS] ?: emptySet(),
        appOpenCount = prefs[Keys.APP_OPEN_COUNT] ?: 0,
        lastDonationPopupAtMs = prefs[Keys.LAST_DONATION_POPUP_MS] ?: 0L,
      )
    }

  suspend fun saveStats(
    likesCount: Int,
    alreadyLikedSkippedCount: Int,
    scrollsCount: Int,
    failedVerifyCount: Int,
  ) {
    context.aEasyBotDataStore.edit { prefs ->
      prefs[Keys.LIKES_COUNT] = likesCount
      prefs[Keys.SKIPPED_ALREADY_LIKED] = alreadyLikedSkippedCount
      prefs[Keys.SCROLLS_COUNT] = scrollsCount
      prefs[Keys.FAILED_VERIFY_COUNT] = failedVerifyCount
    }
  }

  suspend fun saveRememberedVideos(videos: Set<String>) {
    context.aEasyBotDataStore.edit { prefs ->
      prefs[Keys.REMEMBERED_VIDEOS] = videos.toList().takeLast(300).toSet()
    }
  }

  suspend fun savePreferences(
    likeTargetLimit: Int,
    likeButtonXRatio: Float,
    likeButtonYRatio: Float,
    autoDetectHeartPosition: Boolean,
    autoRefreshOnStuck: Boolean,
    antiDuplicateEnabled: Boolean,
    showOverlayWhenIdle: Boolean,
    ocrEnabled: Boolean,
    humanModeEnabled: Boolean,
    antiDetectionConfig: AntiDetectionConfig,
    powerLevelPercent: Int,
    fastDetectionBoost: Boolean,
  ) {
    context.aEasyBotDataStore.edit { prefs ->
      prefs[Keys.LIKE_TARGET_LIMIT] = likeTargetLimit.coerceAtLeast(0)
      prefs[Keys.LIKE_X_RATIO] = likeButtonXRatio.coerceIn(0.75f, 0.96f)
      prefs[Keys.LIKE_Y_RATIO] = likeButtonYRatio.coerceIn(0.20f, 0.80f)
      prefs[Keys.AUTO_DETECT_HEART] = autoDetectHeartPosition
      prefs[Keys.AUTO_REFRESH_ON_STUCK] = autoRefreshOnStuck
      prefs[Keys.ANTI_DUPLICATE_ENABLED] = antiDuplicateEnabled
      prefs[Keys.SHOW_OVERLAY_WHEN_IDLE] = showOverlayWhenIdle
      prefs[Keys.OCR_ENABLED] = ocrEnabled
      prefs[Keys.HUMAN_MODE_ENABLED] = humanModeEnabled
      prefs[Keys.AD_ENABLED] = antiDetectionConfig.enabled
      prefs[Keys.AD_LEVEL] = antiDetectionConfig.level.name
      prefs[Keys.AD_ORGANIC_GESTURES] = antiDetectionConfig.organicGestures
      prefs[Keys.AD_NATURAL_WATCH] = antiDetectionConfig.naturalWatchTime
      prefs[Keys.AD_RANDOM_SKIP] = antiDetectionConfig.randomSkipEnabled
      prefs[Keys.AD_AUTO_REST] = antiDetectionConfig.autoRestBreaks
      prefs[Keys.AD_HOURLY_CAP_ENABLED] = antiDetectionConfig.hourlyLikeCapEnabled
      prefs[Keys.AD_MAX_LIKES_PER_HOUR] =
        antiDetectionConfig.maxLikesPerHour.coerceIn(AntiDetectionEngine.MIN_HOURLY_CAP, AntiDetectionEngine.MAX_HOURLY_CAP)
      prefs[Keys.POWER_LEVEL_PERCENT] =
        powerLevelPercent.coerceIn(PerformanceEngine.MIN_POWER_PERCENT, PerformanceEngine.MAX_POWER_PERCENT)
      prefs[Keys.FAST_DETECTION_BOOST] = fastDetectionBoost
    }
  }

  suspend fun incrementAppOpenCount(nextCount: Int) {
    context.aEasyBotDataStore.edit { prefs ->
      prefs[Keys.APP_OPEN_COUNT] = nextCount
    }
  }

  suspend fun saveLastDonationPopupAt(timestampMs: Long) {
    context.aEasyBotDataStore.edit { prefs ->
      prefs[Keys.LAST_DONATION_POPUP_MS] = timestampMs
    }
  }

  suspend fun resetStats() {
    context.aEasyBotDataStore.edit { prefs ->
      prefs[Keys.LIKES_COUNT] = 0
      prefs[Keys.SKIPPED_ALREADY_LIKED] = 0
      prefs[Keys.SCROLLS_COUNT] = 0
      prefs[Keys.FAILED_VERIFY_COUNT] = 0
    }
  }

  suspend fun clearRememberedVideos() {
    context.aEasyBotDataStore.edit { prefs ->
      prefs[Keys.REMEMBERED_VIDEOS] = emptySet()
    }
  }
}
