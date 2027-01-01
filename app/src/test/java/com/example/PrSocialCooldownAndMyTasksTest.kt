package com.example

import com.example.automation.BrowserTaskEngine
import com.example.automation.IgActionType
import com.example.automation.InstagramWebEngine
import com.example.automation.PrSocialMyTasksParser
import com.example.automation.TaskSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrSocialCooldownAndMyTasksTest {

  @Test
  fun parseCooldown_exactScreenshotText_returns20Minutes() {
    val screenText = """
      Tâches
      $0.35
      Instagram
      Aucune tâche en ce moment
      Une pause pour protéger vos comptes
      Les réseaux sociaux restreignent les comptes qui en font trop en une heure.
      Les tâches s'ouvrent par lots, et les suivantes s'ouvrent à la fin du minuteur.
      Abonnements • Instagram
      Limite horaire atteinte: 50.
      20 min
      De nouvelles tâches apparaissent au fil de la journée.
    """.trimIndent()

    assertEquals(20, PrSocialMyTasksParser.parsePrCooldownMinutes(screenText))
  }

  @Test
  fun parseCooldown_hoursAndMinutes_andHhMmSs() {
    val hoursText = "Une pause pour protéger vos comptes. Limite horaire atteinte: 50. Reviens dans 1 h 20 min."
    assertEquals(80, PrSocialMyTasksParser.parsePrCooldownMinutes(hoursText))

    val clockText = "Aucune tâche en ce moment. Prochain lot dans 00:45:00."
    assertEquals(45, PrSocialMyTasksParser.parsePrCooldownMinutes(clockText))
  }

  @Test
  fun parseCooldown_ignoresRelativeTimestampsWithoutCooldownContext() {
    val myTasksRow = """
      Abonnement sur Instagram
      @bodybyloleta • il y a 20 min
      En vérification
      $0.0019
    """.trimIndent()

    assertEquals(0, PrSocialMyTasksParser.parsePrCooldownMinutes(myTasksRow))
  }

  @Test
  fun parseMyTasks_exactScreenshotLayout_extractsAllStatsAndLifetimeEarnings() {
    val rawText = """
      PR Mes tâches
      AUJOURD’HUI
      $0.35
      ✓ 178
      30 DERNIERS JOURS
      $8.44
      ✓ 4,227
      DEPUIS LE DÉBUT
      $8.44
      ✓ 4,227
      0 En cours
      48 En vérification
      43 Rejetée
      4.2K Payée
      Toutes les tâches
      4,334 tâches
      Abonnement sur Instagram @bodybyloleta • il y a 20 min En vérification
    """.trimIndent()

    val snap = PrSocialMyTasksParser.parseFromText(rawText, checkedAtMs = 1_700_000_000_000L)
    assertEquals(0.35, snap.todayEarningsUsd, 0.001)
    assertEquals(178, snap.todayVerifiedTasks)
    assertEquals(8.44, snap.last30DaysEarningsUsd, 0.001)
    assertEquals(4227, snap.last30DaysVerifiedTasks)
    assertEquals(8.44, snap.lifetimeEarningsUsd, 0.001)
    assertEquals("$8.44", snap.lifetimeEarningsText)
    assertEquals(4227, snap.lifetimeVerifiedTasks)
    assertEquals(0, snap.inProgressCount)
    assertEquals(48, snap.verifyingCount)
    assertEquals(43, snap.rejectedCount)
    assertEquals(4200, snap.paidCount)
    assertEquals(4334, snap.totalListedTasks)
  }

  @Test
  fun parseCompactCount_andUsdAmount() {
    assertEquals(4200, PrSocialMyTasksParser.parseCompactCount("4.2K"))
    assertEquals(4227, PrSocialMyTasksParser.parseCompactCount("4,227"))
    assertEquals(1500000, PrSocialMyTasksParser.parseCompactCount("1.5M"))
    assertEquals(8.44, PrSocialMyTasksParser.parseUsdAmount("$8.44"), 0.001)
    assertEquals(1234.56, PrSocialMyTasksParser.parseUsdAmount("$1,234.56"), 0.001)
  }

  @Test
  fun instagramLikeScript_containsAutoScrollForHeart() {
    val script = InstagramWebEngine.buildInstagramActionScript(IgActionType.LIKE)
    assertTrue("Expected ig_scrolling_for_heart event in IG LIKE script", script.contains("ig_scrolling_for_heart"))
    assertTrue("Expected __prIgLikeScrollSteps tracker in IG LIKE script", script.contains("__prIgLikeScrollSteps"))
  }

  @Test
  fun browserTaskEngineDomScript_containsSmartCooldownDetection() {
    val script = BrowserTaskEngine.buildDomActionScript(
      site = TaskSite.PR_SOCIAL,
      phaseName = "PR_SCANNING",
      allowOpenTask = true,
      allowClickVerify = false,
      allowClickNext = false,
    )
    assertTrue("Expected pause pour protéger check", script.contains("pause pour protéger"))
    assertTrue("Expected limite horaire atteinte stripping regex", script.contains("limite\\s+horaire\\s+atteinte"))
  }
}
