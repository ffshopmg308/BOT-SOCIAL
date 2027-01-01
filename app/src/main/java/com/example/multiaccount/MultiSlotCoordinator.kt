package com.example.multiaccount

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.example.automation.AutomationCoordinator
import com.example.automation.KeepAliveForegroundService
import com.example.automation.LogCategory
import com.example.automation.LogLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/**
 * Main-process coordinator for Espace Multi-Compte (N1..N4 100% isolated browser sessions).
 *
 * Uses AndroidX WebKit `ProfileStore` (`MultiSlotWebViewHost` + `SlotConnectHostActivity`) when
 * `WebViewFeature.MULTI_PROFILE` is supported so each slot owns a strict Chromium profile
 * (`prturbo_slot_1..4`) completely separate from Solo ("Default") and the other slots, with
 * far lower RAM overhead than 4 OS processes. Falls back cleanly to `:slot_n1..:slot_n4`
 * processes on legacy WebView implementations.
 */
object MultiSlotCoordinator {
  private const val PREFS_NAME = "prturbo_multi_account_slots"
  private const val KEY_SLOTS_JSON = "slots_json"
  private const val KEY_SELECTED_SLOT = "selected_slot"

  @Volatile private var appContext: Context? = null
  @Volatile private var initialized = false

  private val _state = MutableStateFlow(MultiAccountHubState())
  val state: StateFlow<MultiAccountHubState> = _state.asStateFlow()

  fun init(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    MultiSlotWebViewHost.init(ctx)
    if (initialized) {
      refreshDeviceProfile(ctx)
      return
    }
    initialized = true
    val profile = DeviceCapabilityProfile.detect(ctx)
    val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val selected = prefs.getInt(KEY_SELECTED_SLOT, 1).coerceIn(1, MultiAccountHubState.MAX_SLOTS)
    val restored = applyCollisionWarnings(
      loadPersistedSlots(prefs.getString(KEY_SLOTS_JSON, null)).map { slot ->
        slot.copy(
          isolationModeLabel = SlotIsolationManager.isolationModeLabel(slot.slotIndex),
          prCookiePresent = slot.prCookiePresent || slot.prConnected,
          igCookiePresent = slot.igCookiePresent || slot.igConnected,
        )
      },
    )
    _state.value = MultiAccountHubState(
      slots = restored,
      selectedSlotIndex = selected,
      deviceProfile = profile,
    )
  }

  fun ensureInitInMainProcess(context: Context) {
    if (!initialized) init(context)
  }

  fun refreshDeviceProfile(context: Context? = appContext) {
    val ctx = context ?: return
    val profile = DeviceCapabilityProfile.detect(ctx)
    _state.update { hub ->
      hub.copy(
        deviceProfile = profile,
        slots = applyCollisionWarnings(
          hub.slots.map { it.copy(isolationModeLabel = SlotIsolationManager.isolationModeLabel(it.slotIndex)) },
        ),
      )
    }
  }

  fun selectSlot(slotIndex: Int) {
    val clamped = slotIndex.coerceIn(1, MultiAccountHubState.MAX_SLOTS)
    _state.update { it.copy(selectedSlotIndex = clamped) }
    appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      ?.edit()
      ?.putInt(KEY_SELECTED_SLOT, clamped)
      ?.apply()
  }

  fun openConnectScreen(context: Context, slotIndex: Int, initialTab: String) {
    val idx = slotIndex.coerceIn(1, MultiAccountHubState.MAX_SLOTS)
    selectSlot(idx)
    val cls = if (!SlotIsolationManager.shouldUseDedicatedProcess(idx)) {
      SlotConnectHostActivity::class.java
    } else {
      when (idx) {
        1 -> SlotConnectActivityN1::class.java
        2 -> SlotConnectActivityN2::class.java
        3 -> SlotConnectActivityN3::class.java
        else -> SlotConnectActivityN4::class.java
      }
    }
    val intent = Intent(context, cls).apply {
      putExtra(BaseSlotConnectActivity.EXTRA_SLOT_INDEX, idx)
      putExtra(BaseSlotConnectActivity.EXTRA_INITIAL_TAB, initialTab)
      if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
  }

  fun startAllReadySlots() {
    val readySlots = _state.value.slots.filter { it.isReady }
    if (readySlots.isEmpty()) {
      AutomationCoordinator.log(
        LogLevel.WARNING,
        "Aucun navigateur prêt (connecte PR.SOCIAL + Instagram sur au moins 1 slot)",
        category = LogCategory.SYSTEM,
      )
      return
    }
    val ctx = appContext ?: return
    readySlots.forEach { slot ->
      if (!SlotIsolationManager.shouldUseDedicatedProcess(slot.slotIndex)) {
        MultiSlotWebViewHost.startSlot(ctx, slot.slotIndex)
      } else {
        sendServiceAction(slot.slotIndex, BaseSlotWorkerService.ACTION_START)
      }
    }
    AutomationCoordinator.log(
      LogLevel.SUCCESS,
      "Lancement Multi-Compte : ${readySlots.size} navigateur(s) 100% isolé(s) (Chrome/Brave/Firefox/Edge)",
      category = LogCategory.SYSTEM,
    )
    syncKeepAliveOverlay()
  }

  fun startOrToggleSlot(slotIndex: Int) {
    val slot = _state.value.slots.firstOrNull { it.slotIndex == slotIndex } ?: return
    if (!slot.isReady) return
    val ctx = appContext ?: return
    if (!SlotIsolationManager.shouldUseDedicatedProcess(slotIndex)) {
      MultiSlotWebViewHost.toggleSlot(ctx, slotIndex)
    } else {
      val action = if (slot.status == SlotRunStatus.RUNNING || slot.status == SlotRunStatus.PAUSED || slot.status == SlotRunStatus.COOLING_DOWN) {
        BaseSlotWorkerService.ACTION_PAUSE_RESUME
      } else {
        BaseSlotWorkerService.ACTION_START
      }
      sendServiceAction(slotIndex, action)
    }
    syncKeepAliveOverlay()
  }

  fun stopSlot(slotIndex: Int) {
    if (!SlotIsolationManager.shouldUseDedicatedProcess(slotIndex)) {
      MultiSlotWebViewHost.stopSlot(slotIndex)
    } else {
      sendServiceAction(slotIndex, BaseSlotWorkerService.ACTION_STOP)
    }
    _state.update { hub ->
      val updated = hub.slots.map { slot ->
        if (slot.slotIndex != slotIndex) slot
        else slot.copy(
          status = if (slot.isReady) SlotRunStatus.READY else SlotRunStatus.NOT_CONFIGURED,
          phaseLabel = "Session isolée",
          telemetry = if (slot.isReady) "Prêt pour lancement background" else "Connecte PR.SOCIAL et Instagram",
          cooldownRemainingSec = 0,
          alertMessage = null,
        )
      }
      hub.copy(slots = applyCollisionWarnings(updated))
    }
    persistSlots()
    syncKeepAliveOverlay()
  }

  fun stopAllSlots() {
    MultiSlotWebViewHost.stopAllSlots()
    (1..MultiAccountHubState.MAX_SLOTS).forEach { idx ->
      if (SlotIsolationManager.shouldUseDedicatedProcess(idx)) {
        sendServiceAction(idx, BaseSlotWorkerService.ACTION_STOP)
      }
    }
    _state.update { hub ->
      val updated = hub.slots.map { slot ->
        slot.copy(
          status = if (slot.isReady) SlotRunStatus.READY else SlotRunStatus.NOT_CONFIGURED,
          phaseLabel = "Session isolée",
          telemetry = if (slot.isReady) "Prêt pour lancement background" else "Connecte PR.SOCIAL et Instagram",
          cooldownRemainingSec = 0,
          alertMessage = null,
        )
      }
      hub.copy(slots = applyCollisionWarnings(updated))
    }
    persistSlots()
    syncKeepAliveOverlay()
  }

  fun pauseAllSlots() {
    _state.value.slots.filter { it.isActiveInBackground }.forEach { slot ->
      if (!SlotIsolationManager.shouldUseDedicatedProcess(slot.slotIndex)) {
        MultiSlotWebViewHost.pauseSlot(slot.slotIndex)
      } else {
        sendServiceAction(slot.slotIndex, BaseSlotWorkerService.ACTION_PAUSE_ONLY)
      }
    }
    syncKeepAliveOverlay()
  }

  fun resumeAllSlots() {
    val ctx = appContext ?: return
    _state.value.slots.filter { it.status == SlotRunStatus.PAUSED }.forEach { slot ->
      if (!SlotIsolationManager.shouldUseDedicatedProcess(slot.slotIndex)) {
        MultiSlotWebViewHost.resumeSlot(ctx, slot.slotIndex)
      } else {
        sendServiceAction(slot.slotIndex, BaseSlotWorkerService.ACTION_RESUME_ONLY)
      }
    }
    syncKeepAliveOverlay()
  }

  fun inspectMyTasks(slotIndex: Int) {
    val ctx = appContext ?: return
    if (!SlotIsolationManager.shouldUseDedicatedProcess(slotIndex)) {
      MultiSlotWebViewHost.inspectMyTasks(ctx, slotIndex)
    } else {
      sendServiceAction(slotIndex, BaseSlotWorkerService.ACTION_INSPECT_MY_TASKS)
    }
  }

  fun clearSlotSession(slotIndex: Int) {
    val ctx = appContext
    if (ctx != null && !SlotIsolationManager.shouldUseDedicatedProcess(slotIndex)) {
      MultiSlotWebViewHost.wipeSlotAndDestroy(ctx, slotIndex)
    } else {
      sendServiceAction(slotIndex, BaseSlotWorkerService.ACTION_CLEAR_SESSION)
      if (ctx != null) {
        SlotIsolationManager.wipeSlotStorageCompletely(ctx, slotIndex)
      }
    }
    _state.update { hub ->
      val updated = hub.slots.map { slot ->
        if (slot.slotIndex != slotIndex) slot
        else BrowserSlotState(
          slotIndex = slotIndex,
          isolationModeLabel = SlotIsolationManager.isolationModeLabel(slotIndex),
          cycleNumber = 1,
        )
      }
      hub.copy(slots = applyCollisionWarnings(updated))
    }
    persistSlots()
    syncKeepAliveOverlay()
  }

  fun applyInProcessSlotUpdate(slotIndex: Int, b: Bundle) {
    applySlotUpdateInternal(slotIndex, b)
  }

  fun applyRemoteSlotUpdate(slotIndex: Int, b: Bundle) {
    applySlotUpdateInternal(slotIndex, b)
  }

  private fun applySlotUpdateInternal(slotIndex: Int, b: Bundle) {
    _state.update { hub ->
      val updated = hub.slots.map { cur ->
        if (cur.slotIndex != slotIndex) cur
        else {
          val prConn = if (b.containsKey("prConnected")) b.getBoolean("prConnected") else cur.prConnected
          val igConn = if (b.containsKey("igConnected")) b.getBoolean("igConnected") else cur.igConnected
          val rawStatus = b.getString("status")?.let { name ->
            runCatching { SlotRunStatus.valueOf(name) }.getOrNull()
          }
          val resolvedStatus = rawStatus ?: when {
            cur.status == SlotRunStatus.RUNNING || cur.status == SlotRunStatus.PAUSED || cur.status == SlotRunStatus.COOLING_DOWN -> cur.status
            prConn && igConn -> SlotRunStatus.READY
            else -> SlotRunStatus.NOT_CONFIGURED
          }
          val myTasks = if (b.getBoolean("hasMyTasks", false)) {
            MyTasksSnapshot(
              inProgressCount = b.getInt("mtInProgress", cur.myTasksSnapshot.inProgressCount),
              verifyingCount = b.getInt("mtVerifying", cur.myTasksSnapshot.verifyingCount),
              rejectedCount = b.getInt("mtRejected", cur.myTasksSnapshot.rejectedCount),
              paidCount = b.getInt("mtPaid", cur.myTasksSnapshot.paidCount),
              totalListedTasks = b.getInt("mtTotalListed", cur.myTasksSnapshot.totalListedTasks),
              todayEarningsText = b.getString("mtToday").orEmpty(),
              todayEarningsUsd = b.getDouble("mtTodayUsd", cur.myTasksSnapshot.todayEarningsUsd),
              todayVerifiedTasks = b.getInt("mtTodayVerified", cur.myTasksSnapshot.todayVerifiedTasks),
              last30DaysEarningsText = b.getString("mt30d").orEmpty(),
              last30DaysEarningsUsd = b.getDouble("mt30dUsd", cur.myTasksSnapshot.last30DaysEarningsUsd),
              last30DaysVerifiedTasks = b.getInt("mt30dVerified", cur.myTasksSnapshot.last30DaysVerifiedTasks),
              lifetimeEarningsText = b.getString("mtLifetime").orEmpty(),
              lifetimeEarningsUsd = b.getDouble("mtLifetimeUsd", cur.myTasksSnapshot.lifetimeEarningsUsd),
              lifetimeVerifiedTasks = b.getInt("mtLifetimeVerified", cur.myTasksSnapshot.lifetimeVerifiedTasks),
              lastCheckedAtMs = b.getLong("mtCheckedAtMs", System.currentTimeMillis()),
            )
          } else {
            cur.myTasksSnapshot
          }
          val identity = SlotIsolationManager.identityForSlot(slotIndex)
          cur.copy(
            prConnected = prConn,
            igConnected = igConn,
            prAccountHint = if (b.containsKey("prAccountHint")) b.getString("prAccountHint").orEmpty() else cur.prAccountHint,
            igAccountHint = if (b.containsKey("igAccountHint")) b.getString("igAccountHint").orEmpty() else cur.igAccountHint,
            prCookiePresent = if (b.containsKey("prCookiePresent")) b.getBoolean("prCookiePresent") else (prConn || cur.prCookiePresent),
            igCookiePresent = if (b.containsKey("igCookiePresent")) b.getBoolean("igCookiePresent") else (igConn || cur.igCookiePresent),
            isolationModeLabel = SlotIsolationManager.isolationModeLabel(slotIndex),
            browserIdentityLabel = b.getString("browserIdentityLabel") ?: identity.displayName,
            browserBrandTag = b.getString("browserBrandTag") ?: identity.shortTag,
            isolationVerified = if (b.containsKey("isolationVerified")) b.getBoolean("isolationVerified") else cur.isolationVerified,
            cookieFingerprintHash = b.getString("cookieFingerprintHash")?.takeIf { it.isNotBlank() } ?: cur.cookieFingerprintHash,
            status = resolvedStatus,
            phaseLabel = b.getString("phaseLabel") ?: cur.phaseLabel,
            telemetry = b.getString("telemetry") ?: cur.telemetry,
            followsDone = if (b.containsKey("followsDone")) b.getInt("followsDone") else cur.followsDone,
            likesDone = if (b.containsKey("likesDone")) b.getInt("likesDone") else cur.likesDone,
            skippedCount = if (b.containsKey("skippedCount")) b.getInt("skippedCount") else cur.skippedCount,
            errorsCount = if (b.containsKey("errorsCount")) b.getInt("errorsCount") else cur.errorsCount,
            cycleNumber = if (b.containsKey("cycleNumber")) b.getInt("cycleNumber") else cur.cycleNumber,
            tasksInCycle = if (b.containsKey("tasksInCycle")) b.getInt("tasksInCycle") else cur.tasksInCycle,
            cooldownRemainingSec = if (b.containsKey("cooldownRemainingSec")) b.getInt("cooldownRemainingSec") else cur.cooldownRemainingSec,
            liveBalanceUsd = if (b.containsKey("liveBalanceUsd")) b.getDouble("liveBalanceUsd") else cur.liveBalanceUsd,
            myTasksSnapshot = myTasks,
            alertMessage = if (b.containsKey("alertMessage")) b.getString("alertMessage") else cur.alertMessage,
            lastUpdatedMs = System.currentTimeMillis(),
          )
        }
      }
      hub.copy(slots = applyCollisionWarnings(updated))
    }
    persistSlots()
    syncKeepAliveOverlay()
  }

  private fun applyCollisionWarnings(slots: List<BrowserSlotState>): List<BrowserSlotState> {
    val warnings = SlotIsolationManager.detectAccountCollisions(slots)
    return slots.map { slot ->
      slot.copy(duplicateWarning = warnings[slot.slotIndex])
    }
  }

  private fun sendServiceAction(slotIndex: Int, action: String) {
    val ctx = appContext ?: return
    val serviceCls = when (slotIndex) {
      1 -> SlotWorkerServiceN1::class.java
      2 -> SlotWorkerServiceN2::class.java
      3 -> SlotWorkerServiceN3::class.java
      else -> SlotWorkerServiceN4::class.java
    }
    val intent = Intent(ctx, serviceCls).apply {
      this.action = action
      putExtra(BaseSlotWorkerService.EXTRA_SLOT_INDEX, slotIndex)
    }
    runCatching {
      if (action == BaseSlotWorkerService.ACTION_STOP) {
        ctx.stopService(intent)
      } else {
        ContextCompat.startForegroundService(ctx, intent)
      }
    }
  }

  private fun syncKeepAliveOverlay() {
    val ctx = appContext ?: return
    KeepAliveForegroundService.syncWithState(ctx, AutomationCoordinator.state.value)
  }

  private fun persistSlots() {
    val ctx = appContext ?: return
    val arr = JSONArray()
    _state.value.slots.forEach { slot ->
      arr.put(
        JSONObject().apply {
          put("slotIndex", slot.slotIndex)
          put("prConnected", slot.prConnected)
          put("igConnected", slot.igConnected)
          put("prAccountHint", slot.prAccountHint)
          put("igAccountHint", slot.igAccountHint)
          put("followsDone", slot.followsDone)
          put("likesDone", slot.likesDone)
          put("skippedCount", slot.skippedCount)
          put("errorsCount", slot.errorsCount)
          put("cycleNumber", slot.cycleNumber)
          put("liveBalanceUsd", slot.liveBalanceUsd)
        },
      )
    }
    ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_SLOTS_JSON, arr.toString())
      .apply()
  }

  private fun loadPersistedSlots(raw: String?): List<BrowserSlotState> {
    val map = mutableMapOf<Int, BrowserSlotState>()
    if (!raw.isNullOrBlank()) {
      runCatching {
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) {
          val o = arr.getJSONObject(i)
          val idx = o.optInt("slotIndex", -1)
          if (idx in 1..MultiAccountHubState.MAX_SLOTS) {
            val pr = o.optBoolean("prConnected", false)
            val ig = o.optBoolean("igConnected", false)
            map[idx] = BrowserSlotState(
              slotIndex = idx,
              prConnected = pr,
              igConnected = ig,
              prAccountHint = o.optString("prAccountHint", ""),
              igAccountHint = o.optString("igAccountHint", ""),
              prCookiePresent = pr,
              igCookiePresent = ig,
              status = if (pr && ig) SlotRunStatus.READY else SlotRunStatus.NOT_CONFIGURED,
              telemetry = if (pr && ig) "Prêt pour lancement background" else "Connecte PR.SOCIAL et Instagram",
              followsDone = o.optInt("followsDone", 0),
              likesDone = o.optInt("likesDone", 0),
              skippedCount = o.optInt("skippedCount", 0),
              errorsCount = o.optInt("errorsCount", 0),
              cycleNumber = o.optInt("cycleNumber", 1).coerceAtLeast(1),
              liveBalanceUsd = o.optDouble("liveBalanceUsd", -1.0),
            )
          }
        }
      }
    }
    return (1..MultiAccountHubState.MAX_SLOTS).map { idx ->
      map[idx] ?: BrowserSlotState(slotIndex = idx)
    }
  }
}
