package com.example

import com.example.afree.AFreeBotEngine
import com.example.afree.AFreeMode
import com.example.afree.AFreeScreenType
import com.example.afree.SimpleNode
import com.example.afree.VisualThumbnailBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
  fun `classifyScreen detects VIDEO_DETAIL, SHORTS_FEED, VIDEO_LIST, and CHAINES_TAB`() {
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
      AFreeBotEngine.classifyScreen(tabNodes, 1080, 2400, pixelTab = AFreeScreenType.SHORTS_FEED),
    )
    assertEquals(
      AFreeScreenType.VIDEO_LIST,
      AFreeBotEngine.classifyScreen(tabNodes, 1080, 2400, pixelTab = AFreeScreenType.VIDEO_LIST),
    )
    assertEquals(
      AFreeScreenType.CHAINES_TAB,
      AFreeBotEngine.classifyScreen(tabNodes, 1080, 2400, pixelTab = AFreeScreenType.CHAINES_TAB),
    )
  }

  @Test
  fun `findVideoCards pairs visual thumbnails top-to-bottom and taps thumbnails never descriptions`() {
    val scaleX = 0.5f
    val scaleY = 0.5f
    val screenW = 1080
    val screenH = 2400
    val visualBands = listOf(
      VisualThumbnailBand(left = 20, top = 96, right = 520, bottom = 384),   // 192..768 in screen px
      VisualThumbnailBand(left = 20, top = 480, right = 520, bottom = 768),  // 960..1536 in screen px
      VisualThumbnailBand(left = 20, top = 876, right = 520, bottom = 1020), // 1752..2040 partial bottom
    )
    val nodes = listOf(
      node(text = "Vidéo sans titre", left = 180, top = 790, right = 700, bottom = 840),
      node(text = "Rabibs • 3 mentions J'aime • 0 commentaires", left = 180, top = 845, right = 950, bottom = 900),
      // Card 2 has NO accessibility nodes (simulating partial tree) — MUST STILL BE DETECTED!
    )

    val cards = AFreeBotEngine.findVideoCards(nodes, visualBands, screenW, screenH, scaleX, scaleY)
    assertEquals(3, cards.size)

    // Card 1: metadata matched, tap inside thumbnail [192..768], NEVER on description [790..900]
    assertEquals("rabibs|vidéo sans titre", cards[0].baseKey)
    assertEquals(480f, cards[0].tapY, 2f)
    assertTrue(cards[0].tapY < 768f)
    assertTrue(cards[0].isFullyVisible)

    // Card 2: below Card 1, tap inside thumbnail [960..1536] even without nodes!
    assertEquals(1248f, cards[1].tapY, 2f)
    assertTrue(cards[1].isFullyVisible)

    // Card 3: partial bottom card flagged not fully visible until scrolled cleanly into view
    assertFalse(cards[2].isFullyVisible)
  }

  @Test
  fun `findVideoDetailLikePillNode and CloseNode resolve explicit nodes when available`() {
    val wideRowDecoy = node(
      text = "4",
      left = 120,
      top = 1360,
      right = 920, // too wide (> 0.48w), must be ignored!
      bottom = 1480,
      clickable = true,
    )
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
    val pill = AFreeBotEngine.findVideoDetailLikePillNode(listOf(metaNode, wideRowDecoy, pillNode, commentNode), 1080, 2400)
    assertNotNull(pill)
    assertEquals(220, pill!!.left)

    val closeNode = node(text = "×", left = 940, top = 150, right = 1040, bottom = 250, clickable = true)
    val closeBtn = AFreeBotEngine.findVideoDetailCloseNode(listOf(closeNode), 1080, 2400)
    assertNotNull(closeBtn)
    assertEquals(990f, closeBtn!!.x, 1f)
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

  @Test
  fun `computeNextVideoScrollPlan targets detected partial card and bounded bright cards count as full`() {
    val screenW = 1080
    val screenH = 2400
    val visualBands = listOf(
      // Light-wall card bounded mid-screen (height 0.13h, NOT clipped top or bottom -> MUST be full!)
      VisualThumbnailBand(left = 40, top = 1100, right = 1040, bottom = 1412),
      // Partial peeking next card at bottom -> MUST be detected as scroll target!
      VisualThumbnailBand(left = 40, top = 1770, right = 1040, bottom = 2045),
    )
    val cards = AFreeBotEngine.findVideoCards(emptyList(), visualBands, screenW, screenH, 1f, 1f)
    assertEquals(2, cards.size)
    assertTrue(cards[0].isFullyVisible)
    assertFalse(cards[1].isFullyVisible)

    val partialPlan = AFreeBotEngine.computeNextVideoScrollPlan(cards, unvisitedPartial = cards[1], screenH = screenH)
    assertTrue(partialPlan.fromPartialCard)
    assertEquals(1770, partialPlan.detectedNextTopY)
    assertTrue(partialPlan.distancePx > 1000f)

    val fallbackPlan = AFreeBotEngine.computeNextVideoScrollPlan(listOf(cards[0]), unvisitedPartial = null, screenH = screenH)
    assertFalse(fallbackPlan.fromPartialCard)
    assertTrue(fallbackPlan.distancePx in (screenH * 0.24f)..(screenH * 0.56f))
  }
}
