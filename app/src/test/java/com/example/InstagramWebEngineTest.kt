package com.example

import com.example.automation.IgActionType
import com.example.automation.InstagramWebEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramWebEngineTest {

  @Test
  fun homeUrlPointsToInstagramWeb() {
    assertEquals("https://www.instagram.com/", InstagramWebEngine.INSTAGRAM_HOME_URL)
  }

  @Test
  fun followScriptIncludesAntiUnfollowLoginAndErrorChecks() {
    val script = InstagramWebEngine.buildInstagramActionScript(
      actionType = IgActionType.FOLLOW,
      stepCooldownMs = 300L,
      verifyOnly = false,
    )
    assertTrue(script.contains("onInstagramDomEvent"))
    assertTrue(script.contains("var effectiveAction = isMediaUrl ? 'LIKE' : 'FOLLOW';"))
    assertTrue(script.contains("now + 300"))
    assertTrue(script.contains("s\\'abonner"))
    assertTrue(script.contains("suivre"))
    assertTrue(script.contains("follow"))
    assertTrue(script.contains("suivi(e)"))
    assertTrue(script.contains("suivie"))
    assertTrue(script.contains("abonné(e)"))
    assertTrue(script.contains("abonnée"))
    assertTrue(script.contains("followed"))
    assertTrue(script.contains("following"))
    assertTrue(script.contains("requested"))
    assertTrue(script.contains("ig_login_required"))
    assertTrue(script.contains("ig_action_blocked"))
    assertTrue(script.contains("ig_error"))
    assertTrue(script.contains("isMediaUrl"))
    assertTrue(script.contains("utiliser instagram lite"))
    assertTrue(script.contains("ig_popup_dismissed"))
    assertTrue(script.contains("ig_already_done"))
    assertTrue(script.contains("ig_clicked"))
    assertTrue(script.contains("\\u2018\\u2019"))
    assertTrue(script.contains("if (false)"))
    assertFalse(script.contains("inRange"))
  }

  @Test
  fun likeScriptUsesSvgAriaLabelAndAntiUnlikeGuard() {
    val script = InstagramWebEngine.buildInstagramActionScript(
      actionType = IgActionType.LIKE,
      stepCooldownMs = 220L,
      verifyOnly = false,
    )
    assertTrue(script.contains("effectiveAction === 'LIKE'"))
    assertTrue(script.contains("now + 220"))
    assertTrue(script.contains("svg[aria-label]"))
    assertTrue(script.contains("je n\\'aime plus"))
    assertTrue(script.contains("unlike"))
    assertTrue(script.contains("j\\'aime"))
    assertFalse(script.contains("inRange"))
  }

  @Test
  fun verifyOnlyFlagIsInjectedCorrectly() {
    val verifyFollow = InstagramWebEngine.buildInstagramActionScript(
      actionType = IgActionType.FOLLOW,
      stepCooldownMs = 150L,
      verifyOnly = true,
    )
    val verifyLike = InstagramWebEngine.buildInstagramActionScript(
      actionType = IgActionType.LIKE,
      stepCooldownMs = 150L,
      verifyOnly = true,
    )
    assertTrue(verifyFollow.contains("if (true)"))
    assertTrue(verifyLike.contains("if (true)"))
    assertTrue(verifyFollow.contains("ig_still_not_followed"))
    assertTrue(verifyFollow.contains("BLUE_FOLLOW"))
    assertTrue(verifyFollow.contains("hasLoadingSpinner"))
    assertTrue(verifyFollow.contains("hasChevron"))
    assertTrue(verifyFollow.contains("suivi(e) par"))
    assertTrue(verifyFollow.contains("followed by"))
    assertTrue(verifyLike.contains("RED_HEART_LIKED"))
    assertTrue(verifyLike.contains("analyzeHeartSvg"))
    assertTrue(verifyFollow.contains("document.querySelectorAll('video, audio')"))
    assertTrue(verifyFollow.contains("isInsideSuggestedSection"))
    assertTrue(verifyFollow.contains("findFirstSuggestionHeadingTop"))
    assertTrue(verifyFollow.contains("hasCardCloseButton"))
    assertTrue(verifyFollow.contains("headerHandle: headerHandle"))
    assertTrue(verifyFollow.contains("if (profileHeaderEl)"))
    assertTrue(verifyFollow.contains("handleFollowMatch(headerBtns, true)"))
    assertTrue(verifyFollow.contains("isRenderedBox"))
    assertTrue(verifyFollow.contains("div[tabindex=\"0\"]"))
    assertTrue(verifyFollow.contains("handleFollowMatch(mainBtns, true)"))
    assertFalse("Must NEVER fall through to allBtns on a profile page!", verifyFollow.contains("handleFollowMatch(allBtns"))
    val followIdx = verifyFollow.indexOf("var followBtn = targetBtns.find")
    val alreadyIdx = verifyFollow.indexOf("var alreadyBtn = targetBtns.find")
    assertTrue("Active Follow button must be checked BEFORE alreadyBtn!", followIdx in 1 until alreadyIdx)
    assertTrue(verifyFollow.contains("collectBtnPreview"))
    assertTrue(verifyFollow.contains("btnCount: allBtns.length"))
    assertTrue(verifyFollow.contains("btnLabels: collectBtnPreview(allBtns)"))
    assertTrue(verifyFollow.contains("readyState: document.readyState"))
    assertTrue(verifyFollow.contains("var mainEl = document.querySelector('main');"))
    assertTrue(verifyFollow.contains("r.top >= -40"))
    assertTrue(verifyFollow.contains("Math.max(vh * 0.92, 620)"))
  }
}
