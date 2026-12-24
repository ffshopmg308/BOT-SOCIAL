package com.example

import com.example.afree.AFreeBotEngine
import com.example.afree.AFreeMode
import com.example.afree.AFreeScreenType
import com.example.afree.LikeColorState
import com.example.afree.PlayButtonDetection
import com.example.afree.SimpleNode
import com.example.afree.StrictLikeDecision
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
  fun `decideStrictLikeAction enforces zero unlike and exactly one recovery relike`() {
    // ORANGE_LIKED -> ALWAYS skip (NEVER unlike!)
    assertEquals(
      StrictLikeDecision.SKIP_ALREADY_LIKED,
      AFreeBotEngine.decideStrictLikeAction(LikeColorState.ORANGE_LIKED, tapsPerformed = 0, sawOrangeBefore = false),
    )
    assertEquals(
      StrictLikeDecision.SKIP_ALREADY_LIKED,
      AFreeBotEngine.decideStrictLikeAction(LikeColorState.ORANGE_LIKED, tapsPerformed = 1, sawOrangeBefore = true),
    )
    // UNKNOWN -> NEVER tap!
    assertEquals(
      StrictLikeDecision.WAIT_OR_SKIP_UNKNOWN,
      AFreeBotEngine.decideStrictLikeAction(LikeColorState.UNKNOWN, tapsPerformed = 0, sawOrangeBefore = false),
    )
    assertEquals(
      StrictLikeDecision.WAIT_OR_SKIP_UNKNOWN,
      AFreeBotEngine.decideStrictLikeAction(LikeColorState.UNKNOWN, tapsPerformed = 1, sawOrangeBefore = false),
    )
    // NOT_LIKED before any tap -> single tap
    assertEquals(
      StrictLikeDecision.TAP_LIKE,
      AFreeBotEngine.decideStrictLikeAction(LikeColorState.NOT_LIKED, tapsPerformed = 0, sawOrangeBefore = false),
    )
    // NOT_LIKED after tap (or accidental unlike bounce back!) -> exactly ONE recovery relike
    assertEquals(
      StrictLikeDecision.RECOVERY_RELIKE_ONCE,
      AFreeBotEngine.decideStrictLikeAction(LikeColorState.NOT_LIKED, tapsPerformed = 1, sawOrangeBefore = true),
    )
    assertEquals(
      StrictLikeDecision.RECOVERY_RELIKE_ONCE,
      AFreeBotEngine.decideStrictLikeAction(LikeColorState.NOT_LIKED, tapsPerformed = 1, sawOrangeBefore = false),
    )
    // After max recovery attempts -> abort safely (never loop tapping!)
    assertEquals(
      StrictLikeDecision.ABORT_MAX_ATTEMPTS,
      AFreeBotEngine.decideStrictLikeAction(LikeColorState.NOT_LIKED, tapsPerformed = 2, sawOrangeBefore = true),
    )
  }

  @Test
  fun `effectiveVerify timings enforce safe anti-unlike floors even in 0 ms mode`() {
    assertTrue(AFreeBotEngine.effectiveVerifyWindowMs(0L) >= AFreeBotEngine.MIN_SAFE_VERIFY_WINDOW_MS)
    assertTrue(AFreeBotEngine.effectiveVerifyWindowMs(120L) >= AFreeBotEngine.MIN_SAFE_VERIFY_WINDOW_MS)
    assertEquals(900L, AFreeBotEngine.effectiveVerifyWindowMs(900L))
    assertTrue(AFreeBotEngine.effectiveVerifyPollMs(0L) >= 25L)
    assertTrue(AFreeBotEngine.effectiveInitialVerifyDelayMs(0L) >= 35L)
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

    // Real-device regression: Accessibility omits comment prompt & X button while showing "30 mentions J'aime"
    val sparseDetailNodes = listOf(
      node(text = "user_42b25a27b5daa24db7c4", left = 40, top = 120, right = 600, bottom = 180),
      node(text = "30 mentions J'aime • 0 commentaires", left = 40, top = 1210, right = 700, bottom = 1260),
    )
    assertEquals(
      AFreeScreenType.VIDEO_DETAIL,
      AFreeBotEngine.classifyScreen(sparseDetailNodes, 1080, 2340, pixelTab = null, pixelVideoDetail = true),
    )
    // Extra Play bands (e.g. white card) merge top-to-bottom with visual bands
    val extraCards = AFreeBotEngine.findVideoCards(
      nodes = emptyList(),
      visualThumbnails = listOf(VisualThumbnailBand(left = 40, top = 400, right = 1040, bottom = 680)),
      screenW = 1080,
      screenH = 2340,
      scaleX = 1f,
      scaleY = 1f,
      playButtons = listOf(PlayButtonDetection(found = true, centerX = 535, centerY = 540)),
      extraPlayBands = listOf(
        VisualThumbnailBand(left = 40, top = 165, right = 1040, bottom = 360) to
          PlayButtonDetection(found = true, centerX = 535, centerY = 262, whiteGlyphPixels = 16, darkCircleRatio = 0.72f),
      ),
    )
    assertEquals(2, extraCards.size)
    assertTrue(extraCards[0].playDetected)
    assertTrue(extraCards[0].isFullyVisible)
    assertEquals(262f, extraCards[0].tapY, 1f)
    assertEquals(540f, extraCards[1].tapY, 1f)
  }

  @Test
  fun `findVideoCards pairs visual thumbnails top-to-bottom and targets detected Play button`() {
    val scaleX = 0.5f
    val scaleY = 0.5f
    val screenW = 1080
    val screenH = 2400
    val visualBands = listOf(
      VisualThumbnailBand(left = 20, top = 96, right = 520, bottom = 384),
      VisualThumbnailBand(left = 20, top = 480, right = 520, bottom = 768),
      VisualThumbnailBand(left = 20, top = 876, right = 520, bottom = 1020),
    )
    val playButtons = listOf(
      PlayButtonDetection(found = true, centerX = 267, centerY = 238, whiteGlyphPixels = 20, darkCircleRatio = 0.85f),
      PlayButtonDetection(found = false, centerX = 270, centerY = 624),
      PlayButtonDetection(found = false, centerX = 270, centerY = 948),
    )
    val nodes = listOf(
      node(text = "Vidéo sans titre", left = 180, top = 790, right = 700, bottom = 840),
      node(text = "Rabibs • 3 mentions J'aime • 0 commentaires", left = 180, top = 845, right = 950, bottom = 900),
    )

    val cards = AFreeBotEngine.findVideoCards(nodes, visualBands, screenW, screenH, scaleX, scaleY, playButtons)
    assertEquals(3, cards.size)

    // Card 1: Play button recognized -> taps exact Play coordinates (267/0.5, 238/0.5)
    assertEquals("rabibs|vidéo sans titre", cards[0].baseKey)
    assertTrue(cards[0].playDetected)
    assertEquals(534f, cards[0].tapX, 1f)
    assertEquals(476f, cards[0].tapY, 1f)
    assertTrue(cards[0].isFullyVisible)

    // Card 2: below Card 1, fallback to thumbnail center
    assertFalse(cards[1].playDetected)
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
      right = 920,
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
      VisualThumbnailBand(left = 40, top = 1100, right = 1040, bottom = 1412),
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
