package com.example

import com.example.afree.AFreeBotEngine
import com.example.afree.AFreeCalibration
import com.example.afree.AFreeMode
import com.example.afree.AFreeScreenType
import com.example.afree.SimpleNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AFreeBotEngineTest {

  private fun node(
    text: String = "",
    desc: String = "",
    left: Int = 0,
    top: Int = 0,
    right: Int = 100,
    bottom: Int = 50,
    clickable: Boolean = false,
    scrollable: Boolean = false,
    viewId: String = "",
  ) = SimpleNode(
    text = text,
    contentDesc = desc,
    className = "android.view.View",
    left = left,
    top = top,
    right = right,
    bottom = bottom,
    isClickable = clickable,
    isScrollable = scrollable,
    viewId = viewId,
  )

  @Test
  fun `isAfreePackage accepts AFree and rejects A-Free-Bot itself`() {
    assertTrue(AFreeBotEngine.isAfreePackage("com.arround.afree"))
    assertFalse(AFreeBotEngine.isAfreePackage("com.aistudio.afreebot.k8n3px"))
    assertFalse(AFreeBotEngine.isAfreePackage(null))
    assertFalse(AFreeBotEngine.isAfreePackage("com.android.systemui"))
  }

  @Test
  fun `classifyScreen detects VIDEO_DETAIL, SHORTS_FEED, and VIDEO_LIST`() {
    val detailNodes = listOf(
      node(text = "Rabibs", left = 40, top = 80, right = 300, bottom = 140),
      node(text = "4 mentions J'aime • 0 commentaires", left = 40, top = 1150, right = 700, bottom = 1210),
      node(text = "Ajouter un commentaire public", left = 80, top = 1520, right = 900, bottom = 1600),
    )
    assertEquals(
      AFreeScreenType.VIDEO_DETAIL,
      AFreeBotEngine.classifyScreen(detailNodes, 1080, 2400, pixelTab = null),
    )

    val tabNodes = listOf(
      node(text = "Shorts", left = 0, top = 2050, right = 360, bottom = 2170, clickable = true),
      node(text = "Vidéos", left = 360, top = 2050, right = 720, bottom = 2170, clickable = true),
    )
    assertEquals(
      AFreeScreenType.SHORTS_FEED,
      AFreeBotEngine.classifyScreen(tabNodes, 1080, 2400, pixelTab = AFreeMode.SHORTS),
    )
    assertEquals(
      AFreeScreenType.VIDEO_LIST,
      AFreeBotEngine.classifyScreen(tabNodes, 1080, 2400, pixelTab = AFreeMode.VIDEOS),
    )
  }

  @Test
  fun `findVideoCards strips dynamic like counts for stable deduplication`() {
    val listBeforeLike = listOf(
      node(text = "Vidéo sans titre", left = 40, top = 840, right = 600, bottom = 900),
      node(text = "Rabibs • 3 mentions J'aime • 0 commentaires", left = 40, top = 920, right = 880, bottom = 980),
    )
    val listAfterLike = listOf(
      node(text = "Vidéo sans titre", left = 40, top = 840, right = 600, bottom = 900),
      node(text = "Rabibs • 4 mentions J'aime • 0 commentaires", left = 40, top = 920, right = 880, bottom = 980),
    )
    val cardBefore = AFreeBotEngine.findVideoCards(listBeforeLike, 1080, 2400).first()
    val cardAfter = AFreeBotEngine.findVideoCards(listAfterLike, 1080, 2400).first()
    assertEquals("rabibs|vidéo sans titre", cardBefore.baseKey)
    assertEquals(cardBefore.baseKey, cardAfter.baseKey)
  }

  @Test
  fun `findShortsHeartTarget, pill bounds, and close button use nodes or calibration fallback`() {
    val cal = AFreeCalibration()
    val heart = AFreeBotEngine.findShortsHeartTarget(emptyList(), 1080, 2400, cal)
    assertFalse(heart.fromNode)
    assertEquals(1080 * cal.shortsHeartXRatio, heart.x, 1f)
    assertEquals(2400 * cal.shortsHeartYRatio, heart.y, 1f)

    val pillNode = node(
      text = "4",
      left = 220,
      top = 1360,
      right = 380,
      bottom = 1480,
      clickable = true,
    )
    val metaNode = node(text = "4 mentions J'aime • 0 commentaires", left = 40, top = 1220, right = 700, bottom = 1280)
    val commentNode = node(text = "Ajouter un commentaire public", left = 80, top = 1520, right = 900, bottom = 1600)
    val pill = AFreeBotEngine.findVideoDetailLikePillBounds(listOf(metaNode, pillNode, commentNode), 1080, 2400, cal)
    assertTrue(pill.fromNode)
    assertEquals(220, pill.left)

    val closeNode = node(text = "×", left = 940, top = 150, right = 1040, bottom = 250, clickable = true)
    val closeBtn = AFreeBotEngine.findVideoDetailCloseButton(listOf(closeNode), 1080, 2400, cal)
    assertTrue(closeBtn.fromNode)
    assertEquals(990f, closeBtn.x, 1f)
  }

  @Test
  fun `findTabCenter resolves Shorts and Videos tabs`() {
    val nodes = listOf(
      node(text = "Shorts", left = 20, top = 2060, right = 320, bottom = 2170, clickable = true),
      node(text = "Vidéos", left = 380, top = 2060, right = 700, bottom = 2170, clickable = true),
    )
    val shorts = AFreeBotEngine.findTabCenter(nodes, AFreeMode.SHORTS, 1080, 2400)
    val videos = AFreeBotEngine.findTabCenter(nodes, AFreeMode.VIDEOS, 1080, 2400)
    assertTrue(shorts.fromNode)
    assertEquals(170f, shorts.x, 1f)
    assertTrue(videos.fromNode)
    assertEquals(540f, videos.x, 1f)
  }
}
