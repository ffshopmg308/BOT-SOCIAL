package com.example

import com.example.automation.BrowserTaskEngine
import com.example.automation.IgActionType
import com.example.automation.PageAlertType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserTaskEngineTest {

  @Test
  fun `detects allowed browser hosts and blocks unrelated sites`() {
    assertTrue(BrowserTaskEngine.isAllowedBrowserHost("https://pr.social/tasks"))
    assertTrue(BrowserTaskEngine.isAllowedBrowserHost("https://app.turboabonnes.com/tasks?net=instagram"))
    assertFalse(BrowserTaskEngine.isAllowedBrowserHost("https://www.tiktok.com/@creator"))
    assertFalse(BrowserTaskEngine.isAllowedBrowserHost("https://youtube.com/watch?v=123"))
  }

  @Test
  fun `strictly validates instagram urls and intent uris`() {
    assertTrue(BrowserTaskEngine.isInstagramUrl("https://www.instagram.com/someuser/"))
    assertTrue(BrowserTaskEngine.isInstagramUrl("https://instagram.com/reel/ABC123/"))
    assertTrue(BrowserTaskEngine.isInstagramUrl("https://ig.me/m/test"))
    assertTrue(BrowserTaskEngine.isInstagramUrl("instagram://user?username=test"))
    assertFalse(BrowserTaskEngine.isInstagramUrl("https://www.facebook.com/page"))

    val igIntent = "intent://www.instagram.com/someuser/#Intent;scheme=https;package=com.instagram.lite;end"
    assertEquals("https://www.instagram.com/someuser/", BrowserTaskEngine.extractInstagramUrlFromIntentUri(igIntent))
    assertTrue(BrowserTaskEngine.isInstagramUrl(igIntent))

    val tiktokIntent = "intent://www.tiktok.com/@foo#Intent;scheme=https;package=com.zhiliaoapp.musically;end"
    assertNull(BrowserTaskEngine.extractInstagramUrlFromIntentUri(tiktokIntent))
    assertFalse(BrowserTaskEngine.isInstagramUrl(tiktokIntent))

    val fallbackIntent = "intent://profile#Intent;package=com.instagram.lite;S.browser_fallback_url=https%3A%2F%2Fwww.instagram.com%2Fabc%2F;end"
    assertEquals("https://www.instagram.com/abc/", BrowserTaskEngine.extractInstagramUrlFromIntentUri(fallbackIntent))

    assertEquals(
      "https://www.instagram.com/homebyraee/",
      BrowserTaskEngine.resolveInstagramDeepLink("instagram://user?username=homebyraee"),
    )
    assertEquals(
      "https://www.instagram.com/homebyraee/",
      BrowserTaskEngine.resolveInstagramDeepLink("https://l.instagram.com/?u=https%3A%2F%2Fm.instagram.com%2Fhomebyraee"),
    )
    assertEquals(
      "https://www.instagram.com/homebyraee/?igsh=abc",
      BrowserTaskEngine.normalizeInstagramTargetUrl("http://m.instagram.com/homebyraee?igsh=abc"),
    )
  }

  @Test
  fun `classifies instagram follow and like tasks and blocks non-ig`() {
    val follow = BrowserTaskEngine.classifyTaskText("S'abonner sur Instagram à @demo", "https://instagram.com/demo")
    assertTrue(follow.isInstagram)
    assertFalse(follow.isBlockedNonInstagram)
    assertEquals(IgActionType.FOLLOW, follow.actionType)

    val like = BrowserTaskEngine.classifyTaskText("J'aime cette publication Instagram", "https://instagram.com/p/XYZ/")
    assertTrue(like.isInstagram)
    assertEquals(IgActionType.LIKE, like.actionType)

    val blocked = BrowserTaskEngine.classifyTaskText("Abonne-toi sur YouTube", "https://youtu.be/abc")
    assertFalse(blocked.isInstagram)
    assertTrue(blocked.isBlockedNonInstagram)
  }

  @Test
  fun `detects cloudflare captcha login oauth and empty task pages`() {
    assertEquals(
      PageAlertType.CLOUDFLARE,
      BrowserTaskEngine.detectPageAlert("https://pr.social", "Just a moment...", "Verify you are human"),
    )
    assertEquals(
      PageAlertType.CAPTCHA,
      BrowserTaskEngine.detectPageAlert("https://pr.social/tasks", "Tasks", "Please solve reCAPTCHA"),
    )
    assertEquals(
      PageAlertType.GOOGLE_OAUTH,
      BrowserTaskEngine.detectPageAlert("https://accounts.google.com/o/oauth2/v2/auth", "Sign in", ""),
    )
    assertEquals(
      PageAlertType.LOGIN_REQUIRED,
      BrowserTaskEngine.detectPageAlert("https://pr.social/login", "Connexion", "Mot de passe"),
    )
    assertEquals(
      PageAlertType.NO_TASKS,
      BrowserTaskEngine.detectPageAlert("https://pr.social/tasks", "Tasks", "Aucune tâche disponible"),
    )
  }

  @Test
  fun `cleans WebView user agent markers`() {
    val ua = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP1A; wv) AppleWebKit/537.36 Version/4.0 Chrome/126.0.0.0 Mobile Safari/537.36"
    val cleaned = BrowserTaskEngine.cleanChromeUserAgent(ua)
    assertNotNull(cleaned)
    assertFalse(cleaned.contains("; wv"))
    assertFalse(cleaned.contains("Version/4.0"))
    assertTrue(cleaned.contains("Chrome/126.0.0.0"))
  }

  @Test
  fun `detects turbo wrong filter comment tasks and pr social script essentials`() {
    assertTrue(BrowserTaskEngine.isTurboWrongFilterUrl("https://app.turboabonnes.com/tasks"))
    assertFalse(BrowserTaskEngine.isTurboWrongFilterUrl("https://app.turboabonnes.com/tasks?net=instagram"))
    assertTrue(BrowserTaskEngine.isCommentTaskText("Laisser un commentaire Instagram"))
    assertFalse(BrowserTaskEngine.isCommentTaskText("Abonnement sur Instagram @vauto.club"))
    assertEquals("abonnements @vauto", BrowserTaskEngine.normalizeCompactText("abonnements\n   @vauto"))

    val script = BrowserTaskEngine.buildDomActionScript(
      site = com.example.automation.TaskSite.PR_SOCIAL,
      phaseName = "VERIFYING_TASK",
      allowOpenTask = false,
      allowClickVerify = true,
      allowClickNext = false,
      skipComments = true,
      skippedHandlesJson = "[\"@blocked_user\"]",
      stepCooldownMs = 450L,
      allowCancelTask = true,
      allowClickReverify = false,
      waitingForVerifyOutcome = true,
      followOnly = true,
      directTurboVerify = true,
    )
    assertTrue(script.contains("findActiveModal"))
    assertTrue(script.contains("commencer"))
    assertTrue(script.contains("continuer"))
    assertTrue(script.contains("ouvrir le profil"))
    assertTrue(script.contains("ouvrir l\\'autre tâche"))
    assertTrue(script.contains("garder la tâche"))
    assertTrue(script.contains("en vérification"))
    assertTrue(script.contains("vérification..."))
    assertTrue(script.contains("tâche suivante"))
    assertTrue(script.contains("nextClicked: true"))
    assertTrue(script.contains("le lien ne fonctionne pas"))
    assertTrue(script.contains("ouvrir « mes tâches »"))
    assertTrue(script.contains("countdown_wait"))
    assertTrue(script.contains("places_taken"))
    assertTrue(script.contains("modal_countdown"))
    assertTrue(script.contains("verify_too_fast"))
    assertTrue(script.contains("verify_confirmed"))
    assertTrue(script.contains("un peu trop vite"))
    assertTrue(script.contains("isDisabledBtn"))
    assertTrue(script.contains("isDarkGreyLoadingBg"))
    assertTrue(script.contains("aria-busy"))
    assertTrue(script.contains("pointerEvents === 'none'"))
    assertTrue(script.contains("animate-spin"))
    assertTrue(script.contains("fresh_start_modal"))
    assertTrue(script.contains("www.instagram.com"))
    assertTrue(script.contains("raw.indexOf('..') >= 0"))
    assertTrue(script.contains("isReverifyButton"))
    assertTrue(script.contains("isVerifyButton"))
    assertTrue(script.contains("isForbiddenDangerBtn"))
    assertTrue(script.contains("extractTargetHandleFromModal"))
    assertTrue(script.contains("extractBalanceUsd"))
    assertTrue(script.contains("isIgLinkClick: true"))
    assertTrue(script.contains("copiez le commentaire"))
    assertTrue(script.contains("if (true)"))
    assertTrue(script.contains("@blocked_user"))
    assertFalse(script.contains("lien apparaît"))

    val turboScript = BrowserTaskEngine.buildDomActionScript(
      site = com.example.automation.TaskSite.TURBO_ABONNES,
      phaseName = "VERIFYING_TASK",
      allowOpenTask = false,
      allowClickVerify = true,
      allowClickNext = false,
      directTurboVerify = true,
    )
    assertTrue(turboScript.contains("(false || true) && reverifyBtn"))

    val popupHook = BrowserTaskEngine.buildInstantPopupHookScript()
    assertTrue(popupHook.contains("onInstagramUrl"))
    assertTrue(script.contains("extractBalanceUsd(safeModal)"))
    assertTrue(script.contains("activeModalEl.contains(el)"))
    assertTrue(script.contains("parseUsdAmount"))
    assertTrue(script.contains("walletLinks"))
    assertTrue(script.contains("extractModalRewardUsd"))
    assertTrue(script.contains("rewardUsd: rw"))
    assertTrue(script.contains("rawModalHtml"))
    assertTrue(script.contains("www.instagram.c"))
    assertTrue(script.contains("pt.indexOf('en cours') >= 0"))
    assertTrue(script.contains("closest('a[href], button, [role=\"button\"]')"))
    assertTrue(script.contains("vous avez une tâche en cours"))
    assertTrue(script.contains("hasConflictNotice"))
    assertTrue(script.contains("isResumeTaskBtnText"))
    assertTrue(script.contains("tightBannerContext"))
    assertTrue(script.contains("task_in_progress_conflict"))
    assertTrue(script.contains("banner_no_button"))
    assertTrue(script.contains("vous avez déjà pris cette tâche"))
    assertTrue(script.contains("hasAlreadyTakenNotice"))
    assertTrue(script.contains("markLastClickedCardSkipped"))
    assertTrue(script.contains("task_already_taken"))
    assertTrue(script.contains("__prTurboSkippedSlotMap"))

    assertTrue(script.contains("cancel_step_clicked"))
    assertTrue(script.contains("confirmer l\\'annulation"))
    assertTrue(script.contains("if (\$allowClickVerify && !\$allowCancelJs)".replace("\$allowClickVerify", "true").replace("\$allowCancelJs", "true")))
    assertFalse("Must NEVER click Verify solely because handle was skipped/failed!", script.contains("|| (modalHandle && isSkippedSig(modalHandle))"))

    val unblockScript = BrowserTaskEngine.buildMyTasksUnblockScript()
    assertTrue(unblockScript.contains("aucune tâche en cours"))
    assertTrue(unblockScript.contains("annuler la tâche"))
    assertTrue(unblockScript.contains("my_tasks_unblocked"))
    assertTrue(unblockScript.contains("my_tasks_unblock_step"))
    assertTrue(script.contains("function isVisible(el, allowBelowViewport)"))
    assertTrue(script.contains("var insideModal = !!activeModal && root === activeModal;"))
  }
}
