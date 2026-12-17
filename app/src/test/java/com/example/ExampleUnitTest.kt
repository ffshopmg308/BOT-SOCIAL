package com.example

import com.example.automation.AutomationConfig
import com.example.automation.InstalledBrowserInfo
import com.example.automation.NodeBounds
import com.example.automation.NodeCalibrator
import com.example.automation.ScreenDecision
import com.example.automation.UiNodeSnapshot
import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun betaDisclaimerFlag_matchesBuildConfig() {
    assertEquals(BuildConfig.BETA_DISCLAIMER_ENABLED, AutomationConfig.IS_BETA_RELEASE)
    assertEquals(BuildConfig.BETA_BUILD_TAG.isNotEmpty(), AutomationConfig.IS_BETA_RELEASE)
    assertEquals("https://app.turboabonnes.com/tasks?net=instagram", AutomationConfig.TARGET_TASKS_URL)
    assertTrue(AutomationConfig.isTargetTasksDomain("app.turboabonnes.com/tasks?net=instagram"))
    assertTrue(AutomationConfig.appDisplayTitle().startsWith("Turbautom"))
  }

  @Test
  fun isBrowserPackage_recognizesDiverseInstalledBrowsers_andRejectsInstagram() {
    assertTrue(AutomationConfig.isBrowserPackage("com.sec.android.app.sbrowser"))
    assertTrue(AutomationConfig.isBrowserPackage("org.mozilla.firefox"))
    assertTrue(AutomationConfig.isBrowserPackage("org.mozilla.fenix"))
    assertTrue(AutomationConfig.isBrowserPackage("com.opera.browser"))
    assertTrue(AutomationConfig.isBrowserPackage("com.opera.mini.native"))
    assertTrue(AutomationConfig.isBrowserPackage("com.microsoft.emmx"))
    assertTrue(AutomationConfig.isBrowserPackage("com.duckduckgo.mobile.android"))
    assertTrue(AutomationConfig.isBrowserPackage("com.vivaldi.browser"))
    assertTrue(AutomationConfig.isBrowserPackage("com.kiwibrowser.browser"))
    assertTrue(AutomationConfig.isBrowserPackage("mark.via.gp"))
    assertFalse(AutomationConfig.isBrowserPackage(AutomationConfig.INSTAGRAM_PACKAGE))
    assertFalse(AutomationConfig.isBrowserPackage(AutomationConfig.INSTAGRAM_LITE_PACKAGE))
    assertFalse(AutomationConfig.isBrowserPackage("com.google.android.googlequicksearchbox"))

    val customInstalled = listOf(InstalledBrowserInfo("org.custom.phoenix", "Phoenix"))
    assertTrue(
      AutomationConfig.isRuntimeBrowserPackage(
        packageName = "org.custom.phoenix",
        installedBrowsers = customInstalled,
        preferredPackage = "org.custom.phoenix",
      ),
    )
    assertEquals(
      "Phoenix",
      AutomationConfig.displayNameForPackage("org.custom.phoenix", customInstalled),
    )
  }

  @Test
  fun isPackageInPreferredFamily_keepsEachBrowserFamilyDistinct() {
    assertTrue(AutomationConfig.isPackageInPreferredFamily("com.chrome.beta", AutomationConfig.CHROME_PACKAGE))
    assertTrue(AutomationConfig.isPackageInPreferredFamily("org.mozilla.fenix", AutomationConfig.FIREFOX_PACKAGE))
    assertTrue(AutomationConfig.isPackageInPreferredFamily("com.opera.gx", AutomationConfig.OPERA_PACKAGE))
    assertFalse(AutomationConfig.isPackageInPreferredFamily(AutomationConfig.CHROME_PACKAGE, AutomationConfig.FIREFOX_PACKAGE))
    assertFalse(AutomationConfig.isPackageInPreferredFamily(AutomationConfig.CHROME_PACKAGE, AutomationConfig.SAMSUNG_BROWSER_PACKAGE))
    assertFalse(AutomationConfig.isPackageInPreferredFamily(AutomationConfig.BRAVE_PACKAGE, AutomationConfig.OPERA_PACKAGE))
  }

  @Test
  fun findBrowserInRecents_matchesNonChromeBrowsersAndCustomLabels() {
    val firefoxCard =
      UiNodeSnapshot(
        id = 1,
        parentId = null,
        viewIdResourceName = null,
        className = "android.widget.TextView",
        text = "Firefox",
        contentDescription = "Firefox",
        bounds = NodeBounds(320, 120, 760, 190),
        isClickable = false,
        isVisibleToUser = true,
        isEnabled = true,
        depth = 1,
      )
    val igCard =
      UiNodeSnapshot(
        id = 2,
        parentId = null,
        viewIdResourceName = null,
        className = "android.widget.TextView",
        text = "Instagram",
        contentDescription = "Instagram",
        bounds = NodeBounds(10, 120, 180, 190),
        isClickable = false,
        isVisibleToUser = true,
        isEnabled = true,
        depth = 1,
      )

    val decision =
      NodeCalibrator.findBrowserInRecents(
        nodes = listOf(igCard, firefoxCard),
        preferredBrowserPackage = AutomationConfig.FIREFOX_PACKAGE,
        screenWidth = 1080,
        screenHeight = 2400,
        preferredBrowserLabel = "Firefox",
      )
    assertNotNull(decision)
    assertEquals("Firefox", decision?.browserName)

    val samsungCard =
      firefoxCard.copy(
        id = 3,
        text = "Samsung Internet",
        contentDescription = "Samsung Internet",
      )
    val samsungDecision =
      NodeCalibrator.findBrowserInRecents(
        nodes = listOf(igCard, samsungCard),
        preferredBrowserPackage = AutomationConfig.SAMSUNG_BROWSER_PACKAGE,
        screenWidth = 1080,
        screenHeight = 2400,
        preferredBrowserLabel = "Samsung Internet",
      )
    assertNotNull(samsungDecision)
    assertEquals("Samsung Internet", samsungDecision?.browserName)
  }

  @Test
  fun isBrowserAddressBarNode_detectsFirefoxSamsungDuckDuckGoAndOperaBars() {
    val screenH = 2400
    val firefoxBar =
      UiNodeSnapshot(
        id = 10,
        parentId = null,
        viewIdResourceName = "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        className = "android.widget.TextView",
        text = "google.com",
        contentDescription = null,
        bounds = NodeBounds(80, 110, 960, 210),
        isClickable = true,
        isVisibleToUser = true,
        isEnabled = true,
        depth = 2,
      )
    val samsungBottomBar =
      firefoxBar.copy(
        id = 11,
        viewIdResourceName = "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        bounds = NodeBounds(80, 2120, 960, 2220),
      )
    val ddgBar =
      firefoxBar.copy(
        id = 12,
        viewIdResourceName = "com.duckduckgo.mobile.android:id/omnibarTextInput",
      )
    val pageBodyNode =
      firefoxBar.copy(
        id = 13,
        viewIdResourceName = "org.mozilla.firefox:id/url_bar",
        bounds = NodeBounds(80, 1000, 960, 1100),
      )

    assertTrue(NodeCalibrator.isBrowserAddressBarNode(firefoxBar, screenH))
    assertTrue(NodeCalibrator.isBrowserAddressBarNode(samsungBottomBar, screenH))
    assertTrue(NodeCalibrator.isBrowserAddressBarNode(ddgBar, screenH))
    assertFalse(NodeCalibrator.isBrowserAddressBarNode(pageBodyNode, screenH))

    val decision =
      NodeCalibrator.analyzeScreen(
        packageName = AutomationConfig.FIREFOX_PACKAGE,
        nodes = listOf(firefoxBar),
        screenWidth = 1080,
        screenHeight = screenH,
        hasFollowedCurrentTask = false,
      )
    assertTrue(decision is ScreenDecision.NavigateToTasksUrl)
  }
}
