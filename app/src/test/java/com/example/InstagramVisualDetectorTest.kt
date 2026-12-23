package com.example

import com.example.automation.IgActionType
import com.example.automation.InstagramVisualDetector
import com.example.automation.VisualButtonState
import org.junit.Assert.assertEquals
import org.junit.Test

class InstagramVisualDetectorTest {

  private fun solidPixels(w: Int, h: Int, argb: Int): IntArray = IntArray(w * h) { argb }

  @Test
  fun classifiesInstagramBlueFollowButtonAsBlueFollow() {
    val classicBlue = 0xFF0095F6.toInt()
    val res = InstagramVisualDetector.classifyRgbPixels(solidPixels(40, 20, classicBlue), 40, 20, IgActionType.FOLLOW)
    assertEquals(VisualButtonState.BLUE_FOLLOW, res.state)

    val indigoBlue = 0xFF4A5DF9.toInt()
    val res2 = InstagramVisualDetector.classifyRgbPixels(solidPixels(40, 20, indigoBlue), 40, 20, IgActionType.FOLLOW)
    assertEquals(VisualButtonState.BLUE_FOLLOW, res2.state)
  }

  @Test
  fun classifiesLightAndDarkGreyButtonsAsNeutralFollowing() {
    val lightGrey = 0xFFEFEFEF.toInt()
    assertEquals(
      VisualButtonState.NEUTRAL_FOLLOWING,
      InstagramVisualDetector.classifyRgbPixels(solidPixels(40, 20, lightGrey), 40, 20, IgActionType.FOLLOW).state,
    )

    val darkGrey = 0xFF363636.toInt()
    assertEquals(
      VisualButtonState.NEUTRAL_FOLLOWING,
      InstagramVisualDetector.classifyRgbPixels(solidPixels(40, 20, darkGrey), 40, 20, IgActionType.FOLLOW).state,
    )
  }

  @Test
  fun classifiesRedAndNeutralHeartsForLikeTasks() {
    val w = 24
    val h = 24
    val neutral = solidPixels(w, h, 0xFF121212.toInt())
    assertEquals(
      VisualButtonState.NEUTRAL_HEART_UNLIKED,
      InstagramVisualDetector.classifyRgbPixels(neutral, w, h, IgActionType.LIKE).state,
    )

    // Paint a small red heart patch (~15% of pixels)
    val liked = neutral.copyOf()
    val redHeart = 0xFFFF3040.toInt()
    for (y in 8..15) {
      for (x in 8..15) {
        liked[y * w + x] = redHeart
      }
    }
    assertEquals(
      VisualButtonState.RED_HEART_LIKED,
      InstagramVisualDetector.classifyRgbPixels(liked, w, h, IgActionType.LIKE).state,
    )
  }

  @Test
  fun parsesCssRgbAndRgbaColors() {
    assertEquals(VisualButtonState.BLUE_FOLLOW, InstagramVisualDetector.classifyCssColor("rgb(0, 149, 246)"))
    assertEquals(VisualButtonState.BLUE_FOLLOW, InstagramVisualDetector.classifyCssColor("rgba(74, 93, 249, 1)"))
    assertEquals(VisualButtonState.NEUTRAL_FOLLOWING, InstagramVisualDetector.classifyCssColor("rgb(54, 54, 54)"))
    assertEquals(VisualButtonState.RED_HEART_LIKED, InstagramVisualDetector.classifyCssColor("rgb(255, 48, 64)"))
    assertEquals(VisualButtonState.UNKNOWN, InstagramVisualDetector.classifyCssColor("rgba(0, 149, 246, 0)"))
  }
}
