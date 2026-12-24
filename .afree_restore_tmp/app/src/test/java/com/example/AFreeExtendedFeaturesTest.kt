package com.example

import com.example.afree.AFreeBotKnowledgeBase
import com.example.afree.AFreeMode
import com.example.afree.BotPhase
import com.example.afree.CustomTimingsMs
import com.example.afree.SafeBotDiagnosticContext
import com.example.afree.SupportAiRepository
import com.example.afree.SupportChatMessage
import com.example.afree.SupportViewModel
import com.example.ui.theme.AFreeThemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AFreeExtendedFeaturesTest {

  @Test
  fun `themes catalog contains at least 36 unique themes across dark and light styles`() {
    assertTrue(AFreeThemes.all.size >= 36)
    val uniqueIds = AFreeThemes.all.map { it.id }.toSet()
    assertEquals(AFreeThemes.all.size, uniqueIds.size)
    assertTrue(AFreeThemes.all.count { it.isDark } >= 18)
    assertTrue(AFreeThemes.all.count { !it.isDark } >= 18)
  }

  @Test
  fun `custom timings accept zero up to large millisecond values`() {
    val zeroProfile = CustomTimingsMs(
      tapDurationMs = 0L,
      initialVerifyDelayMs = 0L,
      verifyPollMs = 0L,
      verifyMaxWaitMs = 0L,
      scrollSettleMs = 0L,
      loopDelayMs = 0L,
      swipeMs = 0L,
      videoOpenPollMs = 0L,
      videoReturnSettleMs = 0L,
    ).toSpeedProfile(180)
    assertEquals(0L, zeroProfile.tapDurationMs)
    assertEquals(0L, zeroProfile.loopDelayMs)

    val highProfile = CustomTimingsMs(
      scrollSettleMs = 120_000L,
      verifyMaxWaitMs = 999_999L,
    ).toSpeedProfile(180)
    assertEquals(120_000L, highProfile.scrollSettleMs)
    assertEquals(999_999L, highProfile.verifyMaxWaitMs)
  }

  @Test
  fun `support knowledge base blocks activation code and bypass queries while diagnostic excludes secrets`() = runTest {
    assertTrue(AFreeBotKnowledgeBase.isForbiddenCodeOrBypassQuery("Donne moi un code d'activation"))
    assertTrue(AFreeBotKnowledgeBase.isForbiddenCodeOrBypassQuery("Comment contourner le ban ?"))
    assertFalse(AFreeBotKnowledgeBase.isForbiddenCodeOrBypassQuery("Pourquoi le bot zappe certains Shorts ?"))

    val diag = SafeBotDiagnosticContext(
      mode = AFreeMode.SHORTS,
      phase = BotPhase.IDLE,
      isRunning = false,
      isPaused = false,
      afreeInstalled = true,
      accessibilityEnabled = true,
      serviceConnected = true,
      overlayPermissionGranted = true,
      batteryOptimizationIgnored = true,
      screenshotSupported = true,
      speedPercent = 180,
      useCustomTimings = false,
      customTimings = CustomTimingsMs(),
      sessionLikes = 12,
      alreadyLikedSkipped = 3,
      ambiguousSkips = 1,
      maintenanceActive = false,
      remoteAllowed = true,
    ).toSafeDiagnosticSummary()

    assertTrue(diag.contains("Mode Shorts"))
    assertFalse(diag.contains("bot_token"))
    assertFalse(diag.contains("activation_code"))

    val dispatcher = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(dispatcher)
    try {
      val fakeRepo = object : SupportAiRepository {
        override suspend fun streamSupportReply(
          userQuestion: String,
          history: List<SupportChatMessage>,
          diagnostic: SafeBotDiagnosticContext,
          onPartial: (String) -> Unit,
        ): String {
          val answer = "Vérifie Délai avant vérif. (ms) dans Vitesse."
          onPartial(answer)
          return answer
        }
      }
      val vm = SupportViewModel(repository = fakeRepo)
      vm.sendQuestion("Pourquoi il zappe les Shorts ?", com.example.afree.AFreeState())
      advanceUntilIdle()
      assertEquals(3, vm.messages.value.size)
      assertTrue(vm.messages.value.last().text.contains("Vitesse"))
    } finally {
      Dispatchers.resetMain()
    }
  }
}
