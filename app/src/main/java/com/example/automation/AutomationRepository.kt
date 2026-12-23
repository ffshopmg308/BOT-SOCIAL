package com.example.automation

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.prTurboDataStore: DataStore<Preferences> by preferencesDataStore(name = "prturbo_prefs")

data class PersistedSettings(
  val siteMode: SiteMode = SiteMode.PR_SOCIAL_ONLY,
  val speedPercent: Int = PrTurboSpeedEngine.DEFAULT_SPEED_PERCENT,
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
  }

  val settingsFlow: Flow<PersistedSettings> =
    context.prTurboDataStore.data.map { prefs ->
      PersistedSettings(
        siteMode = runCatching {
          SiteMode.valueOf(prefs[Keys.SITE_MODE] ?: SiteMode.PR_SOCIAL_ONLY.name)
        }.getOrDefault(SiteMode.PR_SOCIAL_ONLY),
        speedPercent = (prefs[Keys.SPEED_PERCENT] ?: PrTurboSpeedEngine.DEFAULT_SPEED_PERCENT)
          .coerceIn(PrTurboSpeedEngine.MIN_SPEED_PERCENT, PrTurboSpeedEngine.MAX_SPEED_PERCENT),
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
      )
    }

  suspend fun savePreferences(s: PersistedSettings) {
    context.prTurboDataStore.edit { prefs ->
      prefs[Keys.SITE_MODE] = s.siteMode.name
      prefs[Keys.SPEED_PERCENT] = s.speedPercent.coerceIn(PrTurboSpeedEngine.MIN_SPEED_PERCENT, PrTurboSpeedEngine.MAX_SPEED_PERCENT)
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
