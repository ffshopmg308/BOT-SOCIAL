package com.example.automation

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.CustomizationSettings
import com.example.ui.theme.DisplayStyle
import com.example.ui.theme.PrTurboThemes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.prTurboDataStore: DataStore<Preferences> by preferencesDataStore(name = "prturbo_prefs")

data class PersistedSettings(
  val siteMode: SiteMode = SiteMode.PR_SOCIAL_ONLY,
  val speedPercent: Int = PrTurboSpeedEngine.DEFAULT_SPEED_PERCENT,
  val fastRecognitionEnabled: Boolean = true,
  val useCustomTimingsMs: Boolean = false,
  val customTimingsMs: CustomTimingsMs = CustomTimingsMs(),
  val customization: CustomizationSettings = CustomizationSettings(),
  val humanJitterEnabled: Boolean = true,
  val autoSwitchOnNoTasks: Boolean = true,
  val skipComments: Boolean = true,
  val followOnlyMode: Boolean = true,
  val directTurboVerify: Boolean = true,
  val keepScreenOn: Boolean = true,
  val cycleBreakEnabled: Boolean = true,
  val cycleMaxTasks: Int = PrTurboSpeedEngine.DEFAULT_CYCLE_MAX_TASKS,
  val cycleBreakMinutes: Int = PrTurboSpeedEngine.DEFAULT_CYCLE_BREAK_MINUTES,
  val preVerifyDelaySec: Int = PrTurboSpeedEngine.DEFAULT_PRE_VERIFY_DELAY_SEC,
  val reverifyDelaySec: Int = PrTurboSpeedEngine.DEFAULT_REVERIFY_DELAY_SEC,
  val igTimeoutSec: Int = PrTurboSpeedEngine.DEFAULT_IG_TIMEOUT_SEC,
  val strictStayOnIg: Boolean = true,
  val visualColorCheckEnabled: Boolean = true,
  val dataSaverEnabled: Boolean = true,
  val useEmbeddedInstagram: Boolean = true,
  val preferIgLite: Boolean = true,
  val maxTasksPerHour: Int = PrTurboSpeedEngine.DEFAULT_HOURLY_CAP,
  val showOverlayWhenIdle: Boolean = true,
  val hideOverlayInsideApp: Boolean = true,
  val followsDone: Int = 0,
  val likesDone: Int = 0,
  val alreadyDoneSkipped: Int = 0,
  val nonIgBlockedCount: Int = 0,
  val errorsCount: Int = 0,
  val appOpenCount: Int = 0,
  val lastDonationPopupAtMs: Long = 0L,
  val liveBalanceUsd: Double = -1.0,
  val verifiedRewardsUsd: Double = 0.0,
  val debugLoggingEnabled: Boolean = true,
)

class AutomationRepository(private val context: Context) {

  private object Keys {
    val SITE_MODE = stringPreferencesKey("site_mode")
    val SPEED_PERCENT = intPreferencesKey("speed_percent")
    val HUMAN_JITTER = booleanPreferencesKey("human_jitter_enabled")
    val AUTO_SWITCH_NO_TASKS = booleanPreferencesKey("auto_switch_no_tasks")
    val SKIP_COMMENTS = booleanPreferencesKey("skip_comments")
    val FOLLOW_ONLY_MODE = booleanPreferencesKey("follow_only_mode")
    val DIRECT_TURBO_VERIFY = booleanPreferencesKey("direct_turbo_verify")
    val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    val CYCLE_BREAK_ENABLED = booleanPreferencesKey("cycle_break_enabled")
    val CYCLE_MAX_TASKS = intPreferencesKey("cycle_max_tasks")
    val CYCLE_BREAK_MINUTES = intPreferencesKey("cycle_break_minutes")
    val PRE_VERIFY_DELAY_SEC = intPreferencesKey("pre_verify_delay_sec")
    val REVERIFY_DELAY_SEC = intPreferencesKey("reverify_delay_sec")
    val IG_TIMEOUT_SEC = intPreferencesKey("ig_timeout_sec")
    val STRICT_STAY_ON_IG = booleanPreferencesKey("strict_stay_on_ig")
    val VISUAL_COLOR_CHECK = booleanPreferencesKey("visual_color_check")
    val DATA_SAVER_ENABLED = booleanPreferencesKey("data_saver_enabled")
    val USE_EMBEDDED_IG = booleanPreferencesKey("use_embedded_instagram")
    val PREFER_IG_LITE = booleanPreferencesKey("prefer_ig_lite")
    val MAX_TASKS_PER_HOUR = intPreferencesKey("max_tasks_per_hour")
    val SHOW_OVERLAY = booleanPreferencesKey("show_overlay_when_idle")
    val HIDE_OVERLAY_INSIDE_APP = booleanPreferencesKey("hide_overlay_inside_app")
    val FOLLOWS_DONE = intPreferencesKey("follows_done")
    val LIKES_DONE = intPreferencesKey("likes_done")
    val SKIPPED_DONE = intPreferencesKey("already_done_skipped")
    val NON_IG_BLOCKED = intPreferencesKey("non_ig_blocked")
    val ERRORS_COUNT = intPreferencesKey("errors_count")
    val APP_OPEN_COUNT = intPreferencesKey("app_open_count")
    val LAST_DONATION_MS = longPreferencesKey("last_donation_popup_ms")
    val LIVE_BALANCE_USD = doublePreferencesKey("live_balance_usd")
    val VERIFIED_REWARDS_USD = doublePreferencesKey("verified_rewards_usd")
    val FAST_RECOGNITION = booleanPreferencesKey("fast_recognition_enabled")
    val USE_CUSTOM_MS = booleanPreferencesKey("use_custom_timings_ms")
    val MS_DOM_SCAN = longPreferencesKey("ms_dom_scan")
    val MS_DOM_CLICK = longPreferencesKey("ms_dom_click")
    val MS_IG_LOAD = longPreferencesKey("ms_ig_load")
    val MS_IG_POLL = longPreferencesKey("ms_ig_poll")
    val MS_IG_VERIFY = longPreferencesKey("ms_ig_verify")
    val MS_IG_TIMEOUT = longPreferencesKey("ms_ig_timeout")
    val MS_RETURN_DELAY = longPreferencesKey("ms_return_delay")
    val MS_PRE_VERIFY = longPreferencesKey("ms_pre_verify")
    val MS_REVERIFY = longPreferencesKey("ms_reverify")
    val MS_CYCLE_BREAK = longPreferencesKey("ms_cycle_break")
    val MS_HOURLY_COOLDOWN = longPreferencesKey("ms_hourly_cooldown")
    val MS_FOLLOW_DWELL = longPreferencesKey("ms_follow_dwell")
    val MS_FOLLOW_GAP = longPreferencesKey("ms_follow_gap")
    val THEME_ID = stringPreferencesKey("theme_id")
    val DISPLAY_STYLE = stringPreferencesKey("display_style")
    val FONT_SCALE = floatPreferencesKey("font_scale")
    val AVATAR_EMOJI = stringPreferencesKey("avatar_emoji")
    val PROFILE_BIO = stringPreferencesKey("profile_bio")
    val DEBUG_LOGGING_ENABLED = booleanPreferencesKey("debug_logging_enabled")
  }

  val settingsFlow: Flow<PersistedSettings> =
    context.prTurboDataStore.data.map { prefs ->
      val defMs = CustomTimingsMs()
      PersistedSettings(
        siteMode = runCatching {
          SiteMode.valueOf(prefs[Keys.SITE_MODE] ?: SiteMode.PR_SOCIAL_ONLY.name)
        }.getOrDefault(SiteMode.PR_SOCIAL_ONLY),
        speedPercent = (prefs[Keys.SPEED_PERCENT] ?: PrTurboSpeedEngine.DEFAULT_SPEED_PERCENT)
          .coerceIn(PrTurboSpeedEngine.MIN_SPEED_PERCENT, PrTurboSpeedEngine.MAX_SPEED_PERCENT),
        fastRecognitionEnabled = prefs[Keys.FAST_RECOGNITION] ?: true,
        useCustomTimingsMs = prefs[Keys.USE_CUSTOM_MS] ?: false,
        customTimingsMs = CustomTimingsMs(
          domScanIntervalMs = (prefs[Keys.MS_DOM_SCAN] ?: defMs.domScanIntervalMs).coerceAtLeast(0L),
          domClickDelayMs = (prefs[Keys.MS_DOM_CLICK] ?: defMs.domClickDelayMs).coerceAtLeast(0L),
          igLoadWaitMs = (prefs[Keys.MS_IG_LOAD] ?: defMs.igLoadWaitMs).coerceAtLeast(0L),
          igPollIntervalMs = (prefs[Keys.MS_IG_POLL] ?: defMs.igPollIntervalMs).coerceAtLeast(0L),
          igVerifyDelayMs = (prefs[Keys.MS_IG_VERIFY] ?: defMs.igVerifyDelayMs).coerceAtLeast(0L),
          igTimeoutMs = (prefs[Keys.MS_IG_TIMEOUT] ?: defMs.igTimeoutMs).coerceAtLeast(0L),
          returnToBrowserDelayMs = (prefs[Keys.MS_RETURN_DELAY] ?: defMs.returnToBrowserDelayMs).coerceAtLeast(0L),
          preVerifyDelayMs = (prefs[Keys.MS_PRE_VERIFY] ?: defMs.preVerifyDelayMs).coerceAtLeast(0L),
          reverifyDelayMs = (prefs[Keys.MS_REVERIFY] ?: defMs.reverifyDelayMs).coerceAtLeast(0L),
          cycleBreakDurationMs = (prefs[Keys.MS_CYCLE_BREAK] ?: defMs.cycleBreakDurationMs).coerceAtLeast(0L),
          hourlyCapCooldownMs = (prefs[Keys.MS_HOURLY_COOLDOWN] ?: defMs.hourlyCapCooldownMs).coerceAtLeast(0L),
          followStickyDwellMs = (prefs[Keys.MS_FOLLOW_DWELL] ?: defMs.followStickyDwellMs).coerceAtLeast(0L),
          followConfirmGapMs = (prefs[Keys.MS_FOLLOW_GAP] ?: defMs.followConfirmGapMs).coerceAtLeast(0L),
        ),
        customization = CustomizationSettings(
          themeId = prefs[Keys.THEME_ID] ?: PrTurboThemes.DEFAULT_ID,
          displayStyle = DisplayStyle.fromId(prefs[Keys.DISPLAY_STYLE]),
          fontScale = (prefs[Keys.FONT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.25f),
          avatarEmoji = prefs[Keys.AVATAR_EMOJI]?.takeIf { it.isNotBlank() } ?: "⚡",
          bio = prefs[Keys.PROFILE_BIO].orEmpty().take(160),
        ),
        humanJitterEnabled = prefs[Keys.HUMAN_JITTER] ?: true,
        autoSwitchOnNoTasks = prefs[Keys.AUTO_SWITCH_NO_TASKS] ?: true,
        skipComments = prefs[Keys.SKIP_COMMENTS] ?: true,
        followOnlyMode = prefs[Keys.FOLLOW_ONLY_MODE] ?: true,
        directTurboVerify = prefs[Keys.DIRECT_TURBO_VERIFY] ?: true,
        keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
        cycleBreakEnabled = prefs[Keys.CYCLE_BREAK_ENABLED] ?: true,
        cycleMaxTasks = (prefs[Keys.CYCLE_MAX_TASKS] ?: PrTurboSpeedEngine.DEFAULT_CYCLE_MAX_TASKS)
          .coerceIn(PrTurboSpeedEngine.MIN_CYCLE_MAX_TASKS, PrTurboSpeedEngine.MAX_CYCLE_MAX_TASKS),
        cycleBreakMinutes = (prefs[Keys.CYCLE_BREAK_MINUTES] ?: PrTurboSpeedEngine.DEFAULT_CYCLE_BREAK_MINUTES)
          .coerceIn(PrTurboSpeedEngine.MIN_CYCLE_BREAK_MINUTES, PrTurboSpeedEngine.MAX_CYCLE_BREAK_MINUTES),
        preVerifyDelaySec = (prefs[Keys.PRE_VERIFY_DELAY_SEC] ?: PrTurboSpeedEngine.DEFAULT_PRE_VERIFY_DELAY_SEC)
          .coerceIn(PrTurboSpeedEngine.MIN_PRE_VERIFY_DELAY_SEC, PrTurboSpeedEngine.MAX_PRE_VERIFY_DELAY_SEC),
        reverifyDelaySec = (prefs[Keys.REVERIFY_DELAY_SEC] ?: PrTurboSpeedEngine.DEFAULT_REVERIFY_DELAY_SEC)
          .coerceIn(PrTurboSpeedEngine.MIN_REVERIFY_DELAY_SEC, PrTurboSpeedEngine.MAX_REVERIFY_DELAY_SEC),
        igTimeoutSec = (prefs[Keys.IG_TIMEOUT_SEC] ?: PrTurboSpeedEngine.DEFAULT_IG_TIMEOUT_SEC)
          .coerceIn(PrTurboSpeedEngine.MIN_IG_TIMEOUT_SEC, PrTurboSpeedEngine.MAX_IG_TIMEOUT_SEC),
        strictStayOnIg = prefs[Keys.STRICT_STAY_ON_IG] ?: true,
        visualColorCheckEnabled = prefs[Keys.VISUAL_COLOR_CHECK] ?: true,
        dataSaverEnabled = prefs[Keys.DATA_SAVER_ENABLED] ?: true,
        useEmbeddedInstagram = prefs[Keys.USE_EMBEDDED_IG] ?: true,
        preferIgLite = prefs[Keys.PREFER_IG_LITE] ?: true,
        maxTasksPerHour = (prefs[Keys.MAX_TASKS_PER_HOUR] ?: PrTurboSpeedEngine.DEFAULT_HOURLY_CAP)
          .coerceIn(PrTurboSpeedEngine.MIN_HOURLY_CAP, PrTurboSpeedEngine.MAX_HOURLY_CAP),
        showOverlayWhenIdle = prefs[Keys.SHOW_OVERLAY] ?: true,
        hideOverlayInsideApp = prefs[Keys.HIDE_OVERLAY_INSIDE_APP] ?: true,
        followsDone = prefs[Keys.FOLLOWS_DONE] ?: 0,
        likesDone = prefs[Keys.LIKES_DONE] ?: 0,
        alreadyDoneSkipped = prefs[Keys.SKIPPED_DONE] ?: 0,
        nonIgBlockedCount = prefs[Keys.NON_IG_BLOCKED] ?: 0,
        errorsCount = prefs[Keys.ERRORS_COUNT] ?: 0,
        appOpenCount = prefs[Keys.APP_OPEN_COUNT] ?: 0,
        lastDonationPopupAtMs = prefs[Keys.LAST_DONATION_MS] ?: 0L,
        liveBalanceUsd = prefs[Keys.LIVE_BALANCE_USD] ?: -1.0,
        verifiedRewardsUsd = prefs[Keys.VERIFIED_REWARDS_USD] ?: 0.0,
        debugLoggingEnabled = prefs[Keys.DEBUG_LOGGING_ENABLED] ?: true,
      )
    }

  suspend fun savePreferences(s: PersistedSettings) {
    context.prTurboDataStore.edit { prefs ->
      prefs[Keys.SITE_MODE] = s.siteMode.name
      prefs[Keys.SPEED_PERCENT] = s.speedPercent.coerceIn(PrTurboSpeedEngine.MIN_SPEED_PERCENT, PrTurboSpeedEngine.MAX_SPEED_PERCENT)
      prefs[Keys.FAST_RECOGNITION] = s.fastRecognitionEnabled
      prefs[Keys.USE_CUSTOM_MS] = s.useCustomTimingsMs
      prefs[Keys.MS_DOM_SCAN] = s.customTimingsMs.domScanIntervalMs.coerceAtLeast(0L)
      prefs[Keys.MS_DOM_CLICK] = s.customTimingsMs.domClickDelayMs.coerceAtLeast(0L)
      prefs[Keys.MS_IG_LOAD] = s.customTimingsMs.igLoadWaitMs.coerceAtLeast(0L)
      prefs[Keys.MS_IG_POLL] = s.customTimingsMs.igPollIntervalMs.coerceAtLeast(0L)
      prefs[Keys.MS_IG_VERIFY] = s.customTimingsMs.igVerifyDelayMs.coerceAtLeast(0L)
      prefs[Keys.MS_IG_TIMEOUT] = s.customTimingsMs.igTimeoutMs.coerceAtLeast(0L)
      prefs[Keys.MS_RETURN_DELAY] = s.customTimingsMs.returnToBrowserDelayMs.coerceAtLeast(0L)
      prefs[Keys.MS_PRE_VERIFY] = s.customTimingsMs.preVerifyDelayMs.coerceAtLeast(0L)
      prefs[Keys.MS_REVERIFY] = s.customTimingsMs.reverifyDelayMs.coerceAtLeast(0L)
      prefs[Keys.MS_CYCLE_BREAK] = s.customTimingsMs.cycleBreakDurationMs.coerceAtLeast(0L)
      prefs[Keys.MS_HOURLY_COOLDOWN] = s.customTimingsMs.hourlyCapCooldownMs.coerceAtLeast(0L)
      prefs[Keys.MS_FOLLOW_DWELL] = s.customTimingsMs.followStickyDwellMs.coerceAtLeast(0L)
      prefs[Keys.MS_FOLLOW_GAP] = s.customTimingsMs.followConfirmGapMs.coerceAtLeast(0L)
      prefs[Keys.THEME_ID] = s.customization.themeId
      prefs[Keys.DISPLAY_STYLE] = s.customization.displayStyle.id
      prefs[Keys.FONT_SCALE] = s.customization.fontScale.coerceIn(0.85f, 1.25f)
      prefs[Keys.AVATAR_EMOJI] = s.customization.avatarEmoji.ifBlank { "⚡" }
      prefs[Keys.PROFILE_BIO] = s.customization.bio.take(160)
      prefs[Keys.HUMAN_JITTER] = s.humanJitterEnabled
      prefs[Keys.AUTO_SWITCH_NO_TASKS] = s.autoSwitchOnNoTasks
      prefs[Keys.SKIP_COMMENTS] = s.skipComments
      prefs[Keys.FOLLOW_ONLY_MODE] = s.followOnlyMode
      prefs[Keys.DIRECT_TURBO_VERIFY] = s.directTurboVerify
      prefs[Keys.KEEP_SCREEN_ON] = s.keepScreenOn
      prefs[Keys.CYCLE_BREAK_ENABLED] = s.cycleBreakEnabled
      prefs[Keys.CYCLE_MAX_TASKS] = s.cycleMaxTasks.coerceIn(PrTurboSpeedEngine.MIN_CYCLE_MAX_TASKS, PrTurboSpeedEngine.MAX_CYCLE_MAX_TASKS)
      prefs[Keys.CYCLE_BREAK_MINUTES] = s.cycleBreakMinutes.coerceIn(PrTurboSpeedEngine.MIN_CYCLE_BREAK_MINUTES, PrTurboSpeedEngine.MAX_CYCLE_BREAK_MINUTES)
      prefs[Keys.PRE_VERIFY_DELAY_SEC] = s.preVerifyDelaySec.coerceIn(PrTurboSpeedEngine.MIN_PRE_VERIFY_DELAY_SEC, PrTurboSpeedEngine.MAX_PRE_VERIFY_DELAY_SEC)
      prefs[Keys.REVERIFY_DELAY_SEC] = s.reverifyDelaySec.coerceIn(PrTurboSpeedEngine.MIN_REVERIFY_DELAY_SEC, PrTurboSpeedEngine.MAX_REVERIFY_DELAY_SEC)
      prefs[Keys.IG_TIMEOUT_SEC] = s.igTimeoutSec.coerceIn(PrTurboSpeedEngine.MIN_IG_TIMEOUT_SEC, PrTurboSpeedEngine.MAX_IG_TIMEOUT_SEC)
      prefs[Keys.STRICT_STAY_ON_IG] = s.strictStayOnIg
      prefs[Keys.VISUAL_COLOR_CHECK] = s.visualColorCheckEnabled
      prefs[Keys.DATA_SAVER_ENABLED] = s.dataSaverEnabled
      prefs[Keys.USE_EMBEDDED_IG] = s.useEmbeddedInstagram
      prefs[Keys.PREFER_IG_LITE] = s.preferIgLite
      prefs[Keys.MAX_TASKS_PER_HOUR] = s.maxTasksPerHour.coerceIn(PrTurboSpeedEngine.MIN_HOURLY_CAP, PrTurboSpeedEngine.MAX_HOURLY_CAP)
      prefs[Keys.SHOW_OVERLAY] = s.showOverlayWhenIdle
      prefs[Keys.HIDE_OVERLAY_INSIDE_APP] = s.hideOverlayInsideApp
      prefs[Keys.DEBUG_LOGGING_ENABLED] = s.debugLoggingEnabled
    }
  }

  suspend fun saveStats(
    follows: Int,
    likes: Int,
    skipped: Int,
    nonIgBlocked: Int,
    errors: Int,
  ) {
    context.prTurboDataStore.edit { prefs ->
      prefs[Keys.FOLLOWS_DONE] = follows
      prefs[Keys.LIKES_DONE] = likes
      prefs[Keys.SKIPPED_DONE] = skipped
      prefs[Keys.NON_IG_BLOCKED] = nonIgBlocked
      prefs[Keys.ERRORS_COUNT] = errors
    }
  }

  suspend fun resetStats() {
    saveStats(0, 0, 0, 0, 0)
  }

  suspend fun incrementAppOpenCount(nextCount: Int) {
    context.prTurboDataStore.edit { prefs -> prefs[Keys.APP_OPEN_COUNT] = nextCount }
  }

  suspend fun saveLastDonationPopupAt(timestampMs: Long) {
    context.prTurboDataStore.edit { prefs -> prefs[Keys.LAST_DONATION_MS] = timestampMs }
  }

  suspend fun saveLiveBalanceUsd(balanceUsd: Double) {
    context.prTurboDataStore.edit { prefs -> prefs[Keys.LIVE_BALANCE_USD] = balanceUsd }
  }

  suspend fun saveVerifiedRewardsUsd(totalUsd: Double) {
    context.prTurboDataStore.edit { prefs -> prefs[Keys.VERIFIED_REWARDS_USD] = totalUsd }
  }
}
