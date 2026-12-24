package com.example

import com.example.licensing.ActivateResult
import com.example.licensing.HeartbeatResult
import com.example.licensing.LicenseManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LicenseManagerTest {

  @Test
  fun normalizesAndValidates12CharActivationCodes() {
    assertEquals("A7K9M2P4Q8X1", LicenseManager.normalizeActivationCode("a7k9-m2p4 q8x1"))
    assertTrue(LicenseManager.isValidActivationCode("A7K9-M2P4-Q8X1"))
    assertTrue(LicenseManager.isValidActivationCode("lucifer30801"))
    assertFalse(LicenseManager.isValidActivationCode("SHORT123"))
    assertEquals("A7K9-****-Q8X1", LicenseManager.maskCode("A7K9M2P4Q8X1"))
  }

  @Test
  fun validatesUniqueBotPseudo() {
    assertEquals("Johan_Bot1", LicenseManager.normalizePseudo("  Johan Bot1 "))
    assertTrue(LicenseManager.isValidPseudo("Johan_Bot-1.0"))
    assertFalse(LicenseManager.isValidPseudo("ab"))
    assertFalse(LicenseManager.isValidPseudo("bad@pseudo!"))
  }

  @Test
  fun parsesActivateAndHeartbeatResponses() {
    val okAct = LicenseManager.parseActivateResponse("""{"ok":true,"bot_token":"tok123","pseudo":"Alpha","is_active":true}""")
    assertTrue(okAct is ActivateResult.Success)
    assertEquals("tok123", (okAct as ActivateResult.Success).botToken)
    assertEquals("Alpha", okAct.pseudo)

    val errAct = LicenseManager.parseActivateResponse("""{"ok":false,"message":"Code déjà utilisé."}""")
    assertTrue(errAct is ActivateResult.Error)
    assertEquals("Code déjà utilisé.", (errAct as ActivateResult.Error).message)

    val disabledHb = LicenseManager.parseHeartbeatResponse("""{"ok":true,"pseudo":"Alpha","is_active":false,"message":"Désactivé"}""")
    assertTrue(disabledHb is HeartbeatResult.Ok)
    assertFalse((disabledHb as HeartbeatResult.Ok).isEnabled)

    val unauthHb = LicenseManager.parseHeartbeatResponse("""{"ok":false,"code":"UNAUTHORIZED","message":"Invalide"}""")
    assertTrue(unauthHb is HeartbeatResult.Unauthorized)
  }

  @Test
  fun strictlyLocksBotWithoutValidActiveLicense() {
    val unconfigured = com.example.licensing.LicenseState(isConfigured = false, isActivated = false, isEnabled = true)
    assertTrue(unconfigured.requiresGate)
    assertFalse(unconfigured.canRunBot)

    val unactivated = com.example.licensing.LicenseState(isConfigured = true, isActivated = false, isEnabled = true)
    assertTrue(unactivated.requiresGate)
    assertFalse(unactivated.canRunBot)

    val disabled = com.example.licensing.LicenseState(isConfigured = true, isActivated = true, isEnabled = false)
    assertTrue(disabled.requiresGate)
    assertFalse(disabled.canRunBot)

    val offline = com.example.licensing.LicenseState(isConfigured = true, isActivated = true, isEnabled = true, isOfflineLocked = true)
    assertTrue(offline.requiresGate)
    assertFalse(offline.canRunBot)

    val valid = com.example.licensing.LicenseState(isConfigured = true, isActivated = true, isEnabled = true, isOfflineLocked = false)
    assertFalse(valid.requiresGate)
    assertTrue(valid.canRunBot)
  }
}
