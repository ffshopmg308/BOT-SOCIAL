package com.example

import android.content.Context
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.example.automation.AutomationState
import com.example.automation.HudExpandLevel
import com.example.automation.HudPresentationModel
import com.example.automation.LogCategory
import com.example.automation.LogLevel
import com.example.multiaccount.BrowserSlotState
import com.example.multiaccount.MultiAccountHubState
import com.example.multiaccount.SlotAutomationEngine
import com.example.multiaccount.SlotIsolationManager
import com.example.multiaccount.SlotRunStatus
import com.example.multiaccount.SlotWebExecutor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiAccountIsolationAndHudTest {

  private class FakeSlotWebExecutor : SlotWebExecutor {
    var prLoads = mutableListOf<String>()
    var igLoads = mutableListOf<String>()
    var cleared = false
    var prFrontCount = 0
    var igFrontCount = 0

    override fun loadPrUrl(url: String) { prLoads += url }
    override fun loadIgUrl(url: String) { igLoads += url }
    override fun hardReloadIgUrl(url: String) { igLoads += "HARD:$url" }
    override fun reloadPr() {}
    override fun evaluatePrJs(script: String) {}
    override fun evaluateIgJs(script: String) {}
    override fun clearSlotCookies() { cleared = true }
    override fun bringPrToFront() { prFrontCount++ }
    override fun bringIgToFront() { igFrontCount++ }
  }

  @Test
  fun profileNamesAreStrictlyDistinctAndNeverUseSoloDefault() {
    val names = (1..4).map { SlotIsolationManager.profileNameForSlot(it) }
    assertEquals(4, names.distinct().size)
    assertEquals(
      listOf("prturbo_chrome_n1", "prturbo_brave_n2", "prturbo_firefox_n3", "prturbo_edge_n4"),
      names,
    )
    names.forEach { name ->
      assertNotEquals("Default", name)
      assertTrue(name.startsWith("prturbo_"))
    }
  }

  @Test
  fun strictLoginParsersRejectFalsePositivesAndExtractCleanHandles() {
    // Reject login/signup URLs even if JS passed 1
    assertFalse(SlotIsolationManager.parseStrictPrLoginResult("1|@fake", "https://pr.social/login").first)
    assertFalse(SlotIsolationManager.parseStrictPrLoginResult("1|@fake", "https://pr.social/signin").first)
    assertFalse(SlotIsolationManager.parseStrictPrLoginResult("0|", "https://pr.social/").first)

    // Accept genuine authenticated tasks page
    val prOk = SlotIsolationManager.parseStrictPrLoginResult("1|@pr_compte1", "https://pr.social/tasks")
    assertTrue(prOk.first)
    assertEquals("@pr_compte1", prOk.second)

    // IG requires actual sessionid cookie + non-auth URL + non-reserved handle
    assertFalse(SlotIsolationManager.parseStrictIgLoginResult("user_ig1", "https://www.instagram.com/", false).first)
    assertFalse(SlotIsolationManager.parseStrictIgLoginResult("user_ig1", "https://www.instagram.com/accounts/login/", true).first)
    val igReserved = SlotIsolationManager.parseStrictIgLoginResult("explore", "https://www.instagram.com/", true)
    assertTrue(igReserved.first)
    assertEquals("", igReserved.second)

    val igOk = SlotIsolationManager.parseStrictIgLoginResult("user_ig1", "https://www.instagram.com/", true)
    assertTrue(igOk.first)
    assertEquals("@user_ig1", igOk.second)
  }

  @Test
  fun duplicateAccountCollisionDetectorFlagsSharedHandlesAcrossSlotsAndSolo() {
    val distinctSlots = listOf(
      BrowserSlotState(slotIndex = 1, prConnected = true, igConnected = true, prAccountHint = "@pr1", igAccountHint = "@ig1"),
      BrowserSlotState(slotIndex = 2, prConnected = true, igConnected = true, prAccountHint = "@pr2", igAccountHint = "@ig2"),
    )
    assertTrue(SlotIsolationManager.detectAccountCollisions(distinctSlots).isEmpty())

    val duplicateSlots = listOf(
      BrowserSlotState(slotIndex = 1, prConnected = true, igConnected = true, prAccountHint = "@pr1", igAccountHint = "@shared_ig"),
      BrowserSlotState(slotIndex = 2, prConnected = true, igConnected = true, prAccountHint = "@pr2", igAccountHint = "@shared_ig"),
      BrowserSlotState(slotIndex = 3, prConnected = true, igConnected = true, prAccountHint = "@solo_pr", igAccountHint = "@ig3"),
    )
    val collisions = SlotIsolationManager.detectAccountCollisions(duplicateSlots, soloPrHint = "@solo_pr")
    assertTrue(collisions[1]?.contains("N2") == true)
    assertTrue(collisions[2]?.contains("N1") == true)
    assertTrue(collisions[3]?.contains("Solo") == true)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun concurrentSlotsN1AndN2RunIndependentlyAndWipeCleanly() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val bundles1 = mutableListOf<Bundle>()
    val bundles2 = mutableListOf<Bundle>()
    val exec1 = FakeSlotWebExecutor()
    val exec2 = FakeSlotWebExecutor()

    var nowMs = 1_000_000L
    val dispatcher = StandardTestDispatcher()
    val engineScope = TestScope(dispatcher)
    val e1 = SlotAutomationEngine(1, ctx, engineScope, exec1, onDirectStatePush = { _, b -> bundles1 += b }, onDirectLog = { _, _, _, _, _ -> }, clockMs = { nowMs })
    val e2 = SlotAutomationEngine(2, ctx, engineScope, exec2, onDirectStatePush = { _, b -> bundles2 += b }, onDirectLog = { _, _, _, _, _ -> }, clockMs = { nowMs })

    try {
      e1.start()
      e2.start()
      engineScope.runCurrent()

      // Feed separate IG tasks to N1 and N2 simultaneously
      e1.onPrDomEventJson(JSONObject().apply {
        put("event", "ig_task_found")
        put("taskUrl", "https://www.instagram.com/alpha_target/")
        put("actionType", "FOLLOW")
        put("handle", "@alpha_target")
        put("balanceUsd", 0.250)
      }.toString())
      e2.onPrDomEventJson(JSONObject().apply {
        put("event", "ig_task_found")
        put("taskUrl", "https://www.instagram.com/beta_target/")
        put("actionType", "FOLLOW")
        put("handle", "@beta_target")
        put("balanceUsd", 0.750)
      }.toString())

      assertTrue(exec1.igLoads.any { it.contains("alpha_target") })
      assertTrue(exec2.igLoads.any { it.contains("beta_target") })
      assertTrue(exec1.igFrontCount >= 1)
      assertTrue(exec2.igFrontCount >= 1)

      // Complete IG click + double-verification dwell only on N1 and N2 independently
      nowMs += 1_800L
      e1.onIgDomEventJson(JSONObject().put("event", "ig_clicked").put("url", "https://www.instagram.com/alpha_target/").toString())
      e2.onIgDomEventJson(JSONObject().put("event", "ig_clicked").put("url", "https://www.instagram.com/beta_target/").toString())

      nowMs += 1_600L
      e1.onIgDomEventJson(JSONObject().put("event", "ig_already_done").put("url", "https://www.instagram.com/alpha_target/").toString())
      e2.onIgDomEventJson(JSONObject().put("event", "ig_already_done").put("url", "https://www.instagram.com/beta_target/").toString())
      nowMs += 600L
      e1.onIgDomEventJson(JSONObject().put("event", "ig_already_done").put("url", "https://www.instagram.com/alpha_target/").toString())
      e2.onIgDomEventJson(JSONObject().put("event", "ig_already_done").put("url", "https://www.instagram.com/beta_target/").toString())
      engineScope.runCurrent()

      assertEquals(1, e1.currentFollows())
      assertEquals(1, e2.currentFollows())

      // Wipe N1 and verify N2 keeps running untouched
      e1.clearSession()
      assertTrue(exec1.cleared)
      assertFalse(exec2.cleared)
      assertEquals(0, e1.currentFollows())
      assertEquals(1, e2.currentFollows())
    } finally {
      e1.stop("Cleanup")
      e2.stop("Cleanup")
    }
  }

  @Test
  fun multiBotHudSupportsTwoLevelExpansionAndAccuratePerBotDetails() {
    // 2-step expansion cycle in Multi-Mode: COLLAPSED -> GLOBAL_SIMPLE -> PER_BOT_DETAILS -> COLLAPSED
    val level1 = HudPresentationModel.nextLevel(HudExpandLevel.COLLAPSED, isMultiMode = true)
    assertEquals(HudExpandLevel.GLOBAL_SIMPLE, level1)
    val level2 = HudPresentationModel.nextLevel(level1, isMultiMode = true)
    assertEquals(HudExpandLevel.PER_BOT_DETAILS, level2)
    val backToCollapsed = HudPresentationModel.nextLevel(level2, isMultiMode = true)
    assertEquals(HudExpandLevel.COLLAPSED, backToCollapsed)

    val multiState = MultiAccountHubState(
      slots = listOf(
        BrowserSlotState(
          slotIndex = 1,
          prConnected = true,
          igConnected = true,
          prAccountHint = "@pr_un",
          igAccountHint = "@ig_un",
          status = SlotRunStatus.RUNNING,
          phaseLabel = "Action IG",
          telemetry = "Suivre @cible1",
          followsDone = 12,
          likesDone = 3,
          skippedCount = 2,
          errorsCount = 1,
          liveBalanceUsd = 0.420,
        ),
        BrowserSlotState(
          slotIndex = 2,
          prConnected = true,
          igConnected = true,
          prAccountHint = "@pr_deux",
          igAccountHint = "@ig_deux",
          status = SlotRunStatus.COOLING_DOWN,
          cooldownRemainingSec = 95,
          phaseLabel = "Pause PR",
          telemetry = "Reprise dans 01:35",
          followsDone = 8,
          likesDone = 4,
          skippedCount = 1,
          errorsCount = 0,
          liveBalanceUsd = 0.310,
        ),
        BrowserSlotState(slotIndex = 3),
        BrowserSlotState(slotIndex = 4),
      ),
    )

    val hud = HudPresentationModel.from(AutomationState(isRunning = false), multiState)
    assertTrue(hud.isMultiMode)
    assertEquals(20, hud.totalFollows)
    assertEquals(7, hud.totalLikes)
    assertEquals(3, hud.totalSkipped)
    assertEquals(1, hud.totalErrors)
    assertEquals(2, hud.botDetails.size)

    val n1 = hud.botDetails[0]
    assertEquals("PR: @pr_un • IG: @ig_un", n1.accountsLine)
    assertTrue(n1.countersLine.contains("AB 12"))
    assertEquals("$0.420", n1.balanceText)

    val n2 = hud.botDetails[1]
    assertEquals("PAUSE 01:35", n2.statusText)
    assertTrue(n2.phaseTelemetryLine.contains("Pause PR"))
  }
}
