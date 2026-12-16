package com.example

import com.example.automation.AutomationConfig
import com.example.automation.BotZoneFraction
import com.example.automation.MultiBotConfigState
import com.example.automation.MultiBotEngine
import com.example.automation.NodeBounds
import com.example.automation.UiNodeSnapshot
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiBotEngineTest {

  private fun snapshot(
    id: Int,
    text: String? = null,
    desc: String? = null,
    viewId: String? = null,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
  ) =
    UiNodeSnapshot(
      id = id,
      parentId = null,
      viewIdResourceName = viewId,
      className = "android.widget.TextView",
      text = text,
      contentDescription = desc,
      bounds = NodeBounds(left, top, right, bottom),
      isClickable = true,
      isVisibleToUser = true,
      isEnabled = true,
      depth = 2,
    )

  @Test
  fun `BotZoneFraction round trip ratio math preserves zone bounds`() {
    val screenW = 1080
    val screenH = 2400
    val l = 50f / screenW
    val t = 200f / screenH
    val r = 560f / screenW
    val b = 1300f / screenH
    val frac = BotZoneFraction(botIndex = 0, leftRatio = l, topRatio = t, rightRatio = r, bottomRatio = b)

    val restoredL = (frac.leftRatio * screenW).toInt()
    val restoredT = (frac.topRatio * screenH).toInt()
    val restoredR = (frac.rightRatio * screenW).toInt()
    val restoredB = (frac.bottomRatio * screenH).toInt()

    assertTrue(abs(50 - restoredL) <= 2)
    assertTrue(abs(200 - restoredT) <= 2)
    assertTrue(abs(560 - restoredR) <= 2)
    assertTrue(abs(1300 - restoredB) <= 2)
    assertEquals("47% × 45%", frac.formattedPercentSummary())
  }

  @Test
  fun `default zones distribute 2 to 6 bots cleanly without collapsing`() {
    for (count in MultiBotConfigState.MIN_BOTS..MultiBotConfigState.MAX_BOTS) {
      val zones = MultiBotConfigState.buildDefaultZones(count)
      assertEquals(count, zones.size)
      zones.forEachIndexed { idx, zone ->
        assertEquals(idx, zone.botIndex)
        assertTrue(zone.rightRatio - zone.leftRatio >= BotZoneFraction.MIN_WIDTH_RATIO)
        assertTrue(zone.bottomRatio - zone.topRatio >= BotZoneFraction.MIN_HEIGHT_RATIO)
      }
    }
  }

  @Test
  fun `findBestMatchingWindowIndex maps each zone to the overlapping floating browser window`() {
    val candidates =
      listOf(
        NodeBounds(0, 0, 1080, 2400) to "com.google.android.apps.nexuslauncher",
        NodeBounds(0, 120, 530, 1280) to AutomationConfig.BRAVE_PACKAGE,
        NodeBounds(540, 880, 1070, 2040) to AutomationConfig.CHROME_PACKAGE,
      )

    val zone0 = NodeBounds(10, 130, 525, 1260)
    val zone1 = NodeBounds(545, 890, 1065, 2020)
    val emptyZone = NodeBounds(20, 1750, 400, 2250)

    val match0 = MultiBotEngine.findBestMatchingWindowIndex(candidates, zone0)
    val match1 = MultiBotEngine.findBestMatchingWindowIndex(candidates, zone1)

    assertEquals(1, match0)
    assertEquals(2, match1)

    assertNull(MultiBotEngine.findBestMatchingWindowIndex(candidates.drop(1), emptyZone))
  }

  @Test
  fun `filterAndTranslateNodesToBounds excludes outside nodes and translates coordinates into zone frame`() {
    val zoneBounds = NodeBounds(540, 900, 1060, 1980)
    val nodes =
      listOf(
        snapshot(1, text = "pr.social/tasks", viewId = "com.brave.browser:id/url_bar", left = 600, top = 950, right = 980, bottom = 1010),
        snapshot(2, text = "Outside left window", left = 40, top = 300, right = 450, bottom = 380),
        snapshot(3, text = "Back", desc = "Retour", viewId = "com.brave.browser:id/back_button", left = 550, top = 945, right = 605, bottom = 1005),
      )

    val translated = MultiBotEngine.filterAndTranslateNodesToBounds(nodes, zoneBounds)
    assertEquals(2, translated.size)

    val urlLocal = translated.first { it.id == 1 }
    assertEquals(60, urlLocal.bounds.left)
    assertEquals(50, urlLocal.bounds.top)
    assertEquals(440, urlLocal.bounds.right)
    assertEquals(110, urlLocal.bounds.bottom)

    val foundUrlBar = MultiBotEngine.findZoneUrlBarNode(translated, zoneBounds.height)
    val foundBackBtn = MultiBotEngine.findZoneToolbarBackButton(translated, zoneBounds.height)
    assertNotNull(foundUrlBar)
    assertEquals(1, foundUrlBar!!.id)
    assertNotNull(foundBackBtn)
    assertEquals(3, foundBackBtn!!.id)
  }

  @Test
  fun `assignWindowIndicesToZones assigns distinct windows even when zones slightly overlap`() {
    val candidates =
      listOf(
        NodeBounds(0, 0, 1080, 2400) to "com.google.android.apps.nexuslauncher",
        NodeBounds(0, 110, 535, 1340) to AutomationConfig.BRAVE_PACKAGE,
        NodeBounds(525, 110, 1075, 1520) to "com.brave.browsep",
      )
    val zones =
      listOf(
        NodeBounds(10, 120, 560, 1320),
        NodeBounds(500, 120, 1070, 1500),
      )

    val assigned = MultiBotEngine.assignWindowIndicesToZones(candidates, zones)
    assertEquals(2, assigned.size)
    assertEquals(1, assigned[0])
    assertEquals(2, assigned[1])
  }

  @Test
  fun `isBrowserPackage recognizes cloned browsers and excludes Instagram`() {
    assertTrue(AutomationConfig.isBrowserPackage(AutomationConfig.BRAVE_PACKAGE))
    assertTrue(AutomationConfig.isBrowserPackage("com.brave.browsep"))
    assertTrue(AutomationConfig.isBrowserPackage("com.chrome.clone"))
    assertTrue(AutomationConfig.isBrowserPackage("com.opera.browser"))
    assertTrue(!AutomationConfig.isBrowserPackage(AutomationConfig.INSTAGRAM_PACKAGE))
    assertTrue(!AutomationConfig.isBrowserPackage(AutomationConfig.INSTAGRAM_LITE_PACKAGE))
  }

  @Test
  fun `analyzeScreen finds bottom-hugging Commencer button inside cloned browser floating window`() {
    val zoneW = 540
    val zoneH = 1200
    val nodes =
      listOf(
        snapshot(1, text = "pr.social/tasks", viewId = "com.brave.browsep:id/url_bar", left = 80, top = 70, right = 420, bottom = 120),
        snapshot(2, text = "Abonnement sur Instagram", left = 30, top = 340, right = 380, bottom = 390),
        snapshot(3, text = "@btaylorambassador", left = 30, top = 395, right = 320, bottom = 435),
        snapshot(4, text = "Le lien apparaît une fois la tâche commencée.", left = 30, top = 660, right = 500, bottom = 710),
        snapshot(5, text = "Confirmez votre abonnement", left = 30, top = 800, right = 460, bottom = 845),
        snapshot(6, text = "Commencer · $0.0022", left = 20, top = 1105, right = 520, bottom = 1200),
      )

    val decision =
      com.example.automation.NodeCalibrator.analyzeScreen(
        packageName = "com.brave.browsep",
        nodes = nodes,
        screenWidth = zoneW,
        screenHeight = zoneH,
        hasFollowedCurrentTask = false,
        forceBrowserContext = true,
      )

    assertTrue(
      "Expected TapStartTask for bottom-hugging Commencer button, got $decision",
      decision is com.example.automation.ScreenDecision.TapStartTask,
    )
  }

  @Test
  fun `isInstagramBrowserInZone recognizes Ne plus suivre sheet even when URL is truncated`() {
    val zoneH = 1200
    val nodes =
      listOf(
        snapshot(1, text = "tagrɑm.com", viewId = "com.brave.browser:id/url_bar", left = 80, top = 70, right = 420, bottom = 120),
        snapshot(2, text = "modahoud8", left = 180, top = 320, right = 340, bottom = 360),
        snapshot(3, text = "Ne plus suivre", left = 40, top = 700, right = 460, bottom = 755),
      )

    assertTrue(MultiBotEngine.isInstagramBrowserInZone(nodes, zoneH))
  }
}
