package com.example

import com.example.automation.AutomationConfig
import com.example.automation.BrowserTaskEngine
import com.example.automation.PrTurboSpeedEngine
import com.example.automation.TaskSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun `pr turbo identity and sites are configured`() {
    assertTrue(AutomationConfig.appDisplayTitle().startsWith("PR-Turbo"))
    assertEquals("https://pr.social/tasks", TaskSite.PR_SOCIAL.tasksUrl)
    assertTrue(BrowserTaskEngine.isTurboInstagramFilterUrl(TaskSite.TURBO_ABONNES.tasksUrl))
  }

  @Test
  fun `overlay compatibility and speed defaults are sane`() {
    assertTrue(AutomationConfig.isOverlayPermissionSupported(26))
    assertFalse(AutomationConfig.isOverlayPermissionSupported(24))
    assertTrue(PrTurboSpeedEngine.DEFAULT_SPEED_PERCENT in PrTurboSpeedEngine.MIN_SPEED_PERCENT..PrTurboSpeedEngine.MAX_SPEED_PERCENT)
    assertTrue(AutomationConfig.androidCompatibilitySummary(34, "14").contains("Android 14"))
  }
}
