package com.example

import com.example.afree.AFreeBotEngine
import com.example.afree.AFreeMode
import com.example.afree.AFreeScreenType
import com.example.afree.SpeedPreset
import com.example.afree.SpeedProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun `afree package and dynamic manual speed profile work up to ultra max`() {
    assertTrue(AFreeBotEngine.isAfreePackage("com.arround.afree"))
    assertFalse(AFreeBotEngine.isAfreePackage("com.aistudio.afreebot.k8n3px"))
    assertFalse(AFreeBotEngine.isAfreePackage("com.instagram.android"))

    val ultra = SpeedProfile.fromPercent(SpeedPreset.ULTRA.percent)
    val turbo = SpeedProfile.fromPercent(SpeedPreset.TURBO.percent)
    val fast = SpeedProfile.fromPercent(SpeedPreset.FAST.percent)
    val safe = SpeedProfile.fromPercent(SpeedPreset.SAFE.percent)

    assertEquals(300, ultra.speedPercent)
    assertTrue(ultra.scrollSettleMs < turbo.scrollSettleMs)
    assertTrue(turbo.scrollSettleMs < fast.scrollSettleMs)
    assertTrue(fast.scrollSettleMs < safe.scrollSettleMs)
    assertTrue(ultra.swipeMs < safe.swipeMs)
    assertTrue(ultra.verifyPollMs <= turbo.verifyPollMs)

    assertEquals(50, SpeedProfile.fromPercent(10).speedPercent)
    assertEquals(300, SpeedProfile.fromPercent(999).speedPercent)
  }

  @Test
  fun `modes and screen types are consistent`() {
    assertEquals("SHORTS", AFreeMode.SHORTS.shortLabel)
    assertEquals("VIDÉOS", AFreeMode.VIDEOS.shortLabel)
    assertTrue(AFreeScreenType.entries.contains(AFreeScreenType.CHAINES_TAB))
  }
}
