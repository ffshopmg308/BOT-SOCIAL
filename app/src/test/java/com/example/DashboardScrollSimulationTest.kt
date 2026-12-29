package com.example

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.zIndex
import androidx.test.core.app.ApplicationProvider
import com.example.automation.AutomationState
import com.example.ui.CREATOR_FACEBOOK_PAGE_URL
import com.example.ui.CreatorDonationDialog
import com.example.ui.SpeedSettingsScreen
import com.example.ui.theme.TaskPilotTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DashboardScrollSimulationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun singleGentleSwipeScrollsSpeedSettingsWithSiblingTouchShield() {
    var backgroundTapped = false
    lateinit var capturedScroll: androidx.compose.foundation.ScrollState
    composeTestRule.setContent {
      TaskPilotTheme(darkTheme = true) {
        capturedScroll = androidx.compose.foundation.rememberScrollState()
        Box(modifier = Modifier.fillMaxSize()) {
          // Simulated background WebView layer at zIndex(0f)
          Box(
            modifier = Modifier
              .fillMaxSize()
              .zIndex(0f)
              .pointerInput(Unit) {
                awaitPointerEventScope {
                  while (true) {
                    val ev = awaitPointerEvent()
                    if (ev.changes.any { it.pressed }) backgroundTapped = true
                  }
                }
              },
          )
          // Sibling touch shield at zIndex(1.5f)
          Box(
            modifier = Modifier
              .fillMaxSize()
              .zIndex(1.5f)
              .pointerInput(Unit) {
                awaitPointerEventScope {
                  while (true) {
                    awaitPointerEvent().changes.forEach { it.consume() }
                  }
                }
              },
          )
          // SpeedSettingsScreen overlay at zIndex(2f) without parent pointer-intercept
          Surface(modifier = Modifier.fillMaxSize().zIndex(2f)) {
            SpeedSettingsScreen(
              state = AutomationState(),
              onSpeedChange = {},
              onToggleJitter = {},
              onToggleAutoSwitch = {},
              onToggleSkipComments = {},
              onToggleFollowOnly = {},
              onToggleDirectTurboVerify = {},
              onToggleKeepScreenOn = {},
              onToggleCycleBreak = {},
              onCycleMaxTasksChange = {},
              onCycleBreakMinutesChange = {},
              onPreVerifyDelaySecChange = {},
              onReverifyDelaySecChange = {},
              onIgTimeoutSecChange = {},
              onToggleStrictStayOnIg = {},
              onToggleVisualColorCheck = {},
              onToggleDataSaver = {},
              onSkipCycleBreak = {},
              onToggleEmbeddedInstagram = {},
              onTogglePreferIgLite = {},
              onHourlyCapChange = {},
              onToggleOverlayIdle = {},
              onToggleHideOverlayInsideApp = {},
              onClearCookies = {},
              onResetStats = {},
              modifier = Modifier.fillMaxSize().testTag("speed_settings_scroll_column"),
              scrollState = capturedScroll,
            )
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    assertEquals(0, capturedScroll.value)

    // Perform ONE slow/gentle swipe (500ms) on the scroll column — must scroll immediately without double/triple flicks
    composeTestRule.onNodeWithTag("speed_settings_scroll_column").performTouchInput {
      swipeUp(
        startY = bottom * 0.8f,
        endY = top + height * 0.15f,
        durationMillis = 500L,
      )
    }
    composeTestRule.waitForIdle()

    assertTrue(
      "A single gentle swipe must scroll immediately (scroll=${capturedScroll.value})",
      capturedScroll.value > 150,
    )
    assertFalse("Background layer must stay shielded from touches", backgroundTapped)
  }

  @Test
  fun donationStringsAreSincereFinancialPreReleaseAppealWithoutFollowAsk() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val title = ctx.getString(R.string.donation_dialog_title)
    val subtitle = ctx.getString(R.string.donation_dialog_subtitle)
    val button = ctx.getString(R.string.support_creator_button)

    assertTrue(title.contains("Pré-release", ignoreCase = true))
    assertTrue(subtitle.contains("pré-release", ignoreCase = true))
    assertTrue(subtitle.contains("financi", ignoreCase = true))
    assertTrue(subtitle.contains("don", ignoreCase = true))
    assertFalse("Must not ask for page follows/likes", subtitle.contains("suivez", ignoreCase = true))
    assertFalse("Must not ask for likes", subtitle.contains("liker", ignoreCase = true))
    assertTrue(button.contains("Facebook", ignoreCase = true))

    composeTestRule.setContent {
      TaskPilotTheme(darkTheme = true) {
        CreatorDonationDialog(
          visible = true,
          onOpenFacebookPage = {},
          onCopyLink = { true },
          onDismiss = {},
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("creator_donation_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithText(CREATOR_FACEBOOK_PAGE_URL).assertIsDisplayed()
  }
}
