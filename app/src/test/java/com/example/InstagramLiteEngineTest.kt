package com.example

import com.example.automation.InstagramLiteEngine
import com.example.automation.NodeBounds
import com.example.automation.IgScreenOutcome
import com.example.automation.UiNodeSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramLiteEngineTest {

  private fun node(
    text: String = "",
    desc: String = "",
    id: String = "",
    className: String = "android.widget.Button",
    clickable: Boolean = true,
    selected: Boolean = false,
  ) = UiNodeSnapshot(
    text = text,
    contentDescription = desc,
    viewIdResourceName = id,
    className = className,
    bounds = NodeBounds(100, 300, 400, 380),
    isClickable = clickable,
    isSelected = selected,
    isEnabled = true,
    isVisibleToUser = true,
  )

  @Test
  fun `recognizes instagram packages only`() {
    assertTrue(InstagramLiteEngine.isInstagramPackage("com.instagram.lite"))
    assertTrue(InstagramLiteEngine.isInstagramPackage("com.instagram.android"))
    assertFalse(InstagramLiteEngine.isInstagramPackage("com.zhiliaoapp.musically"))
  }

  @Test
  fun `protects already-following profiles from unfollowing`() {
    val already = listOf(node(text = "Abonné(e)"))
    val res = InstagramLiteEngine.analyzeFollowScreen(already)
    assertEquals(IgScreenOutcome.ALREADY_DONE, res.outcome)

    assertEquals(IgScreenOutcome.ALREADY_DONE, InstagramLiteEngine.analyzeFollowScreen(listOf(node(text = "Followed"))).outcome)
    assertEquals(IgScreenOutcome.ALREADY_DONE, InstagramLiteEngine.analyzeFollowScreen(listOf(node(text = "Suivi(e)"))).outcome)

    val ready = listOf(node(text = "S'abonner"))
    val res2 = InstagramLiteEngine.analyzeFollowScreen(ready)
    assertEquals(IgScreenOutcome.READY_TO_ACT, res2.outcome)
  }

  @Test
  fun `protects already-liked posts from unliking`() {
    val alreadyBySelected = listOf(node(id = "com.instagram.lite:id/row_feed_button_like", selected = true))
    assertEquals(IgScreenOutcome.ALREADY_DONE, InstagramLiteEngine.analyzeLikeScreen(alreadyBySelected).outcome)

    val alreadyByText = listOf(node(desc = "Je n'aime plus"))
    assertEquals(IgScreenOutcome.ALREADY_DONE, InstagramLiteEngine.analyzeLikeScreen(alreadyByText).outcome)

    val ready = listOf(node(desc = "J'aime"))
    assertEquals(IgScreenOutcome.READY_TO_ACT, InstagramLiteEngine.analyzeLikeScreen(ready).outcome)
  }

  @Test
  fun `detects block error and login walls`() {
    val blocked = listOf(node(text = "Action bloquée. Réessayez plus tard.", className = "android.widget.TextView", clickable = false))
    assertEquals(IgScreenOutcome.BLOCKED_OR_ERROR, InstagramLiteEngine.analyzeFollowScreen(blocked).outcome)

    val login = listOf(node(text = "Se connecter à Instagram", className = "android.widget.TextView", clickable = false))
    assertEquals(IgScreenOutcome.LOGIN_REQUIRED, InstagramLiteEngine.analyzeLikeScreen(login).outcome)
  }
}
