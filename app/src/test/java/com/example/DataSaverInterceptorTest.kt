package com.example

import com.example.automation.DataSaverInterceptor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataSaverInterceptorTest {

  @Test
  fun blocksInstagramVideosAudioTrackersAndImagesWhenDataSaverOn() {
    // Video & streaming chunks always blocked
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://scontent-cdg4-1.cdninstagram.com/v/t50.2886-16/reel.mp4?bytestart=0&byteend=50000", true))
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://scontent.cdninstagram.com/v/t50.2886-16/clip.mp4", false))
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://video.fbcdn.net/manifest.m3u8", true))
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://instagram.com/video/segment.webm", false))
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://audio.cdninstagram.com/track.m4a", false))

    // Tracking & telemetry always blocked
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://www.instagram.com/ajax/bz?__d=1", true))
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://graph.facebook.com/logging_client_events", false))
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://www.instagram.com/api/v1/clips/home/", true))

    // Images & fonts blocked ONLY when Data Saver is ON
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://scontent-cdg4-2.cdninstagram.com/v/t51.2885-15/photo.jpg", true))
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://instagram.fpar1-1.fna.fbcdn.net/v/t51.2885-19/avatar.webp", true))
    assertTrue(DataSaverInterceptor.shouldBlockInstagramRequest("https://static.cdninstagram.com/rsrc.php/font.woff2", true))
    assertFalse(DataSaverInterceptor.shouldBlockInstagramRequest("https://scontent-cdg4-2.cdninstagram.com/v/t51.2885-15/photo.jpg", false))
    assertFalse(DataSaverInterceptor.shouldBlockInstagramRequest("https://static.cdninstagram.com/rsrc.php/font.woff2", false))
  }

  @Test
  fun allowsInstagramCoreJsCssAndApiCalls() {
    // Core React SPA JS & CSS bundles MUST NEVER be blocked or Follow button won't render!
    assertFalse(DataSaverInterceptor.shouldBlockInstagramRequest("https://static.cdninstagram.com/rsrc.php/v3/yA/r/bundle.js", true))
    assertFalse(DataSaverInterceptor.shouldBlockInstagramRequest("https://static.cdninstagram.com/rsrc.php/v3/yB/r/styles.css", true))
    assertFalse(DataSaverInterceptor.shouldBlockInstagramRequest("https://static.cdninstagram.com/rsrc.php/v3/yC/r/mod.mjs", true))
    assertFalse(DataSaverInterceptor.shouldBlockInstagramRequest("https://www.instagram.com/graphql/query", true))
    assertFalse(DataSaverInterceptor.shouldBlockInstagramRequest("https://www.instagram.com/api/v1/users/web_profile_info/?username=demo", true))
    assertFalse(DataSaverInterceptor.shouldBlockInstagramRequest("https://www.instagram.com/demo/", true))
  }

  @Test
  fun taskSiteKeepsImagesAndCaptchasWhileBlockingHeavyMediaAndTrackers() {
    assertFalse(DataSaverInterceptor.shouldBlockTaskSiteRequest("https://pr.social/assets/logo.png", true))
    assertFalse(DataSaverInterceptor.shouldBlockTaskSiteRequest("https://js.hcaptcha.com/1/api.js", true))
    assertFalse(DataSaverInterceptor.shouldBlockTaskSiteRequest("https://www.google.com/recaptcha/api.js", true))
    assertFalse(DataSaverInterceptor.shouldBlockTaskSiteRequest("https://challenges.cloudflare.com/turnstile/v0/api.js", true))
    assertTrue(DataSaverInterceptor.shouldBlockTaskSiteRequest("https://www.google-analytics.com/analytics.js", true))
    assertTrue(DataSaverInterceptor.shouldBlockTaskSiteRequest("https://cdn.example.com/promo.mp4", true))
    assertTrue(DataSaverInterceptor.shouldBlockTaskSiteRequest("https://pr.social/fonts/inter.woff2", true))
    assertFalse(DataSaverInterceptor.shouldBlockTaskSiteRequest("https://pr.social/fonts/inter.woff2", false))
  }

  @Test
  fun mediaKillerScriptPausesVideoAndStripsSrcWhenEnabled() {
    val onScript = DataSaverInterceptor.buildInstagramMediaKillerScript(true)
    val offScript = DataSaverInterceptor.buildInstagramMediaKillerScript(false)
    assertTrue(onScript.contains("document.querySelectorAll('video, audio')"))
    assertTrue(onScript.contains("m.pause();"))
    assertTrue(onScript.contains("if (true && m.getAttribute('src'))"))
    assertTrue(offScript.contains("if (false && m.getAttribute('src'))"))
  }

  @Test
  fun alwaysAllowsCaptchaAndInstagramChallengePageImages() {
    // Google reCAPTCHA / hCaptcha / Arkose / Meta challenge image payloads MUST load!
    assertFalse(
      DataSaverInterceptor.shouldBlockInstagramRequest(
        "https://www.google.com/recaptcha/api2/payload?p=abc&k=xyz",
        dataSaverEnabled = true,
        pageUrl = "https://www.instagram.com/accounts/login/",
      ),
    )
    assertFalse(
      DataSaverInterceptor.shouldBlockInstagramRequest(
        "https://www.gstatic.com/recaptcha/releases/v1/styles__ltr.css",
        dataSaverEnabled = true,
      ),
    )
    assertFalse(
      DataSaverInterceptor.shouldBlockInstagramRequest(
        "https://www.recaptcha.net/recaptcha/api2/bframe?hl=fr",
        dataSaverEnabled = true,
      ),
    )
    assertFalse(
      DataSaverInterceptor.shouldBlockInstagramRequest(
        "https://imgs.hcaptcha.com/challenge/tile.png",
        dataSaverEnabled = true,
      ),
    )
    assertFalse(
      DataSaverInterceptor.shouldBlockInstagramRequest(
        "https://scontent.xx.fbcdn.net/v/t51.2885-15/challenge_img.jpg",
        dataSaverEnabled = true,
        pageUrl = "https://www.instagram.com/challenge/?next=/",
      ),
    )
    assertFalse(
      DataSaverInterceptor.shouldBlockInstagramRequest(
        "https://lookaside.fbsbx.com/ig_captcha/image.jpg",
        dataSaverEnabled = true,
      ),
    )
    // Normal profile photos stay blocked during regular automated Follow browsing!
    assertTrue(
      DataSaverInterceptor.shouldBlockInstagramRequest(
        "https://scontent-cdg4-2.cdninstagram.com/v/t51.2885-15/photo.jpg",
        dataSaverEnabled = true,
        pageUrl = "https://www.instagram.com/some_creator/",
      ),
    )

    // Recovery reload bypasses image/font blocks while keeping heavy video/trackers blocked!
    assertFalse(
      DataSaverInterceptor.shouldBlockInstagramRequest(
        "https://scontent-cdg4-2.cdninstagram.com/v/t51.2885-15/photo.jpg",
        dataSaverEnabled = true,
        pageUrl = "https://www.instagram.com/some_creator/",
        bypassMediaForRecovery = true,
      ),
    )
    assertFalse(
      DataSaverInterceptor.shouldBlockInstagramRequest(
        "https://static.cdninstagram.com/rsrc.php/font.woff2",
        dataSaverEnabled = true,
        pageUrl = "https://www.instagram.com/some_creator/",
        bypassMediaForRecovery = true,
      ),
    )
    assertTrue(
      DataSaverInterceptor.shouldBlockInstagramRequest(
        "https://scontent-cdg4-1.cdninstagram.com/v/t50.2886-16/reel.mp4",
        dataSaverEnabled = true,
        pageUrl = "https://www.instagram.com/some_creator/",
        bypassMediaForRecovery = true,
      ),
    )
  }
}
