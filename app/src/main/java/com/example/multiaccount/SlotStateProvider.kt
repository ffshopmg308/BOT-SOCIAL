package com.example.multiaccount

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.example.automation.AutomationCoordinator
import com.example.automation.LogCategory
import com.example.automation.LogLevel

/**
 * Lightweight main-process IPC bridge allowing isolated `:slot_n1..:slot_n4` processes
 * to report live WebView session status, metrics, cooldowns, and logs back to the main process
 * without DataStore collisions or heavy AIDL overhead.
 */
class SlotStateProvider : ContentProvider() {

  override fun onCreate(): Boolean = true

  override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
    val ctx = context?.applicationContext ?: return null
    MultiSlotCoordinator.ensureInitInMainProcess(ctx)
    return when (method) {
      METHOD_REPORT_STATE -> {
        val slotIndex = extras?.getInt(KEY_SLOT_INDEX, -1) ?: arg?.toIntOrNull() ?: -1
        if (slotIndex in 1..MultiAccountHubState.MAX_SLOTS && extras != null) {
          MultiSlotCoordinator.applyRemoteSlotUpdate(slotIndex, extras)
        }
        Bundle().apply { putBoolean("ok", true) }
      }
      METHOD_GET_CONFIG -> {
        val s = AutomationCoordinator.state.value
        Bundle().apply {
          putInt("speedPercent", s.speedPercent)
          putBoolean("fastRecognitionEnabled", s.fastRecognitionEnabled)
          putBoolean("useCustomTimingsMs", s.useCustomTimingsMs)
          putLong("domScanIntervalMs", s.timings.domScanIntervalMs)
          putLong("domClickDelayMs", s.timings.domClickDelayMs)
          putLong("igLoadWaitMs", s.timings.igLoadWaitMs)
          putLong("igPollIntervalMs", s.timings.igPollIntervalMs)
          putLong("igVerifyDelayMs", s.timings.igVerifyDelayMs)
          putLong("igTimeoutMs", s.timings.igTimeoutMs)
          putLong("returnToBrowserDelayMs", s.timings.returnToBrowserDelayMs)
          putLong("effectivePreVerifyDelayMs", s.effectivePreVerifyDelayMs)
          putLong("effectiveReverifyDelayMs", s.effectiveReverifyDelayMs)
          putLong("effectiveCycleBreakMs", s.effectiveCycleBreakMs)
          putLong("effectiveHourlyCooldownMs", s.effectiveHourlyCooldownMs)
          putLong("effectiveFollowStickyDwellMs", s.effectiveFollowStickyDwellMs)
          putLong("effectiveFollowConfirmGapMs", s.effectiveFollowConfirmGapMs)
          putInt("reverifyDelaySec", s.reverifyDelaySec)
          putInt("jitterPercent", s.timings.jitterPercent)
          putBoolean("skipComments", s.skipComments)
          putBoolean("followOnlyMode", s.followOnlyMode)
          putBoolean("dataSaverEnabled", s.dataSaverEnabled)
          putBoolean("cycleBreakEnabled", s.cycleBreakEnabled)
          putInt("cycleMaxTasks", s.cycleMaxTasks)
          putInt("cycleBreakMinutes", s.cycleBreakMinutes)
          putInt("maxTasksPerHour", s.maxTasksPerHour)
        }
      }
      METHOD_LOG -> {
        val slotIndex = extras?.getInt(KEY_SLOT_INDEX, 1) ?: 1
        val levelName = extras?.getString("level").orEmpty()
        val message = extras?.getString("message").orEmpty()
        val details = extras?.getString("details")
        val catName = extras?.getString("category").orEmpty()
        val level = runCatching { LogLevel.valueOf(levelName) }.getOrDefault(LogLevel.INFO)
        val cat = runCatching { LogCategory.valueOf(catName) }.getOrDefault(LogCategory.WEB)
        if (message.isNotBlank()) {
          AutomationCoordinator.log(level, "[N$slotIndex] $message", details = details, category = cat)
        }
        Bundle().apply { putBoolean("ok", true) }
      }
      else -> null
    }
  }

  override fun query(
    uri: Uri,
    projection: Array<out String>?,
    selection: String?,
    selectionArgs: Array<out String>?,
    sortOrder: String?,
  ): Cursor? = null

  override fun getType(uri: Uri): String? = null
  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

  companion object {
    const val METHOD_REPORT_STATE = "report_slot_state"
    const val METHOD_GET_CONFIG = "get_slot_config"
    const val METHOD_LOG = "log_slot_event"
    const val KEY_SLOT_INDEX = "slotIndex"

    fun authorityUri(context: Context): Uri =
      Uri.parse("content://${context.packageName}.multiaccount.state")

    fun reportState(context: Context, bundle: Bundle) {
      runCatching {
        context.contentResolver.call(authorityUri(context), METHOD_REPORT_STATE, null, bundle)
      }
    }

    fun fetchConfig(context: Context): Bundle? =
      runCatching {
        context.contentResolver.call(authorityUri(context), METHOD_GET_CONFIG, null, null)
      }.getOrNull()

    fun sendLog(context: Context, slotIndex: Int, level: LogLevel, message: String, details: String? = null, category: LogCategory = LogCategory.WEB) {
      runCatching {
        val b = Bundle().apply {
          putInt(KEY_SLOT_INDEX, slotIndex)
          putString("level", level.name)
          putString("message", message)
          putString("details", details)
          putString("category", category.name)
        }
        context.contentResolver.call(authorityUri(context), METHOD_LOG, null, b)
      }
    }
  }
}
