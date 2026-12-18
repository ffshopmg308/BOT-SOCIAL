package com.example

import com.example.automation.AutomationConfig
import com.example.automation.PerformanceEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun betaDisclaimerAndIdentity_matchAEasyBotConfig() {
    assertEquals(BuildConfig.BETA_DISCLAIMER_ENABLED, AutomationConfig.IS_BETA_RELEASE)
    assertEquals(BuildConfig.BETA_BUILD_TAG.isNotEmpty(), AutomationConfig.IS_BETA_RELEASE)
    assertTrue(AutomationConfig.appDisplayTitle().startsWith("A-Easy-Bot"))
    assertEquals("com.arround.afree", AutomationConfig.AFREE_DEFAULT_PACKAGE)
    assertEquals(115, PerformanceEngine.DEFAULT_POWER_PERCENT)
  }

  @Test
  fun isAFreePackage_matchesOfficialAndVariantsOnly() {
    assertTrue(AutomationConfig.isAFreePackage("com.arround.afree", null))
    assertTrue(AutomationConfig.isAFreePackage("org.custom.afree.beta", "org.custom.afree.beta"))
    assertTrue(AutomationConfig.isAFreePackage("com.example.afreeapp", null))
    assertFalse(AutomationConfig.isAFreePackage("com.instagram.android", null))
    assertFalse(AutomationConfig.isAFreePackage("com.android.chrome", null))
    assertFalse(AutomationConfig.isAFreePackage("", null))
    assertFalse(AutomationConfig.isAFreePackage(null, null))
  }
}
