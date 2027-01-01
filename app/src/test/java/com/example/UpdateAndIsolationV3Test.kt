package com.example

import com.example.automation.AutomationPhase
import com.example.automation.AutomationState
import com.example.automation.PageAlertType
import com.example.licensing.AppUpdateInfo
import com.example.licensing.HeartbeatResult
import com.example.licensing.LicenseManager
import com.example.licensing.LicenseState
import com.example.multiaccount.BrowserIdentityProfile
import com.example.multiaccount.SlotIsolationManager
import com.example.ui.BotHealthLight
import com.example.ui.computeBotHealthLight
import com.example.ui.theme.PrTurboThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdateAndIsolationV3Test {

  @Test
  fun appUpdateInfo_evaluatesVersionAndHttpsValidity() {
    val requiredByCode = AppUpdateInfo(
      enabled = true,
      latestVersionName = "1.0.6",
      latestVersionCode = 106,
      apkSizeText = "18.4 Mo",
      downloadUrl = "https://example.com/pr-turbo-1.0.6.apk",
    )
    assertTrue(requiredByCode.isUpdateRequired(currentVersionCode = 105, currentVersionName = "1.0.5"))
    assertFalse(requiredByCode.isUpdateRequired(currentVersionCode = 106, currentVersionName = "1.0.6"))
    assertTrue(requiredByCode.hasValidDownloadUrl)

    val requiredBySemver = AppUpdateInfo(
      enabled = true,
      latestVersionName = "1.1.0",
      latestVersionCode = 0,
      downloadUrl = "http://insecure.example.com/app.apk",
    )
    assertTrue(requiredBySemver.isUpdateRequired(currentVersionCode = 105, currentVersionName = "1.0.5"))
    assertFalse(requiredBySemver.isUpdateRequired(currentVersionCode = 105, currentVersionName = "1.1.0"))
    assertFalse("Non-HTTPS APK URL must be rejected", requiredBySemver.hasValidDownloadUrl)

    val disabled = requiredByCode.copy(enabled = false)
    assertFalse(disabled.isUpdateRequired(currentVersionCode = 1, currentVersionName = "0.0.1"))
  }

  @Test
  fun licenseManager_parseHeartbeat_handlesPermBanNotFoundAndUpdate() {
    val permBanJson = """
      {
        "ok": true,
        "is_active": false,
        "is_permanently_banned": true,
        "pseudo": "TestBot",
        "message": "Ban définitif automatique (inactivité ≥ 4 jours)",
        "update": {
          "update_required": true,
          "latest_version_name": "1.0.6",
          "latest_version_code": 106,
          "update_apk_size": "19 Mo",
          "update_download_url": "https://cdn.example.com/prturbo.apk"
        }
      }
    """.trimIndent()
    val permRes = LicenseManager.parseHeartbeatResponse(permBanJson) as HeartbeatResult.Ok
    assertTrue(permRes.isPermanentlyBanned)
    assertFalse(permRes.isEnabled)
    assertTrue(permRes.updateInfo.enabled)
    assertEquals(106, permRes.updateInfo.latestVersionCode)

    val notFoundJson = """
      {
        "ok": false,
        "code": "NOT_FOUND",
        "message": "Compte supprimé.",
        "update": {
          "update_required": true,
          "latest_version_name": "1.0.7",
          "latest_version_code": 107,
          "update_download_url": "https://cdn.example.com/107.apk"
        }
      }
    """.trimIndent()
    val unauth = LicenseManager.parseHeartbeatResponse(notFoundJson) as HeartbeatResult.Unauthorized
    assertEquals("Compte supprimé.", unauth.message)
    assertTrue(unauth.updateInfo.enabled)
    assertEquals("1.0.7", unauth.updateInfo.latestVersionName)
  }

  @Test
  fun multiAccountIdentities_n1ToN4AreCompletelyDistinct() {
    val profiles = (1..4).map { BrowserIdentityProfile.forSlot(it) }
    assertEquals(4, profiles.map { it.profileName }.toSet().size)
    assertEquals(4, profiles.map { it.processNameLabel }.toSet().size)
    assertEquals(4, profiles.map { it.shortTag }.toSet().size)

    val baseUa = "Mozilla/5.0 (Linux; Android 13; Pixel 4a Build/TQ3A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"
    val uas = (1..4).map { SlotIsolationManager.buildDistinctUserAgent(it, baseUa) }
    assertEquals("Each slot must have a unique User-Agent", 4, uas.toSet().size)
    assertTrue(uas[1].contains("Brave/"))
    assertTrue(uas[2].contains("Firefox/"))
    assertTrue(uas[3].contains("EdgA/"))
    assertFalse("WebView token '; wv' must be stripped", uas.any { it.contains("; wv") })

    val braveHeaders = SlotIsolationManager.extraHeadersForSlot(2)
    val firefoxHeaders = SlotIsolationManager.extraHeadersForSlot(3)
    assertEquals("1", braveHeaders["Sec-GPC"])
    assertEquals("1", braveHeaders["DNT"])
    assertEquals("1", firefoxHeaders["Sec-GPC"])
    assertEquals("1", firefoxHeaders["DNT"])
  }

  @Test
  fun monochromeThemes_existAndHaveExpectedContrastFlags() {
    val dark = PrTurboThemes.byId("monochrome_dark")
    val light = PrTurboThemes.byId("monochrome_light")
    assertEquals("monochrome_dark", dark.id)
    assertTrue(dark.isDark)
    assertEquals("monochrome_light", light.id)
    assertFalse(light.isDark)
  }

  @Test
  fun statusIndicatorLight_computesGreenYellowRedAccurately() {
    val healthyLicense = LicenseState(
      isConfigured = true,
      isActivated = true,
      isEnabled = true,
      updateInfo = AppUpdateInfo(enabled = false),
    )

    // Stopped -> RED
    assertEquals(
      BotHealthLight.RED,
      computeBotHealthLight(AutomationState(isRunning = false), healthyLicense).light,
    )
    // Actively running -> GREEN
    assertEquals(
      BotHealthLight.GREEN,
      computeBotHealthLight(AutomationState(isRunning = true, phase = AutomationPhase.VERIFYING_TASK), healthyLicense).light,
    )
    // Multi-Account running while solo stopped -> GREEN
    assertEquals(
      BotHealthLight.GREEN,
      computeBotHealthLight(AutomationState(isRunning = false), healthyLicense, multiAnyRunning = true).light,
    )
    // Cooling down -> YELLOW
    assertEquals(
      BotHealthLight.YELLOW,
      computeBotHealthLight(AutomationState(isRunning = true, phase = AutomationPhase.COOLING_DOWN, cooldownRemainingSec = 1200), healthyLicense).light,
    )
    // Paused -> YELLOW
    assertEquals(
      BotHealthLight.YELLOW,
      computeBotHealthLight(AutomationState(isRunning = true, isPaused = true), healthyLicense).light,
    )
    // Maintenance -> YELLOW
    assertEquals(
      BotHealthLight.YELLOW,
      computeBotHealthLight(AutomationState(isRunning = true), healthyLicense.copy(maintenanceActive = true)).light,
    )
    // Alert -> RED
    assertEquals(
      BotHealthLight.RED,
      computeBotHealthLight(AutomationState(isRunning = true, activeAlert = PageAlertType.CAPTCHA), healthyLicense).light,
    )
    // Mandatory update -> RED
    val updateReq = healthyLicense.copy(updateInfo = AppUpdateInfo(enabled = true, latestVersionCode = 999))
    assertEquals(
      BotHealthLight.RED,
      computeBotHealthLight(AutomationState(isRunning = true), updateReq).light,
    )
    // Permanently banned -> RED
    assertEquals(
      BotHealthLight.RED,
      computeBotHealthLight(AutomationState(isRunning = true), healthyLicense.copy(isPermanentlyBanned = true)).light,
    )
    // Deleted -> RED
    assertEquals(
      BotHealthLight.RED,
      computeBotHealthLight(AutomationState(isRunning = true), healthyLicense.copy(isAccountDeleted = true)).light,
    )
  }
}
