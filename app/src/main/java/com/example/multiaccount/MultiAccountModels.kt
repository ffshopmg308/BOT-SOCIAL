package com.example.multiaccount

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/**
 * Distinct browser identity & isolated storage namespace per Multi-Account slot.
 * Ensures N1 (Chrome), N2 (Brave), N3 (Firefox), and N4 (Edge) never share profile names,
 * cookies, WebStorage, HTTP headers, or JavaScript browser fingerprints with each other or Solo.
 */
enum class BrowserIdentityProfile(
  val slotIndex: Int,
  val displayName: String,
  val shortTag: String,
  val profileName: String,
  val processSuffix: String,
  val navigatorVendor: String,
  val navigatorPlatform: String,
  val sendGpcPrivacyHeaders: Boolean,
  val isGeckoIdentity: Boolean,
  val isEdgeIdentity: Boolean,
) {
  CHROME_N1(
    slotIndex = 1,
    displayName = "Chrome Mobile",
    shortTag = "Chrome",
    profileName = "prturbo_chrome_n1",
    processSuffix = "slot_n1",
    navigatorVendor = "Google Inc.",
    navigatorPlatform = "Linux armv8l",
    sendGpcPrivacyHeaders = false,
    isGeckoIdentity = false,
    isEdgeIdentity = false,
  ),
  BRAVE_N2(
    slotIndex = 2,
    displayName = "Brave Mobile",
    shortTag = "Brave",
    profileName = "prturbo_brave_n2",
    processSuffix = "slot_n2",
    navigatorVendor = "Google Inc.",
    navigatorPlatform = "Linux armv8l",
    sendGpcPrivacyHeaders = true,
    isGeckoIdentity = false,
    isEdgeIdentity = false,
  ),
  FIREFOX_N3(
    slotIndex = 3,
    displayName = "Firefox Mobile",
    shortTag = "Firefox",
    profileName = "prturbo_firefox_n3",
    processSuffix = "slot_n3",
    navigatorVendor = "",
    navigatorPlatform = "Linux aarch64",
    sendGpcPrivacyHeaders = true,
    isGeckoIdentity = true,
    isEdgeIdentity = false,
  ),
  EDGE_N4(
    slotIndex = 4,
    displayName = "Edge Mobile",
    shortTag = "Edge",
    profileName = "prturbo_edge_n4",
    processSuffix = "slot_n4",
    navigatorVendor = "Google Inc.",
    navigatorPlatform = "Linux armv8l",
    sendGpcPrivacyHeaders = false,
    isGeckoIdentity = false,
    isEdgeIdentity = true,
  );

  val processNameLabel: String
    get() = ":$processSuffix"

  companion object {
    fun forSlot(slotIndex: Int): BrowserIdentityProfile = when (slotIndex.coerceIn(1, 4)) {
      1 -> CHROME_N1
      2 -> BRAVE_N2
      3 -> FIREFOX_N3
      else -> EDGE_N4
    }
  }
}

enum class SlotRunStatus(val label: String) {
  NOT_CONFIGURED("NON CONFIGURÉ"),
  READY("PRÊT"),
  RUNNING("EN COURS"),
  PAUSED("EN PAUSE"),
  COOLING_DOWN("PAUSE PR"),
  ALERT("ALERTE"),
  STOPPED("ARRÊTÉ"),
}

data class MyTasksSnapshot(
  val inProgressCount: Int = 0,
  val verifyingCount: Int = 0,
  val rejectedCount: Int = 0,
  val paidCount: Int = 0,
  val totalListedTasks: Int = 0,
  val todayEarningsText: String = "",
  val todayEarningsUsd: Double = 0.0,
  val todayVerifiedTasks: Int = 0,
  val last30DaysEarningsText: String = "",
  val last30DaysEarningsUsd: Double = 0.0,
  val last30DaysVerifiedTasks: Int = 0,
  val lifetimeEarningsText: String = "",
  val lifetimeEarningsUsd: Double = 0.0,
  val lifetimeVerifiedTasks: Int = 0,
  val lastCheckedAtMs: Long = 0L,
) {
  val hasData: Boolean
    get() = lastCheckedAtMs > 0L

  val formattedSummary: String
    get() = buildString {
      if (lifetimeEarningsText.isNotBlank()) append("Total $lifetimeEarningsText")
      if (verifyingCount > 0 || paidCount > 0 || rejectedCount > 0) {
        if (isNotEmpty()) append(" • ")
        append("Vérif $verifyingCount • Payée $paidCount • Rejet $rejectedCount")
      }
    }
}

data class DeviceCapabilityProfile(
  val totalRamMb: Long = 4096L,
  val recommendedMaxSlots: Int = 3,
  val supportsProcessWebViewIsolation: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
  val tierLabel: String = "Standard",
) {
  companion object {
    fun detect(context: Context): DeviceCapabilityProfile {
      val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      val memInfo = ActivityManager.MemoryInfo()
      val totalMb = if (am != null) {
        am.getMemoryInfo(memInfo)
        (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1024L)
      } else {
        4096L
      }
      val recommended = when {
        totalMb >= 7500L -> 4
        totalMb >= 5200L -> 3
        totalMb >= 3200L -> 2
        else -> 1
      }
      val tier = when (recommended) {
        4 -> "Haute perf."
        3 -> "Équilibré"
        2 -> "Économie RAM"
        else -> "RAM limitée"
      }
      return DeviceCapabilityProfile(
        totalRamMb = totalMb,
        recommendedMaxSlots = recommended,
        supportsProcessWebViewIsolation = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
        tierLabel = tier,
      )
    }
  }
}

data class BrowserSlotState(
  val slotIndex: Int,
  val prConnected: Boolean = false,
  val igConnected: Boolean = false,
  val prAccountHint: String = "",
  val igAccountHint: String = "",
  val prCookiePresent: Boolean = false,
  val igCookiePresent: Boolean = false,
  val isolationModeLabel: String = BrowserIdentityProfile.forSlot(slotIndex).displayName,
  val browserIdentityLabel: String = BrowserIdentityProfile.forSlot(slotIndex).displayName,
  val browserBrandTag: String = BrowserIdentityProfile.forSlot(slotIndex).shortTag,
  val isolationVerified: Boolean = true,
  val cookieFingerprintHash: String = "",
  val duplicateWarning: String? = null,
  val status: SlotRunStatus = SlotRunStatus.NOT_CONFIGURED,
  val phaseLabel: String = "Session isolée",
  val telemetry: String = "Connecte PR.SOCIAL et Instagram",
  val followsDone: Int = 0,
  val likesDone: Int = 0,
  val skippedCount: Int = 0,
  val errorsCount: Int = 0,
  val cycleNumber: Int = 1,
  val tasksInCycle: Int = 0,
  val cooldownRemainingSec: Int = 0,
  val liveBalanceUsd: Double = -1.0,
  val myTasksSnapshot: MyTasksSnapshot = MyTasksSnapshot(),
  val alertMessage: String? = null,
  val lastUpdatedMs: Long = 0L,
) {
  val title: String
    get() = "Navigateur $slotIndex ($browserBrandTag)"

  val badgeTag: String
    get() = "N$slotIndex"

  val isReady: Boolean
    get() = prConnected && igConnected

  val isActiveInBackground: Boolean
    get() = status == SlotRunStatus.RUNNING || status == SlotRunStatus.COOLING_DOWN

  val formattedCooldown: String
    get() {
      val s = cooldownRemainingSec.coerceAtLeast(0)
      return String.format("%02d:%02d", s / 60, s % 60)
    }
}

data class MultiAccountHubState(
  val slots: List<BrowserSlotState> = (1..MAX_SLOTS).map { BrowserSlotState(slotIndex = it) },
  val selectedSlotIndex: Int = 1,
  val deviceProfile: DeviceCapabilityProfile = DeviceCapabilityProfile(),
  val backgroundHudEnabled: Boolean = true,
) {
  val readySlotsCount: Int
    get() = slots.count { it.isReady }

  val runningSlotsCount: Int
    get() = slots.count { it.status == SlotRunStatus.RUNNING || it.status == SlotRunStatus.COOLING_DOWN }

  val pausedSlotsCount: Int
    get() = slots.count { it.status == SlotRunStatus.PAUSED }

  val isAnySlotRunning: Boolean
    get() = runningSlotsCount > 0 || pausedSlotsCount > 0

  val totalFollows: Int
    get() = slots.sumOf { it.followsDone }

  val totalLikes: Int
    get() = slots.sumOf { it.likesDone }

  val totalSkipped: Int
    get() = slots.sumOf { it.skippedCount }

  val totalErrors: Int
    get() = slots.sumOf { it.errorsCount }

  companion object {
    const val MAX_SLOTS = 4
  }
}
