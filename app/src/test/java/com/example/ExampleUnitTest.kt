package com.example

import com.example.afree.AFreeBotEngine
import com.example.afree.AFreeCalibration
import com.example.afree.AFreeMode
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
  fun `calibration clamping and modes are sane`() {
    val clamped = AFreeCalibration(
      shortsHeartXRatio = 0.1f,
      shortsHeartYRatio = 0.99f,
      videoPillXRatio = 0.99f,
      videoPillYRatio = 0.01f,
      videoCloseXRatio = 0.2f,
      videoCloseYRatio = 0.9f,
    ).clamped()
    assertTrue(clamped.shortsHeartXRatio in 0.75f..0.98f)
    assertTrue(clamped.shortsHeartYRatio in 0.30f..0.72f)
    assertTrue(clamped.videoPillXRatio in 0.10f..0.48f)
    assertTrue(clamped.videoPillYRatio in 0.40f..0.76f)
    assertTrue(clamped.videoCloseXRatio in 0.82f..0.98f)
    assertTrue(clamped.videoCloseYRatio in 0.04f..0.16f)
    assertEquals("SHORTS", AFreeMode.SHORTS.shortLabel)
    assertEquals("VIDÉOS", AFreeMode.VIDEOS.shortLabel)
  }
}
