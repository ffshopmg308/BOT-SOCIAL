package com.example

import com.example.afree.AFreeBotEngine
import com.example.afree.AFreeMode
import com.example.afree.AFreeScreenType
import com.example.afree.SpeedPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun `afree package and speed presets are configured`() {
    assertTrue(AFreeBotEngine.isAfreePackage("com.arround.afree"))
    assertFalse(AFreeBotEngine.isAfreePackage("com.aistudio.afreebot.k8n3px"))
    assertFalse(AFreeBotEngine.isAfreePackage("com.instagram.android"))
    assertTrue(SpeedPreset.TURBO.verifyDelayMs < SpeedPreset.FAST.verifyDelayMs)
    assertTrue(SpeedPreset.FAST.verifyDelayMs < SpeedPreset.SAFE.verifyDelayMs)
  }

  @Test
  fun `modes and screen types are consistent`() {
    assertEquals("SHORTS", AFreeMode.SHORTS.shortLabel)
    assertEquals("VIDÉOS", AFreeMode.VIDEOS.shortLabel)
    assertTrue(AFreeScreenType.entries.contains(AFreeScreenType.CHAINES_TAB))
  }
}
