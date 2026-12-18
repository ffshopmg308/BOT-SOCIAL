package com.example.automation

import kotlin.math.abs

sealed class ScreenDecision {
  data class NavigateToTasksUrl(val urlBarNode: UiNodeSnapshot?) : ScreenDecision()

  data class TapSubscriptionTask(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
    val taskType: InstagramTaskType = InstagramTaskType.FOLLOW_ACCOUNT,
  ) : ScreenDecision()

  data class TapResumeActiveTask(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
    val taskType: InstagramTaskType = InstagramTaskType.FOLLOW_ACCOUNT,
  ) : ScreenDecision()

  data class TapOpenOtherTask(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
  ) : ScreenDecision()

  data class TapRetryStartTask(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
  ) : ScreenDecision()

  data class TapStartTask(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
    val targetHandle: String?,
    val rewardUsd: Double? = null,
  ) : ScreenDecision()

  data class TapProfileLink(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
    val targetHandle: String?,
    val rewardUsd: Double? = null,
  ) : ScreenDecision()

  data class TapOpenInInstagramPrompt(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
    val promptLabel: String,
  ) : ScreenDecision()

  data class TapFollowButton(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
    val confidence: Int,
  ) : ScreenDecision()

  data class FollowVerified(val matchedLabel: String) : ScreenDecision()

  data class TapLikeButton(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
    val useDoubleTap: Boolean,
  ) : ScreenDecision()

  data class ScrollToFindLikeHeart(val reason: String) : ScreenDecision()

  data class LikeVerified(val matchedLabel: String) : ScreenDecision()

  data class TapRecentsBrowserCard(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
    val browserName: String,
  ) : ScreenDecision()

  data class TapVerifySubscription(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
    val isTooFastRetry: Boolean = false,
  ) : ScreenDecision()

  data class WaitAndTapNextTask(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
    val isConfirmedVerification: Boolean = true,
    val isCountdownActive: Boolean = false,
  ) : ScreenDecision()

  data class TapNextTaskImmediate(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
  ) : ScreenDecision()

  data class TapKeepTask(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
  ) : ScreenDecision()

  data class DismissWrongTaskModal(
    val node: UiNodeSnapshot?,
    val tapX: Int,
    val tapY: Int,
    val detectedLabel: String,
  ) : ScreenDecision()

  data class DismissFullTaskNotice(
    val closeNode: UiNodeSnapshot?,
    val tapX: Int,
    val tapY: Int,
    val hasOpenModal: Boolean,
  ) : ScreenDecision()

  data class AlertInstagramBlockedOrLogin(val reason: String) : ScreenDecision()

  data class WaitingForScreen(val reason: String) : ScreenDecision()
}

object NodeCalibrator {

  fun normalize(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return raw
      .replace('\u00A0', ' ')
      .replace('\u202F', ' ')
      .replace('\u2019', '\'')
      .replace('\u2018', '\'')
      .replace('\u02BC', '\'')
      .replace("\u200B", "")
      .replace(Regex("\\s+"), " ")
      .trim()
      .lowercase()
  }

  private fun UiNodeSnapshot.normalizedText(): String = normalize(text)

  private fun UiNodeSnapshot.normalizedDesc(): String = normalize(contentDescription)

  private fun UiNodeSnapshot.normalizedLabel(): String {
    val t = normalizedText()
    val d = normalizedDesc()
    return when {
      t.isNotEmpty() && d.isNotEmpty() && t != d -> "$t $d"
      t.isNotEmpty() -> t
      else -> d
    }
  }

  fun analyzeScreen(
    packageName: String,
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    hasFollowedCurrentTask: Boolean,
    preferInstagramLite: Boolean = false,
    expectedStage: TaskEventStage? = null,
    taskType: InstagramTaskType = InstagramTaskType.FOLLOW_ACCOUNT,
    forceBrowserContext: Boolean = false,
    ignoreFullTaskToast: Boolean = false,
  ): ScreenDecision {
    val strictVisible =
      nodes.filter {
        it.isVisibleToUser &&
          it.bounds.isValid() &&
          it.bounds.right > 0 &&
          it.bounds.bottom > 0 &&
          it.bounds.left < screenWidth &&
          it.bounds.top < screenHeight
      }

    val isBrowserPackageOrUnknown =
      forceBrowserContext || AutomationConfig.isBrowserPackage(packageName) || packageName.isBlank()

    val hasViewportBodyContentInStrict =
      strictVisible.any { node ->
        val l = node.normalizedLabel()
        val lClean = l.replace(trailingChevronRegex, "").trim()
        node.bounds.top >= (screenHeight * 0.22f).toInt() &&
          l.isNotEmpty() &&
          (l.contains("abonnement sur instagram") ||
            l.contains("s'abonner sur instag") ||
            l.contains("s’abonner sur instag") ||
            l.contains("j'aime sur instag") ||
            l.contains("j’aime sur instag") ||
            l.contains("aimer sur instag") ||
            l.contains("liker sur instag") ||
            isStartActionLabel(l) ||
            isVerifyActionLabel(l) ||
            isRetryStartLabel(l) ||
            l.contains("tâche suivante") ||
            l.contains("tache suivante") ||
            l.contains("prochaine tâche") ||
            l.contains("prochaine tache") ||
            l.contains("c'est noté") ||
            l.contains("c'est note") ||
            l.contains("tâche en cours") ||
            l.contains("tache en cours") ||
            isContinueButtonLabel(l) ||
            isOpenOtherTaskLabel(l) ||
            lClean == "suivre" ||
            lClean == "follow" ||
            isSabonnerFollowText(lClean) ||
            isFollowedButtonLabel(lClean) ||
            lClean == "j'aime" ||
            isLikedButtonLabel(lClean))
      }

    val hasHiddenResumeBannerInViewport =
      isBrowserPackageOrUnknown &&
        nodes.any { node ->
          !node.isVisibleToUser &&
            node.bounds.isValid() &&
            node.bounds.top in (screenHeight * 0.04f).toInt()..(screenHeight * 0.44f).toInt() &&
            node.normalizedLabel().let { l ->
              l.contains("tâche en cours") || l.contains("tache en cours") || isContinueButtonLabel(l)
            }
        }

    val hasHiddenModalMarkersInViewport =
      isBrowserPackageOrUnknown &&
        nodes.any { node ->
          !node.isVisibleToUser &&
            node.bounds.isValid() &&
            node.bounds.top in 0..screenHeight &&
            hasPrSocialModalMarkers(listOf(node))
        }

    val visibleNodes =
      if (isBrowserPackageOrUnknown &&
        (!hasViewportBodyContentInStrict || hasHiddenResumeBannerInViewport || hasHiddenModalMarkersInViewport)
      ) {
        val inViewportFallback =
          nodes.filter {
            !it.isVisibleToUser &&
              it.bounds.isValid() &&
              it.bounds.left >= 0 &&
              it.bounds.right <= screenWidth &&
              it.bounds.top >= (screenHeight * 0.04f).toInt() &&
              it.bounds.bottom <= screenHeight + 4 &&
              (!it.text.isNullOrBlank() || !it.contentDescription.isNullOrBlank())
          }
        if (inViewportFallback.isNotEmpty()) strictVisible + inViewportFallback else strictVisible
      } else {
        strictVisible
      }

    if (visibleNodes.isEmpty()) {
      return ScreenDecision.WaitingForScreen("Fenêtre vide, attente du rendu…")
    }

    val isInstagramApp = packageName in AutomationConfig.INSTAGRAM_PACKAGES
    val hasPrModal = hasPrSocialModalMarkers(visibleNodes)

    val inInstagramBrowserTab =
      (forceBrowserContext || AutomationConfig.isBrowserPackage(packageName) || packageName.isBlank()) &&
        !hasPrModal &&
        visibleNodes.any {
          val t = it.normalizedText()
          val isTopOrBottomBar =
            it.bounds.top < (screenHeight * 0.20f).toInt() ||
              it.bounds.bottom > (screenHeight * 0.84f).toInt()
          isTopOrBottomBar && (t.contains("instagram.com") || t.contains("ig.me"))
        }

    val hasPublications =
      visibleNodes.any {
        val l = it.normalizedLabel()
        l == "publications" || l.endsWith("publications") || l == "posts" || l.endsWith(" posts")
      }
    val hasFollowersOrFollowing =
      visibleNodes.any {
        val l = it.normalizedLabel()
        l == "followers" ||
          l.endsWith("followers") ||
          l == "suivi(e)s" ||
          l.endsWith("suivi(e)s") ||
          l == "abonnés" ||
          l.endsWith("abonnés") ||
          l == "abonnes" ||
          l.endsWith("abonnes") ||
          l == "abonnements" ||
          l.endsWith("abonnements") ||
          l.endsWith(" following")
      }
    val hasProfileActions =
      visibleNodes.any {
        val l = it.normalizedLabel()
        l == "contacter" ||
          l == "envoyer un message" ||
          l.contains("suggestions pour vous") ||
          l.contains("comptes à découvrir") ||
          l.contains("comptes a decouvrir")
      }
    val hasHeaderFollowOrFollowed =
      visibleNodes.any {
        val t = it.normalizedText().replace(trailingChevronRegex, "").trim()
        val d = it.normalizedDesc().replace(trailingChevronRegex, "").trim()
        val isFollowOrFollowed =
          t == "suivre" ||
            t == "follow" ||
            isSabonnerFollowText(t) ||
            d == "suivre" ||
            d == "follow" ||
            isSabonnerFollowText(d) ||
            isFollowedButtonLabel(t) ||
            isFollowedButtonLabel(d)
        isFollowOrFollowed &&
          it.bounds.top in (screenHeight * 0.16f).toInt()..(screenHeight * 0.86f).toInt()
      }

    val hasFollowedActionSheet =
      visibleNodes.any { node ->
        val l = node.normalizedLabel()
        l == "ne plus suivre" ||
          l.contains("ajouter à la liste d'ami") ||
          l.contains("ajouter a la liste d'ami") ||
          l.contains("ajouter aux favoris") ||
          l.contains("add to close friends")
      }

    val looksLikeInstagramProfile =
      isInstagramApp ||
        (!hasPrModal &&
          (hasFollowedActionSheet ||
            (hasPublications && hasFollowersOrFollowing) ||
            (hasProfileActions && hasHeaderFollowOrFollowed) ||
            (inInstagramBrowserTab &&
              (hasPublications || hasFollowersOrFollowing || hasProfileActions || hasHeaderFollowOrFollowed))))

    val allowInstagramProfileAnalysis =
      expectedStage == null ||
        expectedStage == TaskEventStage.OPEN_PROFILE_LINK ||
        expectedStage == TaskEventStage.FOLLOW_PROFILE

    if (allowInstagramProfileAnalysis) {
      if (taskType == InstagramTaskType.LIKE_POST && (isInstagramApp || inInstagramBrowserTab || (!hasPrModal && hasInstagramMediaStructure(visibleNodes, screenHeight)))) {
        return analyzeInstagramMediaLikeScreen(visibleNodes, screenWidth, screenHeight, isInstagramApp)
      }
      if (taskType == InstagramTaskType.FOLLOW_ACCOUNT && looksLikeInstagramProfile) {
        return analyzeInstagramProfile(visibleNodes, screenWidth, screenHeight)
      }
    }

    if (expectedStage == null ||
      expectedStage == TaskEventStage.OPEN_PROFILE_LINK ||
      expectedStage == TaskEventStage.FOLLOW_PROFILE
    ) {
      findOpenInInstagramPrompt(
        packageName = packageName,
        nodes = visibleNodes,
        hasFollowedCurrentTask = hasFollowedCurrentTask,
        preferInstagramLite = preferInstagramLite,
        screenHeight = screenHeight,
      )?.let {
        return it
      }
    }

    if (expectedStage == TaskEventStage.FOLLOW_PROFILE) {
      detectInstagramAlert(visibleNodes)?.let { alertReason ->
        return ScreenDecision.AlertInstagramBlockedOrLogin(alertReason)
      }
      return ScreenDecision.WaitingForScreen(
        if (taskType == InstagramTaskType.LIKE_POST) "Chargement de la publication Instagram…"
        else "Chargement du profil Instagram…",
      )
    }

    val isBrowser =
      forceBrowserContext ||
        AutomationConfig.isBrowserPackage(packageName) ||
        hasPrModal ||
        visibleNodes.any {
          val l = it.normalizedLabel()
          isBrowserAddressBarNode(it, screenHeight) ||
            AutomationConfig.isTargetTasksDomain(l) ||
            l.contains(".social/tasks") ||
            l.contains("abonnement sur instagram") ||
            l.contains("s'abonner sur instag") ||
            l.contains("s’abonner sur instag") ||
            l.contains("j'aime sur instag") ||
            l.contains("j’aime sur instag") ||
            l.contains("aimer sur instag") ||
            l.contains("liker sur instag") ||
            l.contains("tâche en cours") ||
            l.contains("tache en cours") ||
            l.contains("meilleure récompense") ||
            l.contains("meilleure recompense")
        }

    if (isBrowser) {
      return analyzeBrowserScreen(
        nodes = visibleNodes,
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        hasFollowedCurrentTask = hasFollowedCurrentTask,
        expectedStage = expectedStage,
        fallbackTaskType = taskType,
        ignoreFullTaskToast = ignoreFullTaskToast,
      )
    }

    return ScreenDecision.WaitingForScreen("En attente du navigateur ou d'Instagram ($packageName)…")
  }

  private val nonInstagramPlatformKeywords =
    listOf(
      "github",
      "gitlab",
      "bitbucket",
      "tiktok",
      "tik tok",
      "youtube",
      "telegram",
      "facebook",
      "twitter",
      "x.com",
      "threads",
      "snapchat",
      "twitch",
      "discord",
      "linkedin",
      "reddit",
      "pinterest",
      "spotify",
      "kick",
      "soundcloud",
      "patreon",
      "vimeo",
      "dailymotion",
      "tumblr",
      "quora",
      "clubhouse",
      "rumble",
      "vk.com",
      "douyin",
      "kwai",
    )

  private val nonFollowTaskKeywords =
    listOf(
      "commentaire",
      "commenter ",
      "comment on ",
      "comments on ",
      "laisser un commentaire",
      "étoile",
      "etoile",
      "star on ",
      "stars on ",
      "dépôt",
      "depot",
      "repository",
      "partage sur",
      "partager ",
      "repost sur",
      "vues sur",
      "vues à récupérer",
      "vues a recuperer",
      "regarder ",
      "watch ",
      "voir sur ",
      "sauvegarder",
      "enregistrer",
      "sondage",
    )

  private val taskHandleSuffixRegex = Regex("""(?:\s*·\s*@|\s+@)[a-z0-9._…]+.*$""")

  fun stripTaskHandleSuffix(normalized: String): String =
    normalized.replace(taskHandleSuffixRegex, "").trim()

  fun isSabonnerFollowText(text: String): Boolean {
    val clean = text.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u02BC', '\'').trim()
    return clean == "s'abonner" ||
      clean == "sabonner" ||
      clean == "s abonner" ||
      clean == "s' abonner" ||
      clean == "s,abonner" ||
      clean == "s.abonner"
  }

  fun isInstagramFollowRowLabel(label: String): Boolean {
    val clean = stripTaskHandleSuffix(label)
    if (clean.isEmpty()) return false
    if (
      clean.contains("premium") ||
        clean.contains("nouvelle") ||
        clean.contains("débloquer") ||
        clean.contains("debloquer") ||
        clean.contains("fermées") ||
        clean.contains("fermees") ||
        clean.contains("supprime")
    ) {
      return false
    }
    val matchesFollowPrefix =
      clean == "abonnement sur instagram" ||
        clean.startsWith("abonnement sur instagram ") ||
        clean.startsWith("s'abonner sur instag") ||
        clean.startsWith("s’abonner sur instag") ||
        clean.startsWith("sabonner sur instag")
    return matchesFollowPrefix && !containsNonInstagramTaskKeyword(clean)
  }

  fun isInstagramLikeRowLabel(label: String): Boolean {
    val clean = stripTaskHandleSuffix(label)
    if (clean.isEmpty()) return false
    if (
      clean.contains("premium") ||
        clean.contains("nouvelle") ||
        clean.contains("débloquer") ||
        clean.contains("debloquer") ||
        clean.contains("fermées") ||
        clean.contains("fermees") ||
        clean.contains("supprime") ||
        clean.contains("10 likes") ||
        clean.contains("likes donnés") ||
        clean.contains("likes donnes")
    ) {
      return false
    }
    val matchesLikePrefix =
      clean == "j'aime sur instagram" ||
        clean == "j’aime sur instagram" ||
        clean.startsWith("j'aime sur instag") ||
        clean.startsWith("j’aime sur instag") ||
        clean.startsWith("aimer sur instag") ||
        clean.startsWith("liker sur instag") ||
        clean.startsWith("mettre un j'aime sur instag") ||
        clean.startsWith("mettre un j’aime sur instag")
    return matchesLikePrefix && !containsNonInstagramTaskKeyword(clean)
  }

  fun containsNonInstagramTaskKeyword(normalized: String): Boolean {
    if (normalized.isEmpty()) return false
    val withoutHandle = stripTaskHandleSuffix(normalized)
    if (withoutHandle.isEmpty()) return false
    if (nonInstagramPlatformKeywords.any { withoutHandle.contains(it) }) return true
    if (nonFollowTaskKeywords.any { withoutHandle.contains(it) }) return true
    for (prefix in listOf(
      "abonnement sur ",
      "s'abonner sur ",
      "s’abonner sur ",
      "j'aime sur ",
      "j’aime sur ",
      "aimer sur ",
      "liker sur ",
      "étoile sur ",
      "etoile sur ",
      "suivre sur ",
      "regarder sur ",
      "voir sur ",
      "vues sur ",
      "partager sur ",
      "commentaire sur ",
    )) {
      val idx = withoutHandle.indexOf(prefix)
      if (idx >= 0) {
        val after = withoutHandle.substring(idx + prefix.length).trim()
        if (after.isNotEmpty() && !after.startsWith("instag")) {
          return true
        }
        if (prefix.startsWith("étoile") ||
          prefix.startsWith("etoile") ||
          prefix.startsWith("commentaire") ||
          prefix.startsWith("regarder") ||
          prefix.startsWith("voir") ||
          prefix.startsWith("vues")
        ) {
          return true
        }
      }
    }
    return false
  }

  fun isOpenOtherTaskLabel(normalized: String): Boolean {
    if (normalized.isEmpty() || normalized.length > 52) return false
    val clean = normalized.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u02BC', '\'').trim()
    return clean == "ouvrir l'autre tâche" ||
      clean == "ouvrir l'autre tache" ||
      clean == "ouvrir autre tâche" ||
      clean == "ouvrir autre tache" ||
      clean == "open the other task" ||
      clean == "open other task" ||
      clean.startsWith("ouvrir l'autre t") ||
      (clean.contains("ouvrir") && clean.contains("autre t") && !clean.contains("confirmer"))
  }

  fun hasOtherTaskInProgressMarkers(nodes: List<UiNodeSnapshot>): Boolean {
    return nodes.any { node ->
      val l = node.normalizedLabel()
      l.contains("vous avez une autre tâche en cours") ||
        l.contains("vous avez une autre tache en cours") ||
        l.contains("another task in progress") ||
        l.contains("terminez la tâche") && l.contains("ou annulez-la") ||
        l.contains("terminez la tache") && l.contains("ou annulez-la") ||
        isOpenOtherTaskLabel(l)
    }
  }

  fun detectModalTaskType(nodes: List<UiNodeSnapshot>): InstagramTaskType? {
    var hasLikeMarker = false
    var hasFollowMarker = false
    for (node in nodes) {
      val l = node.normalizedLabel()
      if (
        l.contains("confirmez votre j'aime") ||
          l.contains("confirmez votre j’aime") ||
          l.contains("confirme ton j'aime") ||
          l.contains("confirme ton j’aime") ||
          l.contains("confirmez votre like") ||
          l.contains("confirme ton like") ||
          l.contains("vérifier mon j'aime") ||
          l.contains("verifier mon j'aime") ||
          l.contains("vérifier mon j’aime") ||
          l.contains("verifier mon j’aime") ||
          l.contains("vérifier mon like") ||
          l.contains("verifier mon like") ||
          l.contains("vérifier le like") ||
          l.contains("verifier le like") ||
          l.contains("ouvrez la publication et aimez-la") ||
          l.contains("ouvre la publication et aime") ||
          l.contains("ouvre la publication et like") ||
          l.contains("like-la depuis") ||
          l.contains("aimez la publication") ||
          l.contains("aime la publication")
      ) {
        return InstagramTaskType.LIKE_POST
      }
      if (
        l.contains("confirmez votre abonnement") ||
          l.contains("confirme ton abonnement") ||
          l.contains("vérifier mon abonnement") ||
          l.contains("verifier mon abonnement") ||
          l.contains("ouvrez le profil et suivez-le") ||
          l.contains("ouvre le profil et abonne-toi")
      ) {
        return InstagramTaskType.FOLLOW_ACCOUNT
      }
      if (isInstagramLikeRowLabel(l)) {
        hasLikeMarker = true
      } else if (isInstagramFollowRowLabel(l)) {
        hasFollowMarker = true
      }
    }
    return when {
      hasLikeMarker && !hasFollowMarker -> InstagramTaskType.LIKE_POST
      hasFollowMarker && !hasLikeMarker -> InstagramTaskType.FOLLOW_ACCOUNT
      else -> null
    }
  }

  fun hasNonInstagramTaskModal(
    nodes: List<UiNodeSnapshot>,
    screenHeight: Int = 2400,
    screenWidth: Int = 1080,
  ): String? {
    if (!hasOpenModalWithoutFullToast(nodes)) return null
    val bannerBottomLimit =
      nodes
        .filter { node ->
          val l = node.normalizedLabel()
          (l.contains("tâche en cours") || l.contains("tache en cours")) &&
            node.bounds.top < (screenHeight * 0.28f).toInt()
        }
        .maxOfOrNull { it.bounds.bottom + (screenHeight * 0.05f).toInt() }
        ?: (screenHeight * 0.24f).toInt()

    val headerMinTop = maxOf((screenHeight * 0.24f).toInt(), bannerBottomLimit)
    val headerMaxTop = (screenHeight * 0.82f).toInt()

    val hasExplicitInstagramModalBody =
      nodes.any { node ->
        val l = node.normalizedLabel()
        node.bounds.top in headerMinTop..(screenHeight * 0.92f).toInt() &&
          (l.contains("confirmez votre abonnement") ||
            l.contains("confirme ton abonnement") ||
            l.contains("confirmez votre j'aime") ||
            l.contains("confirmez votre j’aime") ||
            l.contains("confirme ton j'aime") ||
            l.contains("confirme ton j’aime") ||
            l.contains("confirmez votre like") ||
            l.contains("confirme ton like") ||
            l.contains("vérifier mon abonnement") ||
            l.contains("verifier mon abonnement") ||
            l.contains("vérifier mon j'aime") ||
            l.contains("verifier mon j'aime") ||
            l.contains("vérifier mon j’aime") ||
            l.contains("verifier mon j’aime") ||
            l.contains("vérifier mon like") ||
            l.contains("verifier mon like") ||
            l.contains("vérifier le like") ||
            l.contains("verifier le like") ||
            l.contains("ouvrez le profil et suivez-le") ||
            l.contains("ouvre le profil et abonne-toi") ||
            l.contains("ouvrez la publication et aimez-la") ||
            l.contains("ouvre la publication et aime") ||
            l.contains("ouvre la publication et like") ||
            l.contains("on vérifie sur instagram"))
      } ||
        (nodes.any { node ->
          val l = node.normalizedLabel()
          (l.contains("tâche suivante") ||
            l.contains("tache suivante") ||
            l.contains("prochaine tâche") ||
            l.contains("prochaine tache") ||
            l.contains("la vérification prend généralement") ||
            l.contains("c'est noté") ||
            l.contains("on vérifie bientôt")) &&
            node.bounds.top in (screenHeight * 0.42f).toInt()..screenHeight
        } &&
          nodes.any { node ->
            val l = node.normalizedLabel()
            (isInstagramFollowRowLabel(l) ||
              isInstagramLikeRowLabel(l) ||
              l.contains("on vérifie sur instagram")) &&
              node.bounds.top in (screenHeight * 0.28f).toInt()..(screenHeight * 0.78f).toInt()
          }) ||
        (nodes.any { node ->
          val l = node.normalizedLabel()
          !node.isClickable &&
            !l.endsWith("...") &&
            !l.endsWith("…") &&
            node.bounds.top in headerMinTop..(screenHeight * 0.56f).toInt() &&
            (isInstagramFollowRowLabel(l) || isInstagramLikeRowLabel(l))
        } &&
          nodes.none { node ->
            val l = node.normalizedLabel()
            val clean = stripTaskHandleSuffix(l)
            node.bounds.top in headerMinTop..(screenHeight * 0.56f).toInt() &&
              !l.startsWith("@") &&
              !AutomationConfig.isTargetTasksDomain(l) &&
              containsNonInstagramTaskKeyword(clean)
          })

    // Explicit non-Instagram or non-Follow/Like markers inside the open modal always win,
    // except when explicit Instagram modal body markers prove a dimmed background row is behind the modal.
    val modalWrongMatch =
      if (hasExplicitInstagramModalBody) {
        null
      } else {
        nodes.firstOrNull { node ->
          val l = node.normalizedLabel()
          val clean = stripTaskHandleSuffix(l)
          node.bounds.top in headerMinTop..headerMaxTop &&
            !l.startsWith("@") &&
            !AutomationConfig.isTargetTasksDomain(l) &&
            !l.contains("autres réseaux") &&
            !l.contains("autres reseaux") &&
            !l.contains("tâche en cours") &&
            !l.contains("tache en cours") &&
            !l.contains("vous avez une autre tâche") &&
            !l.contains("vous avez une autre tache") &&
            !l.contains("supprime les likes") &&
            !l.contains("les tâches de likes tiktok sont fermées") &&
            !l.contains("vues à récupérer") &&
            !l.contains("vues a recuperer") &&
            containsNonInstagramTaskKeyword(clean) &&
            (clean.contains("abonnement sur") ||
              clean.contains("s'abonner sur") ||
              clean.contains("s’abonner sur") ||
              clean.contains("j'aime sur") ||
              clean.contains("j’aime sur") ||
              clean.contains("aimer sur") ||
              clean.contains("liker sur") ||
              clean.contains("regarder sur") ||
              clean.contains("voir sur") ||
              clean.contains("vues sur") ||
              clean.contains("commentaire") ||
              clean.contains("étoile") ||
              clean.contains("etoile") ||
              clean.contains("dépôt") ||
              clean.contains("depot") ||
              clean.contains("suivre sur") ||
              nonInstagramPlatformKeywords.any { clean.contains(it) } ||
              nonFollowTaskKeywords.any { clean.contains(it) })
        }
      }
    if (modalWrongMatch != null) {
      return modalWrongMatch.text?.trim()?.take(40) ?: "Tâche non-Instagram"
    }

    val modalBodyWrongInstruction =
      nodes.firstOrNull { node ->
        val l = node.normalizedLabel()
        node.bounds.top in headerMinTop..(screenHeight * 0.88f).toInt() &&
          (l.contains("confirmez votre étoile") ||
            l.contains("confirmez votre etoile") ||
            l.contains("confirmez votre commentaire") ||
            l.contains("confirme ton commentaire") ||
            l.contains("vérifier mon commentaire") ||
            l.contains("verifier mon commentaire") ||
            l.contains("vérifier mon étoile") ||
            l.contains("verifier mon etoile") ||
            l.contains("ouvrez le dépôt") ||
            l.contains("ouvrez le depot") ||
            l.contains("ouvrez la vidéo") ||
            l.contains("ouvrez la video") ||
            l.contains("ouvre la vidéo") ||
            l.contains("ouvre la video") ||
            l.contains("ouvre tiktok") ||
            l.contains("ouvre youtube") ||
            l.contains("laissez un commentaire") ||
            l.contains("github.com/") ||
            l.contains("tiktok.com/") ||
            l.contains("youtube.com/") ||
            l.contains("youtu.be/") ||
            l.contains("x.com/") ||
            l.contains("twitter.com/") ||
            l.contains("t.me/") ||
            l.contains("twitch.tv/") ||
            l.contains("threads.net/"))
      }
    if (modalBodyWrongInstruction != null) {
      return modalBodyWrongInstruction.text?.trim()?.take(40) ?: "Tâche non-Instagram"
    }

    val modalLinkWrong =
      nodes.firstOrNull { node ->
        val l = node.normalizedLabel()
        node.bounds.top in (screenHeight * 0.34f).toInt()..(screenHeight * 0.78f).toInt() &&
          (l.contains("github.com") ||
            l.contains("tiktok.com") ||
            l.contains("youtube.com") ||
            l.contains("youtu.be") ||
            l.contains("facebook.com") ||
            l.contains("twitter.com") ||
            l.contains("twitch.tv"))
      }
    if (modalLinkWrong != null) {
      return "Lien non-Instagram"
    }
    return null
  }

  fun isVerifyActionLabel(normalized: String): Boolean {
    if (normalized.isEmpty()) return false
    return normalized.contains("vérifier mon abonnement") ||
      normalized.contains("verifier mon abonnement") ||
      normalized.contains("vérifier mon j'aime") ||
      normalized.contains("verifier mon j'aime") ||
      normalized.contains("vérifier mon j’aime") ||
      normalized.contains("verifier mon j’aime") ||
      normalized.contains("vérifier mon like") ||
      normalized.contains("verifier mon like") ||
      normalized.contains("vérifier le like") ||
      normalized.contains("verifier le like") ||
      normalized == "revérifier" ||
      normalized == "reverifier" ||
      normalized.startsWith("revérifier ") ||
      normalized.startsWith("reverifier ") ||
      normalized.contains("verify again") ||
      normalized.contains("vérifier de nouveau") ||
      normalized.contains("verifier de nouveau")
  }

  fun isRetryStartLabel(normalized: String): Boolean {
    if (normalized.isEmpty()) return false
    return normalized == "réessayer" ||
      normalized == "reessayer" ||
      normalized.startsWith("réessayer ") ||
      normalized.startsWith("reessayer ")
  }

  fun hasStartErrorRetryMarkers(nodes: List<UiNodeSnapshot>): Boolean {
    var hasConnexionHint = false
    var hasRetryBtn = false
    for (node in nodes) {
      val l = node.normalizedLabel()
      if (l.contains("impossible de commencer")) return true
      if (l.contains("vérifiez votre connexion") || l.contains("verifiez votre connexion")) {
        hasConnexionHint = true
      }
      if (isRetryStartLabel(l)) {
        hasRetryBtn = true
      }
    }
    return hasConnexionHint && hasRetryBtn
  }

  fun hasTooFastWarningMarkers(nodes: List<UiNodeSnapshot>): Boolean {
    return nodes.any {
      val l = it.normalizedLabel()
      l.contains("un peu trop vite") ||
        l.contains("trop vite") ||
        l.contains("veuillez patienter quelques secondes") ||
        l.contains("puis vérifiez de nouveau") ||
        l.contains("puis verifiez de nouveau") ||
        l.contains("a little too fast") ||
        l.contains("please wait a few seconds") ||
        l == "revérifier" ||
        l == "reverifier"
    }
  }

  fun hasOpenModalWithoutFullToast(nodes: List<UiNodeSnapshot>): Boolean {
    return nodes.any {
      val l = it.normalizedLabel()
      l.contains("confirmez votre abonnement") ||
        l.contains("confirme ton abonnement") ||
        l.contains("vérifier mon abonnement") ||
        l.contains("verifier mon abonnement") ||
        l.contains("confirmez votre j'aime") ||
        l.contains("confirmez votre j’aime") ||
        l.contains("confirme ton j'aime") ||
        l.contains("confirme ton j’aime") ||
        l.contains("confirmez votre like") ||
        l.contains("confirme ton like") ||
        l.contains("vérifier mon j'aime") ||
        l.contains("verifier mon j'aime") ||
        l.contains("vérifier mon j’aime") ||
        l.contains("verifier mon j’aime") ||
        l.contains("vérifier mon like") ||
        l.contains("verifier mon like") ||
        l.contains("vérifier le like") ||
        l.contains("verifier le like") ||
        l.contains("ouvrez la publication et aimez-la") ||
        l.contains("ouvre la publication et aime") ||
        l.contains("ouvre la publication et like") ||
        l.contains("ouvre le profil et abonne-toi") ||
        l.contains("impossible de commencer") ||
        isRetryStartLabel(l) ||
        l == "revérifier" ||
        l == "reverifier" ||
        l.contains("un peu trop vite") ||
        l.contains("annuler la tâche") ||
        l.contains("annuler la tache") ||
        l.contains("garder la tâche") ||
        l.contains("garder la tache") ||
        l.contains("le lien ne fonctionne pas") ||
        l.contains("le lien ne marche pas") ||
        l.contains("le lien n'ouvre pas la bonne page") ||
        l.contains("la tâche se ferme sans récompense") ||
        l.contains("oui, le signaler") ||
        l.contains("tâche suivante") ||
        l.contains("tache suivante") ||
        isNextTaskCountdownLabel(l) ||
        l.contains("c'est noté") ||
        l.contains("c'est note") ||
        l.contains("on vérifie bientôt") ||
        l.contains("on verifie bientot") ||
        l.contains("le lien apparaît une fois") ||
        l.contains("le lien apparait une fois") ||
        l.contains("le lien s'ouvre une fois") ||
        l.contains("le lien s’ouvre une fois") ||
        l.contains("places restantes") ||
        l.contains("termine ou annule d'abord") ||
        l.contains("termine ou annule d’abord") ||
        l.contains("vous avez une autre tâche en cours") ||
        l.contains("vous avez une autre tache en cours") ||
        isOpenOtherTaskLabel(l) ||
        isStartCountdownLabel(l) ||
        isStartActionLabel(l)
    }
  }

  fun hasPrSocialModalMarkers(nodes: List<UiNodeSnapshot>): Boolean {
    if (hasOpenModalWithoutFullToast(nodes)) return true
    return nodes.any {
      val l = it.normalizedLabel()
      l.contains("toutes les places sont prises") ||
        (l == "en vérification") ||
        (l == "en verification") ||
        l.contains("la vérification prend généralement")
    }
  }

  fun hasCancelConfirmationMarkers(nodes: List<UiNodeSnapshot>): Boolean {
    return nodes.any {
      val l = it.normalizedLabel()
      l.contains("garder la tâche") ||
        l.contains("garder la tache") ||
        l.contains("voulez-vous vraiment annuler") ||
        l.contains("annuler cette tâche") ||
        l.contains("annuler cette tache") ||
        l.contains("le lien n'ouvre pas la bonne page") ||
        l.contains("la tâche se ferme sans récompense") ||
        l.contains("la tache se ferme sans recompense") ||
        l.contains("oui, le signaler") ||
        l.contains("keep task")
    }
  }

  fun hasActiveStep4Markers(nodes: List<UiNodeSnapshot>): Boolean {
    return nodes.any {
      val l = it.normalizedLabel()
      l.contains("annuler la tâche") ||
        l.contains("annuler la tache") ||
        l.contains("le lien ne fonctionne pas") ||
        l.contains("le lien ne marche pas") ||
        l.contains("termine ou annule d'abord") ||
        l.contains("termine ou annule d’abord") ||
        l.contains("depuis le compte") ||
        l.contains("confirme ton abonnement") ||
        l.contains("confirme ton j'aime") ||
        l.contains("confirme ton j’aime") ||
        l.contains("confirme ton like") ||
        l.contains("garde le j'aime") ||
        l.contains("garde le suivi") ||
        l.contains("pas de capture") ||
        l == "en cours" ||
        l.startsWith("en cours ·") ||
        l.startsWith("en cours ")
    }
  }

  fun hasTaskFailedOrUnavailableMarkers(nodes: List<UiNodeSnapshot>): Boolean {
    return nodes.any {
      val l = it.normalizedLabel()
      l.contains("toutes les places sont prises") ||
        l.contains("quelqu'un vient de prendre la dernière place") ||
        l.contains("quelqu’un vient de prendre la dernière place") ||
        l.contains("plus de places") ||
        l.contains("no spots left") ||
        l.contains("vérification échouée") ||
        l.contains("verification echouee") ||
        l.contains("vérification a échoué") ||
        l.contains("verification a echoue") ||
        l.contains("échec de la vérification") ||
        l.contains("echec de la verification") ||
        l.contains("verification failed") ||
        l.contains("abonnement non trouvé") ||
        l.contains("abonnement non trouve") ||
        l.contains("abonnement introuvable") ||
        l.contains("abonnement non détecté") ||
        l.contains("abonnement non detecte") ||
        l.contains("j'aime non trouvé") ||
        l.contains("j'aime non trouve") ||
        l.contains("j’aime non trouvé") ||
        l.contains("like non trouvé") ||
        l.contains("like non trouve") ||
        l.contains("like introuvable") ||
        l.contains("like non détecté") ||
        l.contains("like non detecte") ||
        l.contains("like not found") ||
        l.contains("vous n'êtes pas abonné") ||
        l.contains("vous n’êtes pas abonné") ||
        l.contains("vous n'etes pas abonne") ||
        l.contains("impossible de vérifier") ||
        l.contains("impossible de verifier") ||
        l.contains("tâche expirée") ||
        l.contains("tache expiree") ||
        l.contains("tâche annulée") ||
        l.contains("tache annulee") ||
        l.contains("task expired")
    }
  }

  fun hasVerificationSubmittedMarkers(nodes: List<UiNodeSnapshot>): Boolean {
    if (hasTaskFailedOrUnavailableMarkers(nodes)) return false
    return nodes.any {
      val l = it.normalizedLabel()
      l.contains("c'est noté") ||
        l.contains("c'est note") ||
        l.contains("on vérifie bientôt") ||
        l.contains("on verifie bientot") ||
        (l.contains("en attente") && l.contains("on vérifie")) ||
        l.contains("dans 3 à 5 minutes") ||
        l.contains("dans 3 a 5 minutes") ||
        l.contains("prochaine tâche dans") ||
        l.contains("prochaine tache dans") ||
        (l.contains("en vérification") && !l.contains("€") && !l.contains("0,0")) ||
        (l.contains("en verification") && !l.contains("€") && !l.contains("0,0")) ||
        l.contains("la vérification prend généralement") ||
        l.contains("la verification prend generalement") ||
        l.contains("vérification en cours") ||
        l.contains("verification en cours") ||
        l.contains("vérification démarrée") ||
        l.contains("verification demarree") ||
        l.contains("vérification soumise") ||
        l.contains("verification soumise") ||
        l.contains("vérification réussie") ||
        l.contains("verification reussie") ||
        l.contains("vérification terminée") ||
        l.contains("verification terminee") ||
        l.contains("abonnement vérifié") ||
        l.contains("abonnement verifie") ||
        l.contains("abonnement confirmé") ||
        l.contains("abonnement confirme") ||
        l.contains("j'aime vérifié") ||
        l.contains("j'aime verifie") ||
        l.contains("j'aime confirmé") ||
        l.contains("j'aime confirme") ||
        l.contains("tâche vérifiée") ||
        l.contains("tache verifiee") ||
        l.contains("tâche terminée") ||
        l.contains("tache terminee") ||
        l.contains("tâche complétée") ||
        l.contains("tache completee") ||
        l.contains("récompense créditée") ||
        l.contains("recompense creditee") ||
        l.contains("récompense ajoutée") ||
        l.contains("recompense ajoutee") ||
        l.contains("ouvrir « mes tâches") ||
        l.contains("ouvrir mes tâches") ||
        l.contains("ouvrir mes taches") ||
        l.contains("verification usually takes")
    }
  }

  fun isBrowserAddressBarNode(
    node: UiNodeSnapshot,
    screenHeight: Int,
  ): Boolean {
    val id = node.viewIdResourceName?.lowercase().orEmpty()
    if (id.isEmpty()) return false
    val matchesKnownId =
      id.endsWith("url_bar") ||
        id.endsWith("omnibox_text_input") ||
        id.endsWith("location_bar") ||
        id.endsWith("mozac_browser_toolbar_url_view") ||
        id.endsWith("url_bar_title") ||
        id.endsWith("location_bar_edit_text") ||
        id.endsWith("omnibartextinput") ||
        id.endsWith("omnibar_text_input") ||
        id.endsWith("url_field") ||
        id.endsWith("address_bar") ||
        id.endsWith("url_edit")
    if (!matchesKnownId) return false
    if (screenHeight <= 0) return true
    return node.bounds.top < (screenHeight * 0.24f).toInt() ||
      node.bounds.bottom > (screenHeight * 0.82f).toInt()
  }

  fun findBrowserInRecents(
    nodes: List<UiNodeSnapshot>,
    preferredBrowserPackage: String,
    screenWidth: Int,
    screenHeight: Int,
    preferredBrowserLabel: String? = null,
  ): ScreenDecision.TapRecentsBrowserCard? {
    val visible =
      nodes.filter {
        it.isVisibleToUser &&
          it.bounds.isValid() &&
          it.bounds.right > 0 &&
          it.bounds.bottom > 0 &&
          it.bounds.left < screenWidth &&
          it.bounds.top < screenHeight
      }
    if (visible.isEmpty()) return null

    val keywords = AutomationConfig.browserKeywordsForPackage(preferredBrowserPackage, preferredBrowserLabel)
    val fallbackName = AutomationConfig.displayNameForPackage(preferredBrowserPackage)
    val displayName =
      if (fallbackName == "Navigateur" && !preferredBrowserLabel.isNullOrBlank()) {
        preferredBrowserLabel
      } else {
        fallbackName
      }
    val nodeMap = visible.associateBy { it.id }

    val matchingLabels =
      visible.filter { node ->
        val l = node.normalizedLabel()
        val inCenterLane =
          node.bounds.centerX in (screenWidth * 0.14f).toInt()..(screenWidth * 0.86f).toInt() ||
            node.bounds.width >= (screenWidth * 0.35f).toInt()
        val matchesKeyword =
          keywords.any { kw ->
            l == kw ||
              l.startsWith("$kw ") ||
              l.startsWith("$kw,") ||
              l.contains(kw)
          }
        (matchesKeyword ||
          AutomationConfig.isTargetTasksDomain(l) ||
          l.contains("tâches")) &&
          inCenterLane &&
          !l.contains("instagram") &&
          node.bounds.top in (screenHeight * 0.03f).toInt()..(screenHeight * 0.88f).toInt() &&
          node.bounds.height >= (screenHeight * 0.008f).toInt().coerceAtLeast(12)
      }

    val bestLabel =
      matchingLabels.maxByOrNull { node ->
        var score = 50
        val l = node.normalizedLabel()
        val primaryKw = keywords.firstOrNull()
        if (primaryKw != null && l == primaryKw) {
          score += 120
        } else if (keywords.any { l == it }) {
          score += 105
        } else if (keywords.any { l.startsWith("$it ") || l.startsWith("$it,") }) {
          score += 80
        } else if (keywords.any { l.contains(it) }) {
          score += 55
        }
        if (AutomationConfig.isTargetTasksDomain(l)) score += 90
        if (node.bounds.height >= (screenHeight * 0.18f).toInt()) score += 80
        // Prefer card centered horizontally in Recents carousel
        val distFromCenterX = abs(node.bounds.centerX - screenWidth / 2)
        score -= (distFromCenterX * 100 / screenWidth.coerceAtLeast(1))
        score
      } ?: return null

    // Promote to the clickable Recents task card if available
    var cardNode = bestLabel
    var parentId = bestLabel.parentId
    var hops = 0
    while (parentId != null && hops < 4) {
      val parent = nodeMap[parentId] ?: break
      if (
        parent.isClickable &&
          parent.bounds.height >= (screenHeight * 0.22f).toInt() &&
          parent.bounds.width >= (screenWidth * 0.28f).toInt()
      ) {
        cardNode = parent
        break
      }
      parentId = parent.parentId
      hops++
    }

    val tapX = cardNode.bounds.centerX.coerceIn((screenWidth * 0.12f).toInt(), (screenWidth * 0.88f).toInt())
    val tapY =
      if (cardNode.bounds.height >= (screenHeight * 0.22f).toInt()) {
        cardNode.bounds.centerY
      } else {
        // Label sits at top of Recents card; tap down into the app thumbnail area
        (bestLabel.bounds.bottom + (screenHeight * 0.14f).toInt())
          .coerceIn((screenHeight * 0.24f).toInt(), (screenHeight * 0.68f).toInt())
      }

    return ScreenDecision.TapRecentsBrowserCard(
      node = cardNode,
      tapX = tapX,
      tapY = tapY,
      browserName = displayName,
    )
  }

  private fun analyzeInstagramProfile(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): ScreenDecision {
    val hasFollowedActionSheet =
      nodes.any { node ->
        val l = node.normalizedLabel()
        l == "ne plus suivre" ||
          l == "unfollow" ||
          l.contains("ajouter à la liste d'ami") ||
          l.contains("ajouter a la liste d'ami") ||
          l.contains("ajouter aux favoris") ||
          l.contains("add to close friends") ||
          l.contains("mettre en sourdine")
      }
    if (hasFollowedActionSheet) {
      return ScreenDecision.FollowVerified("Menu Suivi(e) ouvert")
    }
    if (looksLikeInstagramFeedScreen(nodes, screenHeight)) {
      detectInstagramAlert(nodes)?.let { alertReason ->
        return ScreenDecision.AlertInstagramBlockedOrLogin(alertReason)
      }
      return ScreenDecision.WaitingForScreen("Fil d'accueil Instagram détecté, attente du profil cible…")
    }
    val suggestionsTop =
      nodes
        .filter {
          val t = it.normalizedText()
          t.startsWith("suggestions") ||
            t.contains("suggestions pour vous") ||
            t.contains("comptes à découvrir") ||
            t.contains("comptes a decouvrir") ||
            t.contains("discover people") ||
            t == "voir tout" ||
            t == "afficher tout" ||
            t == "see all" ||
            t == "comptes similaires" ||
            t.startsWith("suggested")
        }
        .minOfOrNull { it.bounds.top } ?: Int.MAX_VALUE

    val messageRowPreFilter =
      nodes.filter {
        val label = it.normalizedLabel()
        (label == "envoyer un message" ||
          label == "message" ||
          label == "contacter" ||
          label == "e-mail") &&
          it.bounds.top in (screenHeight * 0.16f).toInt()..minOf((screenHeight * 0.86f).toInt(), suggestionsTop)
      }
    val msgRowTol = (screenHeight * 0.025f).toInt()
    fun onMessageActionRow(node: UiNodeSnapshot): Boolean =
      messageRowPreFilter.any { msg -> abs(node.bounds.centerY - msg.bounds.centerY) <= msgRowTol }

    val singularStatWithCountRegex = Regex("""^\d[\d\s.,]*\s*(?:publication|post|abonné|abonne|abonnement|suivi|following)\b""")
    val primaryStatsNodes =
      nodes.filter {
        val t = it.normalizedText()
        !onMessageActionRow(it) &&
          it.bounds.top in (screenHeight * 0.08f).toInt()..(screenHeight * 0.44f).toInt() &&
          (t == "publications" ||
            t.endsWith("publications") ||
            t == "publication" ||
            t == "followers" ||
            t.endsWith("followers") ||
            t == "posts" ||
            t.endsWith(" posts") ||
            t.endsWith(" following") ||
            t == "suivi(e)s" ||
            t.endsWith("suivi(e)s") ||
            t == "suivis" ||
            t.endsWith(" suivi(e)s") ||
            t.endsWith(" suivis") ||
            t == "abonnés" ||
            t.endsWith("abonnés") ||
            t == "abonnes" ||
            t.endsWith("abonnes") ||
            t == "abonnements" ||
            t.endsWith("abonnements") ||
            t == "abonnement" ||
            singularStatWithCountRegex.containsMatchIn(t))
      }

    // Include OCR-truncated or singular stats labels like "suivi(e)", "following", or "abonné" ONLY if horizontally aligned with real stats columns.
    val statsRowNodes =
      if (primaryStatsNodes.isEmpty()) {
        emptyList()
      } else {
        val statRowTol = (screenHeight * 0.030f).toInt()
        nodes.filter { node ->
          if (node in primaryStatsNodes) return@filter true
          if (onMessageActionRow(node)) return@filter false
          val t = node.normalizedText()
          val truncatedStat =
            t == "following" ||
              t == "suivi(e)" ||
              t == "suivi (e)" ||
              t == "suivi" ||
              t == "abonné" ||
              t == "abonne" ||
              t == "abonné(e)" ||
              t == "abonne(e)" ||
              t == "abonnement" ||
              t == "publication" ||
              t == "post"
          truncatedStat &&
            primaryStatsNodes.any { stat -> abs(node.bounds.centerY - stat.bounds.centerY) <= statRowTol }
        }
      }

    val statsBottom =
      statsRowNodes.maxOfOrNull { it.bounds.bottom } ?: (screenHeight * 0.18f).toInt()

    val minFollowTop =
      if (statsRowNodes.isNotEmpty()) {
        (statsBottom + (screenHeight * 0.004f).toInt()).coerceAtLeast((screenHeight * 0.16f).toInt())
      } else {
        (screenHeight * 0.16f).toInt()
      }
    val preMsgMaxBottom = minOf((screenHeight * 0.86f).toInt(), suggestionsTop)
    val minBtnHeight = (screenHeight * 0.010f).toInt().coerceAtLeast(14)

    val messageRowNodes =
      messageRowPreFilter.filter {
        it.bounds.top >= minFollowTop &&
          it.bounds.bottom <= preMsgMaxBottom
      }

    // If "Envoyer un message" / "Contacter" is present, the primary Follow/Followed button is on that EXACT row,
    // never inside suggestion cards lower down on the page.
    val rowClampBottom =
      messageRowNodes.maxOfOrNull {
        it.bounds.bottom + (screenHeight * 0.022f).toInt()
      }
    val maxFollowBottom =
      if (rowClampBottom != null) minOf(preMsgMaxBottom, rowClampBottom) else preMsgMaxBottom

    val nodeMap = nodes.associateBy { it.id }

    fun promoteToButtonContainer(matched: UiNodeSnapshot): UiNodeSnapshot {
      var target = matched
      var parentId = matched.parentId
      var hops = 0
      while (parentId != null && hops < 3) {
        val parent = nodeMap[parentId] ?: break
        if (
          parent.isClickable &&
            parent.bounds.left < (screenWidth * 0.64f).toInt() &&
            parent.bounds.width >= (screenWidth * 0.16f).toInt() &&
            parent.bounds.height in minBtnHeight..(screenHeight * 0.11f).toInt()
        ) {
          target = parent
          break
        }
        parentId = parent.parentId
        hops++
      }
      return target
    }

    fun overlapsStatsRow(node: UiNodeSnapshot): Boolean {
      if (statsRowNodes.isEmpty()) return false
      val rowTol = (screenHeight * 0.018f).toInt()
      return statsRowNodes.any { stat ->
        abs(node.bounds.centerY - stat.bounds.centerY) <= rowTol
      } && messageRowNodes.none { msg ->
        abs(node.bounds.centerY - msg.bounds.centerY) <= (screenHeight * 0.022f).toInt()
      }
    }

    // Step 5/6: Locate both Follow candidates and Followed candidates in header before deciding,
    // so an unclicked primary "Suivre" / "S'abonner" button is never skipped by a weak/non-button text match.
    val followCandidates =
      nodes
        .filter { node ->
          val t = node.normalizedText()
          val d = node.normalizedDesc()
          val tClean = t.replace(trailingChevronRegex, "").trim()
          val dClean = d.replace(trailingChevronRegex, "").trim()
          val isFollowText =
            tClean == "suivre" ||
              tClean == "follow" ||
              isSabonnerFollowText(tClean) ||
              tClean == "suivre en retour" ||
              tClean == "s'abonner en retour" ||
              tClean == "s’abonner en retour" ||
              tClean == "follow back" ||
              dClean == "suivre" ||
              dClean == "follow" ||
              isSabonnerFollowText(dClean) ||
              dClean == "suivre en retour" ||
              dClean == "s'abonner en retour" ||
              dClean == "s’abonner en retour" ||
              dClean == "follow back" ||
              (d.startsWith("suivre ") && d.length <= 80 && !d.contains("avec") && !d.contains("par")) ||
              (d.startsWith("follow ") && d.length <= 80 && !d.contains("followed by") && !d.contains("followers")) ||
              (d.startsWith("s'abonner ") && d.length <= 80 && !d.contains("avec")) ||
              (d.startsWith("sabonner ") && d.length <= 80) ||
              (tClean.startsWith("suivre ") && tClean.length <= 48 && !tClean.contains("avec") && !tClean.contains("par") && !tClean.contains("personnes")) ||
              (tClean.startsWith("follow ") && tClean.length <= 48 && !tClean.contains("followed by") && !tClean.contains("followers")) ||
              (tClean.startsWith("s'abonner ") && tClean.length <= 48 && !tClean.contains("avec"))
          val minWidth = (screenWidth * 0.045f).toInt()

          isFollowText &&
            !overlapsStatsRow(node) &&
            node.bounds.top >= minFollowTop &&
            node.bounds.bottom <= maxFollowBottom &&
            node.bounds.left < (screenWidth * 0.64f).toInt() &&
            node.bounds.width >= minWidth &&
            node.bounds.height in minBtnHeight..(screenHeight * 0.10f).toInt()
        }
        .map { matched ->
          val container = promoteToButtonContainer(matched)
          val matchedLabel = matched.text ?: matched.contentDescription
          if (container.id != matched.id && container.text.isNullOrBlank() && container.contentDescription.isNullOrBlank()) {
            container.copy(text = matchedLabel)
          } else {
            container
          }
        }

    val bestFollow =
      followCandidates.maxByOrNull { scoreProfileHeaderButton(it, messageRowNodes, screenWidth, screenHeight) }

    val hasProfileLayout = statsRowNodes.isNotEmpty() || messageRowNodes.isNotEmpty()
    val followedCandidates =
      nodes
        .filter { node ->
          val t = node.normalizedText()
          val d = node.normalizedDesc()
          val matchesFollowed = isFollowedButtonLabel(t) || isFollowedButtonLabel(d)
          val minWidth = (screenWidth * 0.045f).toInt()
          matchesFollowed &&
            !overlapsStatsRow(node) &&
            node.bounds.top >= minFollowTop &&
            node.bounds.bottom <= maxFollowBottom &&
            node.bounds.left < (screenWidth * 0.64f).toInt() &&
            node.bounds.width >= minWidth &&
            node.bounds.height in minBtnHeight..(screenHeight * 0.10f).toInt()
        }
        .map { matched ->
          val container = promoteToButtonContainer(matched)
          val matchedLabel = matched.text ?: matched.contentDescription
          if (container.id != matched.id && container.text.isNullOrBlank() && container.contentDescription.isNullOrBlank()) {
            container.copy(text = matchedLabel)
          } else {
            container
          }
        }
        .filter { candidate ->
          // Guard against stray non-button text ("Following" in stats or "Suivi" in bio) masquerading as Followed:
          // for OCR lines, require real profile layout + alignment with Message row or clear gap below statsBottom.
          val alignedWithMsg =
            messageRowNodes.any { msg ->
              abs(candidate.bounds.centerY - msg.bounds.centerY) <= (screenHeight * 0.025f).toInt()
            }
          val clearBelowStats =
            statsRowNodes.isNotEmpty() &&
              candidate.bounds.top >= statsBottom + (screenHeight * 0.022f).toInt()
          if (candidate.className == "ocr.Line") {
            hasProfileLayout && (alignedWithMsg || clearBelowStats)
          } else {
            val isExplicitButton =
              candidate.isClickable ||
                candidate.className?.contains("Button", ignoreCase = true) == true
            alignedWithMsg ||
              (hasProfileLayout && clearBelowStats) ||
              (isExplicitButton && (hasProfileLayout || candidate.bounds.width >= (screenWidth * 0.22f).toInt()))
          }
        }

    val bestFollowed =
      followedCandidates.maxByOrNull { scoreProfileHeaderButton(it, messageRowNodes, screenWidth, screenHeight) }

    if (bestFollowed != null &&
      messageRowNodes.any { msg ->
        abs(bestFollowed.bounds.centerY - msg.bounds.centerY) <= (screenHeight * 0.028f).toInt().coerceAtLeast(24)
      }
    ) {
      return ScreenDecision.FollowVerified(
        matchedLabel = bestFollowed.text ?: bestFollowed.contentDescription ?: "Abonné",
      )
    }

    if (bestFollow != null) {
      val confidence = scoreProfileHeaderButton(bestFollow, messageRowNodes, screenWidth, screenHeight)
      return ScreenDecision.TapFollowButton(
        node = bestFollow,
        tapX = bestFollow.bounds.centerX,
        tapY = bestFollow.bounds.centerY,
        confidence = confidence,
      )
    }

    if (bestFollowed != null) {
      return ScreenDecision.FollowVerified(
        matchedLabel = bestFollowed.text ?: bestFollowed.contentDescription ?: "Abonné",
      )
    }

    detectInstagramAlert(nodes)?.let { alertReason ->
      return ScreenDecision.AlertInstagramBlockedOrLogin(alertReason)
    }

    return ScreenDecision.WaitingForScreen("Bouton « Suivre » du profil non encore visible…")
  }

  private fun isLikedButtonLabel(normalized: String): Boolean {
    if (normalized.isEmpty() || normalized.length > 48) return false
    return normalized == "je n'aime plus" ||
      normalized == "je n’aime plus" ||
      normalized == "ne plus aimer" ||
      normalized == "unlike" ||
      normalized == "liked" ||
      normalized == "aimé" ||
      normalized == "aimée" ||
      normalized == "remove like" ||
      normalized.startsWith("je n'aime plus ") ||
      normalized.startsWith("je n’aime plus ") ||
      normalized.startsWith("unlike ")
  }

  fun hasInstagramMediaStructure(nodes: List<UiNodeSnapshot>, screenHeight: Int): Boolean {
    return nodes.any { node ->
      if (!node.isVisibleToUser) return@any false
      val l = node.normalizedLabel()
      l == "reels" ||
        l == "j'aime" ||
        l == "j’aime" ||
        l == "like" ||
        l.contains("mentions j'aime") ||
        l.contains("mentions j’aime") ||
        l.contains("commenter") ||
        l.contains("commentaire") ||
        l.contains("ajouter un commentaire") ||
        l.contains("add a comment") ||
        l.contains("partager") ||
        l.contains("share") ||
        l.contains("envoyer") ||
        l.contains("répondre") ||
        l == "suivre" ||
        l == "follow" ||
        isSabonnerFollowText(l) ||
        l == "plus d'options" ||
        l == "more options" ||
        l == "enregistrer" ||
        l == "save" ||
        ((node.bounds.top < (screenHeight * 0.20f).toInt() || node.bounds.bottom > (screenHeight * 0.84f).toInt()) &&
          (l.contains("instagram.com/p/") || l.contains("instagram.com/reel/") || l.contains("instagram.com/tv/"))) ||
        (l == "accueil" && node.bounds.top >= (screenHeight * 0.80f).toInt()) ||
        (l == "publications" && node.bounds.top < (screenHeight * 0.45f).toInt())
    }
  }

  private fun analyzeInstagramMediaLikeScreen(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    isInstagramApp: Boolean,
  ): ScreenDecision {
    val minHeartTop = (screenHeight * 0.14f).toInt()
    val maxHeartBottom = (screenHeight * 0.92f).toInt()
    val minHeartSize = (screenHeight * 0.012f).toInt().coerceAtLeast(16)
    val nodeMap = nodes.associateBy { it.id }

    // 1. Check if post/reel is already Liked via Accessibility label ("Je n'aime plus", "Unlike", etc.)
    val likedNode =
      nodes.firstOrNull { node ->
        val t = node.normalizedText()
        val d = node.normalizedDesc()
        (isLikedButtonLabel(t) || isLikedButtonLabel(d)) &&
          node.bounds.top in minHeartTop..maxHeartBottom &&
          node.bounds.height >= minHeartSize
      }
    if (likedNode != null) {
      return ScreenDecision.LikeVerified(
        matchedLabel = likedNode.contentDescription ?: likedNode.text ?: "Je n'aime plus",
      )
    }

    detectInstagramAlert(nodes)?.let { alertReason ->
      return ScreenDecision.AlertInstagramBlockedOrLogin(alertReason)
    }

    fun hasClickableAncestor(node: UiNodeSnapshot, maxHops: Int = 4): Boolean {
      if (node.isClickable) return true
      var parentId = node.parentId
      var hops = 0
      while (parentId != null && hops < maxHops) {
        val parent = nodeMap[parentId] ?: break
        if (parent.isClickable && parent.bounds.width <= (screenWidth * 0.40f).toInt() && parent.bounds.height <= (screenHeight * 0.16f).toInt()) {
          return true
        }
        parentId = parent.parentId
        hops++
      }
      return false
    }

    // 2. Check for an explicit unliked Heart icon ("J'aime", "Aimer", "Like") — never matching Follow/Comment/Count!
    val unlikedHeartCandidates =
      nodes.filter { node ->
        val t = node.normalizedText()
        val d = node.normalizedDesc()
        fun isPureLikeLabel(s: String): Boolean {
          if (s.isEmpty() || s.length > 36) return false
          if (s.any { it.isDigit() }) return false
          if (
            s.contains("mention") ||
              s.contains("personne") ||
              s.contains("abonner") ||
              s.contains("suivre") ||
              s.contains("follow") ||
              s.contains("comment") ||
              s.contains("partager") ||
              s.contains("share") ||
              s.contains("repost") ||
              s.contains("plus") ||
              s.contains("avec") ||
              s.contains("par") ||
              s.contains("unlike") ||
              s.contains("je n'aime")
          ) {
            return false
          }
          return s == "j'aime" ||
            s == "aimer" ||
            s == "like" ||
            s == "aimer la publication" ||
            s == "aimer ce reel" ||
            s == "like post" ||
            s == "like reel"
        }

        val matchesLabel = isPureLikeLabel(d) || isPureLikeLabel(t)
        // On mobile Web (Brave/Chrome), React SVG heart buttons sometimes omit clickable=true in Accessibility even when tappable by coordinate.
        val hasClickableTarget = hasClickableAncestor(node) || (!isInstagramApp && isPureLikeLabel(d))
        matchesLabel &&
          hasClickableTarget &&
          node.className != "ocr.Line" &&
          node.bounds.top in minHeartTop..maxHeartBottom &&
          node.bounds.width <= (screenWidth * 0.35f).toInt() &&
          node.bounds.height in minHeartSize..(screenHeight * 0.14f).toInt()
      }

    val explicitHeart =
      unlikedHeartCandidates
        .map { matched ->
          var target = matched
          var parentId = matched.parentId
          var hops = 0
          while (!target.isClickable && parentId != null && hops < 4) {
            val parent = nodeMap[parentId] ?: break
            if (parent.isClickable && parent.bounds.width <= (screenWidth * 0.35f).toInt() && parent.bounds.height <= (screenHeight * 0.14f).toInt()) {
              target = parent
              break
            }
            parentId = parent.parentId
            hops++
          }
          target
        }
        .maxByOrNull { node ->
          var score = 0
          if (node.normalizedDesc().isNotEmpty()) score += 50
          if (node.isClickable) score += 30
          if (node.bounds.left >= (screenWidth * 0.72f).toInt() || node.bounds.left < (screenWidth * 0.32f).toInt()) score += 20
          score
        }

    if (explicitHeart != null) {
      return ScreenDecision.TapLikeButton(
        node = explicitHeart,
        tapX = explicitHeart.bounds.centerX,
        tapY = explicitHeart.bounds.centerY,
        useDoubleTap = false,
      )
    }

    // 2b. On Web, check if Commenter/Comment is already visible and an unlabeled compact heart icon sits immediately to its left on the same row.
    if (!isInstagramApp) {
      val commentBtn =
        nodes.firstOrNull { node ->
          val l = node.normalizedLabel()
          (l == "commenter" || l == "comment" || l == "ajouter un commentaire") &&
            node.bounds.top in minHeartTop..maxHeartBottom &&
            node.bounds.left in (screenWidth * 0.08f).toInt()..(screenWidth * 0.45f).toInt() &&
            node.bounds.height in minHeartSize..(screenHeight * 0.12f).toInt()
        }
      if (commentBtn != null) {
        val adjacentHeartNode =
          nodes
            .filter { node ->
              node.id != commentBtn.id &&
                node.className != "ocr.Line" &&
                node.normalizedLabel().isEmpty() &&
                node.bounds.right <= commentBtn.bounds.left + 8 &&
                node.bounds.left >= 0 &&
                node.bounds.width in minHeartSize..(screenWidth * 0.18f).toInt() &&
                node.bounds.height in minHeartSize..(screenHeight * 0.12f).toInt() &&
                abs(node.bounds.centerY - commentBtn.bounds.centerY) <= (screenHeight * 0.035f).toInt()
            }
            .maxByOrNull { (if (it.isClickable) 50 else 0) + it.bounds.left }
        if (adjacentHeartNode != null) {
          return ScreenDecision.TapLikeButton(
            node = adjacentHeartNode,
            tapX = adjacentHeartNode.bounds.centerX,
            tapY = adjacentHeartNode.bounds.centerY,
            useDoubleTap = false,
          )
        }
      }
    }

    // 3. Fallback when Post/Reel UI is loaded:
    // - Native Instagram / IG Lite: Double-tap media center safely
    // - Web Instagram (Brave/Chrome): Double-tap does NOT work -> scroll down smoothly to reveal the small Heart button!
    val mediaReady = hasInstagramMediaStructure(nodes, screenHeight) || (isInstagramApp && nodes.size >= 4)
    if (mediaReady) {
      if (!isInstagramApp) {
        return ScreenDecision.ScrollToFindLikeHeart("Défilement sur la page pour afficher le cœur « J'aime »…")
      }
      val tapX = (screenWidth * 0.45f).toInt()
      val tapY = (screenHeight * 0.40f).toInt()
      val mediaSynthNode =
        UiNodeSnapshot(
          id = 19_995,
          parentId = null,
          viewIdResourceName = null,
          className = "instagram.MediaCanvas",
          text = "MediaDoubleTap",
          contentDescription = null,
          bounds = NodeBounds((screenWidth * 0.12f).toInt(), (screenHeight * 0.22f).toInt(), (screenWidth * 0.80f).toInt(), (screenHeight * 0.62f).toInt()),
          isClickable = true,
          isVisibleToUser = true,
          isEnabled = true,
          depth = 1,
        )
      return ScreenDecision.TapLikeButton(
        node = mediaSynthNode,
        tapX = tapX,
        tapY = tapY,
        useDoubleTap = true,
      )
    }

    return ScreenDecision.WaitingForScreen("Chargement de la publication Instagram…")
  }

  fun hasInstagramProfileStructure(
    nodes: List<UiNodeSnapshot>,
    screenHeight: Int,
  ): Boolean {
    return nodes.any { node ->
      if (!node.isVisibleToUser) return@any false
      val l = node.normalizedLabel()
      val inUpperProfile = node.bounds.top in (screenHeight * 0.08f).toInt()..(screenHeight * 0.72f).toInt()
      if (!inUpperProfile) return@any false
      l == "publications" ||
        l.endsWith("publications") ||
        l == "posts" ||
        l.endsWith(" posts") ||
        l == "followers" ||
        l.endsWith("followers") ||
        l == "suivi(e)s" ||
        l.endsWith("suivi(e)s") ||
        l == "abonnés" ||
        l.endsWith("abonnés") ||
        l == "abonnes" ||
        l.endsWith("abonnes") ||
        l == "abonnements" ||
        l.endsWith("abonnements") ||
        l.endsWith(" following") ||
        l == "envoyer un message" ||
        l.startsWith("envoyer un message") ||
        l == "message" ||
        l == "contacter" ||
        l == "highlights" ||
        l == "à la une" ||
        l.contains("personnes suivent")
    }
  }

  fun looksLikeInstagramFeedScreen(
    nodes: List<UiNodeSnapshot>,
    screenHeight: Int,
  ): Boolean {
    if (hasInstagramProfileStructure(nodes, screenHeight)) return false
    val hasFeedHeader =
      nodes.any {
        val l = it.normalizedLabel()
        (l == "instagram" || l == "pour vous" || l == "for you" || l == "abonnements" || l == "following") &&
          it.bounds.top < (screenHeight * 0.16f).toInt()
      }
    val hasCommentPrompt =
      nodes.any {
        val l = it.normalizedLabel()
        l.contains("commentaire") || l.contains("comment") || l.contains("mentions j'aime") || l.contains("mentions j’aime")
      }
    val hasBottomReelsTab =
      nodes.any {
        val l = it.normalizedLabel()
        (l == "reels" || l == "accueil" || l == "home") && it.bounds.top >= (screenHeight * 0.80f).toInt()
      }
    return (hasFeedHeader && hasBottomReelsTab) || (hasCommentPrompt && hasBottomReelsTab)
  }

  fun containsExpectedInstagramHandle(
    nodes: List<UiNodeSnapshot>,
    expectedHandle: String?,
    screenHeight: Int,
  ): Boolean {
    val cleanExpected = expectedHandle?.trim()?.removePrefix("@")?.lowercase()?.takeIf { it.length >= 2 } ?: return false
    return nodes.any { node ->
      if (!node.isVisibleToUser || node.bounds.top > (screenHeight * 0.55f).toInt()) return@any false
      val norm = node.normalizedLabel()
      norm == cleanExpected ||
        norm == "@$cleanExpected" ||
        norm.contains("instagram.com/$cleanExpected") ||
        norm.contains("@$cleanExpected") ||
        norm.split(' ', '\n', ',', '·').any { token -> token.removePrefix("@") == cleanExpected }
    }
  }

  private val nonHandleUiTokens =
    setOf(
      "instagram",
      "accueil",
      "home",
      "explorer",
      "explore",
      "reels",
      "messages",
      "message",
      "notifications",
      "notification",
      "rechercher",
      "search",
      "profil",
      "profile",
      "suivre",
      "follow",
      "s'abonner",
      "suivi",
      "suivie",
      "suivis",
      "abonne",
      "abonné",
      "abonnes",
      "abonnés",
      "abonnement",
      "abonnements",
      "publications",
      "publication",
      "posts",
      "post",
      "followers",
      "following",
      "contacter",
      "partager",
      "options",
      "menu",
      "retour",
      "back",
      "fermer",
      "close",
      "modifier",
      "annuler",
      "suivant",
      "precedent",
      "précédent",
      "envoyer",
      "appeler",
      "email",
      "itineraire",
      "itinéraire",
      "reserver",
      "réserver",
      "boutique",
      "shop",
      "story",
      "stories",
      "note",
      "notes",
      "live",
      "direct",
      "activite",
      "activité",
      "verifie",
      "vérifié",
      "verified",
      "officiel",
      "official",
      "suggestions",
      "voir",
      "tout",
      "plus",
      "charger",
      "chargement",
    )

  fun detectVisibleInstagramHandle(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): String? {
    val handleRegex = Regex("""^[a-z0-9._]{2,30}$""")
    val minY = (screenHeight * 0.03f).toInt()
    val maxY = (screenHeight * 0.36f).toInt()
    val explicitHandle =
      nodes
        .asSequence()
        .filter {
          it.isVisibleToUser &&
            it.bounds.top in minY..maxY &&
            it.bounds.left < (screenWidth * 0.72f).toInt()
        }
        .mapNotNull { node ->
          val raw = normalize(node.text ?: node.contentDescription)
          when {
            raw.contains("instagram.com/") -> {
              raw.substringAfter("instagram.com/")
                .substringBefore("?")
                .substringBefore("/")
                .removePrefix("@")
                .trim()
                .takeIf { handleRegex.matches(it) && it !in nonHandleUiTokens && it.any { c -> c.isLetter() } }
            }
            raw.startsWith("@") -> {
              raw.removePrefix("@").trim()
                .takeIf { handleRegex.matches(it) && it !in nonHandleUiTokens && it.any { c -> c.isLetter() } }
            }
            else -> null
          }
        }
        .firstOrNull()
    if (explicitHandle != null) return explicitHandle

    val topHeaderMaxY = (screenHeight * 0.15f).toInt()
    return nodes
      .asSequence()
      .filter {
        it.isVisibleToUser &&
          !it.text.isNullOrBlank() &&
          it.bounds.top in minY..topHeaderMaxY &&
          it.bounds.left < (screenWidth * 0.72f).toInt()
      }
      .mapNotNull { node ->
        val raw = normalize(node.text).removePrefix("@").trim()
        raw.takeIf { handleRegex.matches(it) && it !in nonHandleUiTokens && it.any { c -> c.isLetter() } }
      }
      .firstOrNull()
  }

  private val trailingChevronRegex = Regex("""[\s]*[v⌄▾▼^>✓✔·•~]+$""")
  private val followedButtonTokens =
    setOf(
      "abonné",
      "abonne",
      "abonnée",
      "abonnee",
      "abonné(e)",
      "abonne(e)",
      "abonné (e)",
      "abonne (e)",
      "suivi(e)",
      "suivi (e)",
      "suivi(c)",
      "suivile)",
      "suivie(e)",
      "suivie",
      "suivi",
      "followed",
      "following",
      "demandé",
      "demande",
      "demandé(e)",
      "demande(e)",
      "requested",
    )

  fun isFollowedButtonLabel(normalized: String): Boolean {
    if (normalized.isEmpty() || normalized.length > 36) return false
    val cleaned =
      normalized
        .replace(trailingChevronRegex, "")
        .replace(Regex("""\s*([()])\s*"""), "$1")
        .trim()
    if (cleaned in followedButtonTokens) return true
    return cleaned.startsWith("suivi(e) ") ||
      cleaned.startsWith("following ") ||
      cleaned.startsWith("followed ") ||
      cleaned.startsWith("abonné(e) ") ||
      cleaned.startsWith("abonne(e) ")
  }

  private fun scoreProfileHeaderButton(
    candidate: UiNodeSnapshot,
    messageRowNodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): Int {
    var score = 50
    val norm = candidate.normalizedText().ifEmpty { candidate.normalizedDesc() }.replace(trailingChevronRegex, "").trim()
    if (
      norm == "suivre" ||
        norm == "follow" ||
        norm == "suivre en retour" ||
        norm == "follow back" ||
        isFollowedButtonLabel(norm)
    ) {
      score += 320
    } else if (isSabonnerFollowText(norm)) {
      score += 300
    }
    if (candidate.isClickable) score += 25
    if (candidate.bounds.left < (screenWidth * 0.48f).toInt()) score += 40
    if (candidate.bounds.width >= (screenWidth * 0.52f).toInt()) score += 80
    val rowTolerance = (screenHeight * 0.022f).toInt().coerceAtLeast(24)
    val alignedWithMessage =
      messageRowNodes.any { msg ->
        abs(candidate.bounds.centerY - msg.bounds.centerY) <= maxOf(candidate.bounds.height, rowTolerance)
      }
    if (alignedWithMessage) score += 150
    score -= (candidate.bounds.top * 100 / screenHeight.coerceAtLeast(1))
    return score
  }

  private fun analyzeBrowserScreen(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    hasFollowedCurrentTask: Boolean,
    expectedStage: TaskEventStage? = null,
    fallbackTaskType: InstagramTaskType = InstagramTaskType.FOLLOW_ACCOUNT,
    ignoreFullTaskToast: Boolean = false,
  ): ScreenDecision {
    val urlBar =
      nodes.firstOrNull { isBrowserAddressBarNode(it, screenHeight) }

    val urlText = urlBar?.normalizedText().orEmpty()
    val hasPrSocialContent =
      hasOpenModalWithoutFullToast(nodes) ||
        nodes.any {
          val l = it.normalizedLabel()
          l.contains("abonnement sur instagram") ||
            l.contains("s'abonner sur instag") ||
            l.contains("s’abonner sur instag") ||
            l.contains("j'aime sur instag") ||
            l.contains("j’aime sur instag") ||
            l.contains("aimer sur instag") ||
            l.contains("liker sur instag") ||
            l.contains("ouvrez le profil et suivez-le") ||
            l.contains("ouvre le profil et abonne-toi") ||
            l.contains("ouvrez la publication et aimez-la") ||
            l.contains("ouvre la publication et like") ||
            l.contains("les mieux payées") ||
            l.contains("meilleure récompense") ||
            l.contains("meilleure recompense") ||
            l.contains("toutes les places sont prises") ||
            AutomationConfig.isTargetTasksDomain(l) ||
            l.contains(".social/tasks")
        }

    val isOnInstagramDomain =
      !hasPrSocialContent &&
        (urlText.contains("instagram.com") ||
          urlText.contains("ig.me") ||
          urlText.contains("l.instagram") ||
          nodes.any {
            it.bounds.top < (screenHeight * 0.16f).toInt() &&
              (it.normalizedText().contains("instagram.com") ||
                it.normalizedText().contains("ig.me"))
          })

    // While loading an Instagram link inside the browser (before Follow/Like is done), NEVER redirect back to tasks URL!
    if (isOnInstagramDomain && !hasFollowedCurrentTask) {
      return ScreenDecision.WaitingForScreen("Ouverture d'Instagram en cours…")
    }

    if (urlText.isNotEmpty() && !AutomationConfig.isTargetTasksDomain(urlText) && !hasPrSocialContent) {
      return ScreenDecision.NavigateToTasksUrl(urlBar)
    }

    val modalTaskType = detectModalTaskType(nodes) ?: fallbackTaskType
    val targetHandle =
      if (modalTaskType == InstagramTaskType.LIKE_POST) null
      else extractTargetHandle(nodes, screenHeight, screenWidth)
    val rewardUsd = extractRewardUsd(nodes, screenHeight)

    // 0. Guard against accidental "Annuler la tâche ?" confirmation modal -> click "Garder la tâche" and never cancel!
    if (hasCancelConfirmationMarkers(nodes)) {
      val keepButton =
        findPrimaryActionButton(nodes, screenWidth, screenHeight) { label ->
          label.contains("garder la tâche") ||
            label.contains("garder la tache") ||
            label.contains("keep task")
        }
      if (keepButton != null) {
        return ScreenDecision.TapKeepTask(
          node = keepButton,
          tapX = keepButton.bounds.centerX,
          tapY = keepButton.bounds.centerY,
        )
      }
      return ScreenDecision.WaitingForScreen("Confirmation d'annulation détectée — maintien de la tâche…")
    }

    // 0b. Guard against accidental TikTok / YouTube / GitHub / Comment / non-IG modal -> dismiss immediately!
    val wrongTaskLabel = hasNonInstagramTaskModal(nodes, screenHeight, screenWidth)
    if (wrongTaskLabel != null) {
      val closeBtn = findModalCloseButton(nodes, screenWidth, screenHeight)
      return ScreenDecision.DismissWrongTaskModal(
        node = closeBtn,
        tapX = closeBtn?.bounds?.centerX ?: (screenWidth * 0.90f).toInt(),
        tapY = closeBtn?.bounds?.centerY ?: (screenHeight * 0.36f).toInt(),
        detectedLabel = wrongTaskLabel,
      )
    }

    // 0c. Guard against "Vous avez une autre tâche en cours" modal -> tap "Ouvrir l'autre tâche" immediately!
    val openOtherTaskButton =
      findPrimaryActionButton(nodes, screenWidth, screenHeight, requireEnabled = true) { label ->
        isOpenOtherTaskLabel(label)
      }
    if (openOtherTaskButton != null) {
      return ScreenDecision.TapOpenOtherTask(
        node = openOtherTaskButton,
        tapX = openOtherTaskButton.bounds.centerX,
        tapY = openOtherTaskButton.bounds.centerY,
      )
    }
    if (hasOtherTaskInProgressMarkers(nodes)) {
      return ScreenDecision.WaitingForScreen("Autre tâche en cours — recherche de « Ouvrir l'autre tâche »…")
    }

    // 1. Special Case: "Toutes les places sont prises" or failed/expired task
    val hasNoSpotsOrFailed = !ignoreFullTaskToast && hasTaskFailedOrUnavailableMarkers(nodes)

    val nextTaskButton =
      findPrimaryActionButton(nodes, screenWidth, screenHeight) { label ->
        isNextTaskActionLabel(label)
      }
    val countdownNextTaskButton =
      findPrimaryActionButton(nodes, screenWidth, screenHeight) { label ->
        isNextTaskCountdownLabel(label)
      }
    val nextOrCountdownButton = nextTaskButton ?: countdownNextTaskButton

    if (hasNoSpotsOrFailed) {
      if (nextTaskButton != null) {
        return ScreenDecision.TapNextTaskImmediate(
          node = nextTaskButton,
          tapX = nextTaskButton.bounds.centerX,
          tapY = nextTaskButton.bounds.centerY,
        )
      }
      val modalStillOpen = hasOpenModalWithoutFullToast(nodes)
      val closeBtn =
        if (modalStillOpen) findModalCloseButton(nodes, screenWidth, screenHeight) else null
      return ScreenDecision.DismissFullTaskNotice(
        closeNode = closeBtn,
        tapX = closeBtn?.bounds?.centerX ?: (screenWidth * 0.92f).toInt(),
        tapY = closeBtn?.bounds?.centerY ?: (screenHeight * 0.36f).toInt(),
        hasOpenModal = modalStillOpen,
      )
    }

    // 2. Step 8 / Step 7 / Step 4 / Step 3 / Step 2 evaluation — strictly gated when expectedStage is set!
    val tooFastDetected = hasTooFastWarningMarkers(nodes)
    val verifyButton =
      findPrimaryActionButton(nodes, screenWidth, screenHeight, requireEnabled = true) { label ->
        isVerifyActionLabel(label)
      }
    val disabledVerifyButton =
      findPrimaryActionButton(nodes, screenWidth, screenHeight, requireEnabled = false) { label ->
        isVerifyActionLabel(label)
      }

    val isVerificationSubmitted = !tooFastDetected && hasVerificationSubmittedMarkers(nodes)
    val hasExplicitStep3Markers =
      nodes.any {
        val l = it.normalizedLabel()
        l.contains("le lien apparaît une fois") ||
          l.contains("le lien apparait une fois") ||
          l.contains("le lien s'ouvre une fois") ||
          l.contains("le lien s’ouvre une fois") ||
          l.contains("places restantes")
      }
    val isStep4ActiveMarkers = hasActiveStep4Markers(nodes)
    val step4LinkCandidate =
      findProfileLinkNode(
        nodes = nodes,
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        urlBar = urlBar,
        verifyButton = verifyButton ?: disabledVerifyButton,
        allowStructuralFallback = !hasExplicitStep3Markers || isStep4ActiveMarkers,
      )
    val hasStartErrorRetry = hasStartErrorRetryMarkers(nodes)
    val retryStartButton =
      if (hasStartErrorRetry) {
        findPrimaryActionButton(nodes, screenWidth, screenHeight, requireEnabled = true) { label ->
          isRetryStartLabel(label)
        }
      } else {
        null
      }
    val countdownStartButton =
      findPrimaryActionButton(nodes, screenWidth, screenHeight) { label ->
        isStartCountdownLabel(label)
      }
    val startButton =
      if (hasStartErrorRetry || hasOtherTaskInProgressMarkers(nodes)) null
      else findPrimaryActionButton(nodes, screenWidth, screenHeight, requireEnabled = true) { label ->
        isStartActionLabel(label)
      }
    val disabledStartButton =
      if (hasStartErrorRetry) null
      else findPrimaryActionButton(nodes, screenWidth, screenHeight, requireEnabled = false) { label ->
        isStartActionLabel(label)
      }

    if (expectedStage != null) {
      fun checkBannerResume(): ScreenDecision? {
        if (hasOpenModalWithoutFullToast(nodes)) return null
        val activeBanner = inspectActiveTaskBanner(nodes, screenHeight, screenWidth)
        if (!activeBanner.hasBanner || activeBanner.isNonInstagram) return null
        val resumeTarget = findResumeActiveTaskTarget(nodes, screenWidth, screenHeight)
        return if (resumeTarget != null) {
          ScreenDecision.TapResumeActiveTask(
            node = resumeTarget.node,
            tapX = resumeTarget.tapX,
            tapY = resumeTarget.tapY,
            taskType = activeBanner.taskType,
          )
        } else {
          ScreenDecision.WaitingForScreen("Bandeau « Tâche en cours » détecté — recherche de « Continuer »…")
        }
      }

      return when (expectedStage) {
        TaskEventStage.RETURN_TO_BROWSER ->
          ScreenDecision.WaitingForScreen("Retour sur le navigateur…")

        TaskEventStage.FOLLOW_PROFILE ->
          ScreenDecision.WaitingForScreen("Ouverture du profil Instagram…")

        TaskEventStage.VERIFY_SUBSCRIPTION -> {
          when {
            (isVerificationSubmitted || (!tooFastDetected && verifyButton == null && disabledVerifyButton == null)) && nextOrCountdownButton != null ->
              ScreenDecision.WaitAndTapNextTask(
                node = nextOrCountdownButton,
                tapX = nextOrCountdownButton.bounds.centerX,
                tapY = nextOrCountdownButton.bounds.centerY,
                isConfirmedVerification = isVerificationSubmitted,
                isCountdownActive = nextTaskButton == null && countdownNextTaskButton != null,
              )
            verifyButton != null ->
              ScreenDecision.TapVerifySubscription(
                node = verifyButton,
                tapX = verifyButton.bounds.centerX,
                tapY = verifyButton.bounds.centerY,
                isTooFastRetry = tooFastDetected || verifyButton.normalizedLabel().contains("revérifier") || verifyButton.normalizedLabel().contains("reverifier"),
              )
            disabledVerifyButton != null ->
              ScreenDecision.WaitingForScreen("« Vérifier » gris — vérification en cours…")
            else ->
              checkBannerResume()
                ?: ScreenDecision.WaitingForScreen("Recherche du bouton « Vérifier mon abonnement »…")
          }
        }

        TaskEventStage.POST_VERIFY_AND_NEXT -> {
          when {
            tooFastDetected && verifyButton != null ->
              ScreenDecision.TapVerifySubscription(
                node = verifyButton,
                tapX = verifyButton.bounds.centerX,
                tapY = verifyButton.bounds.centerY,
                isTooFastRetry = true,
              )
            nextOrCountdownButton != null && !tooFastDetected ->
              ScreenDecision.WaitAndTapNextTask(
                node = nextOrCountdownButton,
                tapX = nextOrCountdownButton.bounds.centerX,
                tapY = nextOrCountdownButton.bounds.centerY,
                isConfirmedVerification = isVerificationSubmitted,
                isCountdownActive = nextTaskButton == null && countdownNextTaskButton != null,
              )
            verifyButton != null && !isVerificationSubmitted ->
              ScreenDecision.TapVerifySubscription(
                node = verifyButton,
                tapX = verifyButton.bounds.centerX,
                tapY = verifyButton.bounds.centerY,
                isTooFastRetry = tooFastDetected || verifyButton.normalizedLabel().contains("revérifier") || verifyButton.normalizedLabel().contains("reverifier"),
              )
            disabledVerifyButton != null && !isVerificationSubmitted ->
              ScreenDecision.WaitingForScreen("« Vérifier » gris — vérification en cours…")
            else ->
              checkBannerResume()
                ?: ScreenDecision.WaitingForScreen("Attente de « Tâche suivante »…")
          }
        }

        TaskEventStage.OPEN_PROFILE_LINK -> {
          if (step4LinkCandidate != null) {
            val calibratedX = calibratedProfileLinkTapX(step4LinkCandidate, screenWidth)
            ScreenDecision.TapProfileLink(
              node = step4LinkCandidate,
              tapX = calibratedX,
              tapY = step4LinkCandidate.bounds.centerY,
              targetHandle = targetHandle,
              rewardUsd = rewardUsd,
            )
          } else {
            checkBannerResume()
              ?: ScreenDecision.WaitingForScreen("Attente du lien profil Instagram…")
          }
        }

        TaskEventStage.START_TASK -> {
          when {
            retryStartButton != null ->
              ScreenDecision.TapRetryStartTask(
                node = retryStartButton,
                tapX = retryStartButton.bounds.centerX,
                tapY = retryStartButton.bounds.centerY,
              )
            step4LinkCandidate != null && (!hasExplicitStep3Markers || isStep4ActiveMarkers) -> {
              val calibratedX = calibratedProfileLinkTapX(step4LinkCandidate, screenWidth)
              ScreenDecision.TapProfileLink(
                node = step4LinkCandidate,
                tapX = calibratedX,
                tapY = step4LinkCandidate.bounds.centerY,
                targetHandle = targetHandle,
                rewardUsd = rewardUsd,
              )
            }
            countdownStartButton != null ->
              ScreenDecision.WaitingForScreen("Attente du compte à rebours (« Commencer dans… »)")
            startButton != null ->
              ScreenDecision.TapStartTask(
                node = startButton,
                tapX = startButton.bounds.centerX,
                tapY = startButton.bounds.centerY,
                targetHandle = targetHandle,
                rewardUsd = rewardUsd,
              )
            disabledStartButton != null ->
              ScreenDecision.WaitingForScreen("« Commencer » gris — chargement du lien…")
            else ->
              checkBannerResume()
                ?: ScreenDecision.WaitingForScreen("Attente du bouton « Commencer »…")
          }
        }

        TaskEventStage.SELECT_TASK -> {
          if (!hasOpenModalWithoutFullToast(nodes)) {
            val activeBanner = inspectActiveTaskBanner(nodes, screenHeight, screenWidth)
            if (activeBanner.hasBanner && !activeBanner.isNonInstagram) {
              val resumeTarget = findResumeActiveTaskTarget(nodes, screenWidth, screenHeight)
              if (resumeTarget != null) {
                return ScreenDecision.TapResumeActiveTask(
                  node = resumeTarget.node,
                  tapX = resumeTarget.tapX,
                  tapY = resumeTarget.tapY,
                  taskType = activeBanner.taskType,
                )
              }
              return ScreenDecision.WaitingForScreen("Bandeau « Tâche en cours » détecté — recherche de « Continuer »…")
            }
            val selectedTask = findTopInstagramTaskNode(nodes, screenHeight, activeBannerBottom = activeBanner.bannerBottom)
            if (selectedTask != null) {
              return ScreenDecision.TapSubscriptionTask(
                node = selectedTask.first,
                tapX = selectedTask.first.bounds.centerX,
                tapY = selectedTask.first.bounds.centerY,
                taskType = selectedTask.second,
              )
            }
          } else {
            val hasConfirmedPostVerifySheet =
              nodes.any {
                val l = it.normalizedLabel()
                l.contains("c'est noté") ||
                  l.contains("c'est note") ||
                  l.contains("on vérifie bientôt") ||
                  l.contains("on verifie bientot") ||
                  isNextTaskCountdownLabel(l)
              }
            if ((hasConfirmedPostVerifySheet || (isVerificationSubmitted && hasFollowedCurrentTask)) &&
              !tooFastDetected &&
              verifyButton == null &&
              disabledVerifyButton == null &&
              nextOrCountdownButton != null
            ) {
              return ScreenDecision.WaitAndTapNextTask(
                node = nextOrCountdownButton,
                tapX = nextOrCountdownButton.bounds.centerX,
                tapY = nextOrCountdownButton.bounds.centerY,
                isConfirmedVerification = isVerificationSubmitted,
                isCountdownActive = nextTaskButton == null && countdownNextTaskButton != null,
              )
            }
            if (verifyButton != null) {
              return ScreenDecision.TapVerifySubscription(
                node = verifyButton,
                tapX = verifyButton.bounds.centerX,
                tapY = verifyButton.bounds.centerY,
                isTooFastRetry = tooFastDetected || verifyButton.normalizedLabel().contains("revérifier") || verifyButton.normalizedLabel().contains("reverifier"),
              )
            }
            if (disabledVerifyButton != null) {
              return ScreenDecision.WaitingForScreen("« Vérifier » gris — vérification en cours…")
            }
            if (retryStartButton != null) {
              return ScreenDecision.TapRetryStartTask(
                node = retryStartButton,
                tapX = retryStartButton.bounds.centerX,
                tapY = retryStartButton.bounds.centerY,
              )
            }
            if (countdownStartButton != null) {
              return ScreenDecision.WaitingForScreen("Attente du compte à rebours (« Commencer dans… »)")
            }
            if (startButton != null) {
              return ScreenDecision.TapStartTask(
                node = startButton,
                tapX = startButton.bounds.centerX,
                tapY = startButton.bounds.centerY,
                targetHandle = targetHandle,
                rewardUsd = rewardUsd,
              )
            }
            if (step4LinkCandidate != null && (!hasExplicitStep3Markers || isStep4ActiveMarkers)) {
              val calibratedX = calibratedProfileLinkTapX(step4LinkCandidate, screenWidth)
              return ScreenDecision.TapProfileLink(
                node = step4LinkCandidate,
                tapX = calibratedX,
                tapY = step4LinkCandidate.bounds.centerY,
                targetHandle = targetHandle,
                rewardUsd = rewardUsd,
              )
            }
          }
          if (urlText.isNotEmpty() && !AutomationConfig.isTargetTasksDomain(urlText) && !hasPrSocialContent) {
            ScreenDecision.NavigateToTasksUrl(urlBar)
          } else {
            ScreenDecision.WaitingForScreen("Chargement des tâches TurboAbonnés…")
          }
        }
      }
    }

    if ((isVerificationSubmitted || (verifyButton == null && disabledVerifyButton == null)) && nextOrCountdownButton != null) {
      return ScreenDecision.WaitAndTapNextTask(
        node = nextOrCountdownButton,
        tapX = nextOrCountdownButton.bounds.centerX,
        tapY = nextOrCountdownButton.bounds.centerY,
        isConfirmedVerification = isVerificationSubmitted,
        isCountdownActive = nextTaskButton == null && countdownNextTaskButton != null,
      )
    }

    val isStep4Active =
      verifyButton != null ||
        disabledVerifyButton != null ||
        isStep4ActiveMarkers ||
        (step4LinkCandidate != null && !hasExplicitStep3Markers)

    // 3. Step 4 / Step 7: Active task modal ("Vérifier mon abonnement" / "Vérifier mon J'aime" or Step 4 link)
    if (isStep4Active) {
      if (!hasFollowedCurrentTask) {
        val linkNode = step4LinkCandidate
        if (linkNode != null) {
          val calibratedX = calibratedProfileLinkTapX(linkNode, screenWidth)
          return ScreenDecision.TapProfileLink(
            node = linkNode,
            tapX = calibratedX,
            tapY = linkNode.bounds.centerY,
            targetHandle = targetHandle,
            rewardUsd = rewardUsd,
          )
        }
        return ScreenDecision.WaitingForScreen("Attente du lien profil Instagram…")
      }
      if (verifyButton != null) {
        return ScreenDecision.TapVerifySubscription(
          node = verifyButton,
          tapX = verifyButton.bounds.centerX,
          tapY = verifyButton.bounds.centerY,
          isTooFastRetry = tooFastDetected || verifyButton.normalizedLabel().contains("revérifier") || verifyButton.normalizedLabel().contains("reverifier"),
        )
      }
      if (disabledVerifyButton != null) {
        return ScreenDecision.WaitingForScreen("« Vérifier » gris — vérification en cours…")
      }
      return ScreenDecision.WaitingForScreen("Recherche du bouton « Vérifier »…")
    }

    // 4. Step 3: Task preview modal (including "Impossible de commencer la tâche" -> "Réessayer")
    if (retryStartButton != null) {
      return ScreenDecision.TapRetryStartTask(
        node = retryStartButton,
        tapX = retryStartButton.bounds.centerX,
        tapY = retryStartButton.bounds.centerY,
      )
    }

    // 4a. Never click grey countdown ("Commencer dans 2 s")
    if (countdownStartButton != null) {
      return ScreenDecision.WaitingForScreen("Attente du compte à rebours (« Commencer dans… »)")
    }

    // 4b. Only click enabled "Commencer · $0.002" / "Commencer"
    if (startButton != null) {
      return ScreenDecision.TapStartTask(
        node = startButton,
        tapX = startButton.bounds.centerX,
        tapY = startButton.bounds.centerY,
        targetHandle = targetHandle,
        rewardUsd = rewardUsd,
      )
    }

    // 4c. Disabled/grey "Commencer" already clicked -> wait for Step 4 www.instagram.com link!
    if (disabledStartButton != null) {
      return ScreenDecision.WaitingForScreen("« Commencer » gris — chargement du lien…")
    }

    // 5. Step 2: Task List ("Tâche en cours → Continuer", "S'abonner sur Instagram" / "Abonnement sur Instagram", or "J'aime sur Instagram")
    if (!hasOpenModalWithoutFullToast(nodes)) {
      val activeBanner = inspectActiveTaskBanner(nodes, screenHeight, screenWidth)
      if (activeBanner.hasBanner && !activeBanner.isNonInstagram) {
        val resumeTarget = findResumeActiveTaskTarget(nodes, screenWidth, screenHeight)
        if (resumeTarget != null) {
          return ScreenDecision.TapResumeActiveTask(
            node = resumeTarget.node,
            tapX = resumeTarget.tapX,
            tapY = resumeTarget.tapY,
            taskType = activeBanner.taskType,
          )
        }
        return ScreenDecision.WaitingForScreen("Bandeau « Tâche en cours » détecté — recherche de « Continuer »…")
      }
      val selectedTask = findTopInstagramTaskNode(nodes, screenHeight, activeBannerBottom = activeBanner.bannerBottom)
      if (selectedTask != null) {
        return ScreenDecision.TapSubscriptionTask(
          node = selectedTask.first,
          tapX = selectedTask.first.bounds.centerX,
          tapY = selectedTask.first.bounds.centerY,
          taskType = selectedTask.second,
        )
      }
    }

    if (!hasPrSocialContent) {
      return ScreenDecision.NavigateToTasksUrl(urlBar)
    }

    return ScreenDecision.WaitingForScreen("Chargement des tâches TurboAbonnés…")
  }

  fun calibratedProfileLinkTapX(linkNode: UiNodeSnapshot, screenWidth: Int): Int {
    val leftThird = linkNode.bounds.left + (linkNode.bounds.width * 0.35f).toInt()
    val maxSafeX = (screenWidth * 0.68f).toInt()
    val minSafeX = (screenWidth * 0.10f).toInt()
    return minOf(linkNode.bounds.centerX, leftThird, maxSafeX).coerceAtLeast(minSafeX)
  }

  fun looksLikeInstagramUrlText(rawNormalized: String): Boolean {
    if (rawNormalized.isEmpty()) return false
    if (
      rawNormalized.contains("abonnement sur instagram") ||
        rawNormalized.contains("s'abonner sur instag") ||
        rawNormalized.contains("s’abonner sur instag") ||
        rawNormalized.contains("j'aime sur instag") ||
        rawNormalized.contains("j’aime sur instag") ||
        rawNormalized.contains("aimer sur instag") ||
        rawNormalized.contains("liker sur instag") ||
        rawNormalized.contains("ouvrir dans instagram") ||
        rawNormalized.contains("utiliser instagram lite") ||
        AutomationConfig.isTargetTasksDomain(rawNormalized)
    ) {
      return false
    }
    return rawNormalized.contains("instagram.com") ||
      rawNormalized.contains("www.instagram") ||
      rawNormalized.contains("instagram.c") ||
      rawNormalized.contains("l.instagram") ||
      rawNormalized.contains("instagr.am") ||
      rawNormalized.contains("ig.me/")
  }

  private val startCountdownRegex = Regex("""\b(?:dans|in)\s*\d+\s*s?\b|\bcommencer\s+dans\b|\(\s*\d+\s*s?\s*\)|\b\d+\s*s\b""")

  fun isStartCountdownLabel(label: String): Boolean {
    if (label.isEmpty()) return false
    return label.contains("commencer") && startCountdownRegex.containsMatchIn(label)
  }

  fun isNextTaskCountdownLabel(label: String): Boolean {
    if (label.isEmpty()) return false
    return (label.contains("prochaine tâche") ||
      label.contains("prochaine tache") ||
      label.contains("tâche suivante") ||
      label.contains("tache suivante")) &&
      startCountdownRegex.containsMatchIn(label)
  }

  fun isNextTaskActionLabel(label: String): Boolean {
    if (label.isEmpty() || isNextTaskCountdownLabel(label)) return false
    return label.contains("tâche suivante") ||
      label.contains("tache suivante") ||
      label.contains("next task")
  }

  fun isStartActionLabel(label: String): Boolean {
    if (
      label.isEmpty() ||
        isStartCountdownLabel(label) ||
        label.contains("commencée") ||
        label.contains("commencee") ||
        label.contains("avant de commencer")
    ) {
      return false
    }
    return label == "commencer" ||
      (label.startsWith("commencer") && label.length > 9 && !label[9].isLetter())
  }

  private fun findPrimaryActionButton(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    requireEnabled: Boolean = false,
    matcher: (String) -> Boolean,
  ): UiNodeSnapshot? {
    val nodeMap = nodes.associateBy { it.id }
    val minLineHeight = (screenHeight * 0.008f).toInt().coerceAtLeast(10)
    val minButtonHeight = (screenHeight * 0.017f).toInt().coerceAtLeast(14)
    val maxButtonContainerHeight = (screenHeight * 0.105f).toInt()

    return nodes
      .filter { node ->
        val label = node.normalizedLabel()
        val isCompoundCancelWrapper =
          label.contains("ne fonctionne pas") ||
            label.contains("ne marche pas") ||
            label.contains("oui, le signaler") ||
            (label.contains("annuler") &&
              (label.contains("vérifier") ||
                label.contains("verifier") ||
                label.contains("j'aime") ||
                label.contains("j’aime") ||
                label.contains("revérifier") ||
                label.contains("reverifier") ||
                label.contains("commencer") ||
                label.contains("réessayer") ||
                label.contains("reessayer") ||
                label.contains("garder")))
        (!requireEnabled || node.isEnabled) &&
          !isCompoundCancelWrapper &&
          matcher(label) &&
          node.bounds.top >= (screenHeight * 0.34f).toInt() &&
          node.bounds.bottom <= screenHeight + 4 &&
          node.bounds.centerY <= (screenHeight * 0.990f).toInt() &&
          node.bounds.height in minLineHeight..maxButtonContainerHeight
      }
      .mapNotNull { matched ->
        var target = matched
        var parentId = matched.parentId
        var hops = 0
        while (parentId != null && hops < 3) {
          val parent = nodeMap[parentId] ?: break
          val pLabel = parent.normalizedLabel()
          val forbiddenParent =
            pLabel.contains("ne fonctionne pas") ||
              pLabel.contains("ne marche pas") ||
              pLabel.contains("oui, le signaler") ||
              (pLabel.contains("annuler") &&
                (pLabel.contains("vérifier") ||
                  pLabel.contains("verifier") ||
                  pLabel.contains("j'aime") ||
                  pLabel.contains("j’aime") ||
                  pLabel.contains("revérifier") ||
                  pLabel.contains("reverifier") ||
                  pLabel.contains("commencer") ||
                  pLabel.contains("réessayer") ||
                  pLabel.contains("reessayer") ||
                  pLabel.contains("garder")))
          if (
            !forbiddenParent &&
              parent.isClickable &&
              parent.bounds.width >= (screenWidth * 0.45f).toInt() &&
              parent.bounds.height in minButtonHeight..maxButtonContainerHeight
          ) {
            target = parent
            break
          }
          parentId = parent.parentId
          hops++
        }
        if (requireEnabled && !target.isEnabled) null else target
      }
      .maxByOrNull { candidate ->
        var score = 0
        if (candidate.isClickable) score += 100
        if (candidate.bounds.width >= (screenWidth * 0.45f).toInt()) score += 80
        score += (candidate.bounds.top * 100 / screenHeight.coerceAtLeast(1))
        score
      }
  }

  private fun findProfileLinkNode(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    urlBar: UiNodeSnapshot?,
    verifyButton: UiNodeSnapshot?,
    allowStructuralFallback: Boolean = true,
  ): UiNodeSnapshot? {
    val openProfileAnchorBottom =
      nodes
        .firstOrNull {
          val l = it.normalizedLabel()
          l.contains("ouvrez le profil et suivez-le") ||
            l.contains("ouvre le profil et abonne-toi") ||
            l.contains("ouvrez la publication et aimez-la") ||
            l.contains("ouvre la publication et aime") ||
            l.contains("ouvre la publication et like") ||
            l.contains("open profile") ||
            l.contains("open post")
        }
        ?.bounds
        ?.bottom
    val minHeight = (screenHeight * 0.008f).toInt().coerceAtLeast(12)
    val minTop =
      maxOf(
        (screenHeight * 0.22f).toInt(),
        openProfileAnchorBottom?.minus((screenHeight * 0.01f).toInt()) ?: 0,
      )
    val maxBottom = (verifyButton?.bounds?.top ?: (screenHeight * 0.84f).toInt())

    val urlMatched =
      nodes
        .filter { node ->
          if (urlBar != null && node.id == urlBar.id) return@filter false
          if (isBrowserAddressBarNode(node, screenHeight)) {
            return@filter false
          }
          val combined = node.normalizedLabel()
          looksLikeInstagramUrlText(combined) &&
            node.bounds.top >= minTop &&
            node.bounds.bottom <= maxBottom &&
            node.bounds.left < (screenWidth * 0.80f).toInt() &&
            node.bounds.height >= minHeight
        }
        .minByOrNull { it.bounds.width }

    if (urlMatched != null) return urlMatched

    if (!allowStructuralFallback) return null

    // Structural fallback for Android 8-10 WebViews where URL text is hidden inside a generic View box
    val hasActiveTaskContext =
      nodes.any {
        val l = it.normalizedLabel()
        l.contains("le lien ne fonctionne pas") ||
          l.contains("le lien ne marche pas") ||
          l.contains("confirmez votre abonnement") ||
          l.contains("confirme ton abonnement") ||
          l.contains("confirmez votre j'aime") ||
          l.contains("confirmez votre j’aime") ||
          l.contains("confirme ton j'aime") ||
          l.contains("confirme ton j’aime") ||
          l.contains("confirmez votre like") ||
          l.contains("confirme ton like")
      }
    if (!hasActiveTaskContext || verifyButton == null) return null

    val anchorBottom = openProfileAnchorBottom ?: return null

    val confirmTopBound =
      nodes
        .firstOrNull {
          val l = it.normalizedLabel()
          l.contains("confirmez votre abonnement") ||
            l.contains("confirme ton abonnement") ||
            l.contains("confirmez votre j'aime") ||
            l.contains("confirmez votre j’aime") ||
            l.contains("confirme ton j'aime") ||
            l.contains("confirme ton j’aime") ||
            l.contains("confirmez votre like") ||
            l.contains("confirme ton like")
        }
        ?.bounds
        ?.top ?: verifyButton.bounds.top

    return nodes
      .filter { node ->
        node.isClickable &&
          node.bounds.top >= anchorBottom &&
          node.bounds.bottom <= minOf(confirmTopBound, verifyButton.bounds.top) - (screenHeight * 0.01f).toInt() &&
          node.bounds.left < (screenWidth * 0.30f).toInt() &&
          node.bounds.width >= (screenWidth * 0.45f).toInt() &&
          node.bounds.height in (screenHeight * 0.028f).toInt()..(screenHeight * 0.11f).toInt() &&
          !node.normalizedLabel().contains("annuler") &&
          !node.normalizedLabel().contains("vérifier")
      }
      .minByOrNull { it.bounds.top }
  }

  fun findModalCloseButton(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): UiNodeSnapshot? {
    val maxBtnSize = (screenWidth * 0.16f).toInt()
    return nodes
      .filter { node ->
        val l = node.normalizedLabel()
        val isCloseLabel =
          l == "×" ||
            l == "✕" ||
            l == "x" ||
            l == "fermer" ||
            l == "close"
        val isTopRightSquareButton =
          node.isClickable &&
            node.bounds.left >= (screenWidth * 0.76f).toInt() &&
            node.bounds.top in (screenHeight * 0.22f).toInt()..(screenHeight * 0.56f).toInt() &&
            node.bounds.width <= maxBtnSize &&
            node.bounds.height <= maxBtnSize
        (isCloseLabel && node.bounds.top in (screenHeight * 0.22f).toInt()..(screenHeight * 0.58f).toInt() && node.bounds.left >= (screenWidth * 0.70f).toInt()) ||
          isTopRightSquareButton
      }
      .maxByOrNull { node ->
        val l = node.normalizedLabel()
        var score = if (l.isNotEmpty()) 50 else 10
        if (node.isClickable) score += 30
        score
      }
  }

  data class ActiveTaskBannerState(
    val hasBanner: Boolean,
    val isNonInstagram: Boolean,
    val bannerBottom: Int?,
    val taskType: InstagramTaskType = InstagramTaskType.FOLLOW_ACCOUNT,
  )

  data class ResumeActiveTaskTarget(
    val node: UiNodeSnapshot,
    val tapX: Int,
    val tapY: Int,
  )

  fun inspectActiveTaskBanner(
    nodes: List<UiNodeSnapshot>,
    screenHeight: Int,
    screenWidth: Int = 1080,
  ): ActiveTaskBannerState {
    val bannerMinTop = (screenHeight * 0.04f).toInt()
    val bannerMaxBottom = (screenHeight * 0.44f).toInt()
    val bannerNode =
      nodes
        .filter { node ->
          val l = node.normalizedLabel()
          (l.contains("tâche en cours") || l.contains("tache en cours")) &&
            node.bounds.top in bannerMinTop..bannerMaxBottom
        }
        .minByOrNull { it.bounds.top }

    val standaloneContinuePill =
      if (bannerNode == null && !hasOpenModalWithoutFullToast(nodes)) {
        val hasPrBrand =
          nodes.any {
            val l = it.normalizedLabel()
            AutomationConfig.isTargetTasksDomain(l) ||
              l.contains("tâches") ||
              l.contains("taches") ||
              l.contains("les mieux payées") ||
              l.contains("meilleure récompense") ||
              l.contains("meilleure recompense")
          }
        if (hasPrBrand) {
          nodes.firstOrNull { node ->
            val l = node.normalizedLabel()
            isContinueButtonLabel(l) &&
              node.bounds.top in (screenHeight * 0.06f).toInt()..(screenHeight * 0.42f).toInt() &&
              node.bounds.left >= (screenWidth * 0.54f).toInt()
          }
        } else {
          null
        }
      } else {
        null
      }

    val anchorNode = bannerNode ?: standaloneContinuePill
      ?: return ActiveTaskBannerState(hasBanner = false, isNonInstagram = false, bannerBottom = null)

    val rowBandTop = maxOf(bannerMinTop, anchorNode.bounds.top - (screenHeight * 0.05f).toInt())
    val rowBandBottom = minOf(bannerMaxBottom, anchorNode.bounds.bottom + (screenHeight * 0.10f).toInt())
    val isNonIg =
      nodes.any { node ->
        val l = stripTaskHandleSuffix(node.normalizedLabel())
        node.bounds.top in rowBandTop..rowBandBottom &&
          containsNonInstagramTaskKeyword(l)
      }
    val bannerIsLike =
      nodes.any { node ->
        val l = node.normalizedLabel()
        node.bounds.top in rowBandTop..rowBandBottom &&
          isInstagramLikeRowLabel(l)
      }
    return ActiveTaskBannerState(
      hasBanner = true,
      isNonInstagram = isNonIg,
      bannerBottom = rowBandBottom,
      taskType = if (bannerIsLike) InstagramTaskType.LIKE_POST else InstagramTaskType.FOLLOW_ACCOUNT,
    )
  }

  private fun isContinueButtonLabel(l: String): Boolean {
    if (l.isEmpty() || l.length > 16) return false
    return l == "continuer" ||
      l == "continue" ||
      l.startsWith("continuer ") ||
      l.startsWith("continue ") ||
      (l.startsWith("continu") && !l.contains("pour continuer") && l.length <= 11)
  }

  fun findResumeActiveTaskTarget(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): ResumeActiveTaskTarget? {
    val banner = inspectActiveTaskBanner(nodes, screenHeight, screenWidth)
    if (!banner.hasBanner || banner.isNonInstagram) return null

    val bannerMinTop = (screenHeight * 0.04f).toInt()
    val bannerMaxBottom = banner.bannerBottom ?: (screenHeight * 0.44f).toInt()
    val nodeMap = nodes.associateBy { it.id }

    val exactCandidate =
      nodes
        .filter { node ->
          val l = node.normalizedLabel()
          isContinueButtonLabel(l) &&
            node.bounds.top in bannerMinTop..bannerMaxBottom &&
            node.bounds.left >= (screenWidth * 0.34f).toInt() &&
            node.bounds.height >= (screenHeight * 0.008f).toInt().coerceAtLeast(10)
        }
        .map { matched ->
          var target = matched
          var parentId = matched.parentId
          var hops = 0
          while (parentId != null && hops < 3) {
            val parent = nodeMap[parentId] ?: break
            val pLabel = parent.normalizedLabel()
            val isWholeBannerContainer =
              pLabel.contains("tâche en cours") ||
                pLabel.contains("tache en cours") ||
                parent.bounds.left < (screenWidth * 0.34f).toInt()
            if (
              !isWholeBannerContainer &&
                parent.isClickable &&
                parent.bounds.left >= (screenWidth * 0.34f).toInt() &&
                parent.bounds.top >= bannerMinTop &&
                parent.bounds.bottom <= bannerMaxBottom &&
                parent.bounds.width >= (screenWidth * 0.12f).toInt() &&
                parent.bounds.height <= (screenHeight * 0.11f).toInt()
            ) {
              target = parent
              break
            }
            parentId = parent.parentId
            hops++
          }
          target
        }
        .maxByOrNull { (if (it.isClickable) 100 else 10) + (it.bounds.left * 50 / screenWidth.coerceAtLeast(1)) }

    if (exactCandidate != null) {
      return ResumeActiveTaskTarget(
        node = exactCandidate,
        tapX = exactCandidate.bounds.centerX,
        tapY = exactCandidate.bounds.centerY,
      )
    }

    // Fallback: merged row/OCR line containing "... Continuer" on the right pill of the banner
    val mergedNode =
      nodes
        .filter { node ->
          val l = node.normalizedLabel()
          node.bounds.top in bannerMinTop..bannerMaxBottom &&
            node.bounds.height in (screenHeight * 0.008f).toInt().coerceAtLeast(10)..(screenHeight * 0.12f).toInt() &&
            (l.contains("continuer") || l.contains("continue")) &&
            !l.contains("pour continuer") &&
            node.bounds.right >= (screenWidth * 0.70f).toInt()
        }
        .maxByOrNull { it.bounds.right }
        ?: return null

    val pillTapX =
      if (mergedNode.bounds.width >= (screenWidth * 0.42f).toInt()) {
        (mergedNode.bounds.left + (mergedNode.bounds.width * 0.84f).toInt())
          .coerceIn((screenWidth * 0.72f).toInt(), (screenWidth * 0.94f).toInt())
      } else {
        mergedNode.bounds.centerX
      }
    // Use synthetic negative id when merged & wide so Accessibility doesn't perform ACTION_CLICK at card center
    val safeNode =
      if (mergedNode.bounds.width >= (screenWidth * 0.42f).toInt()) {
        mergedNode.copy(id = -abs(mergedNode.id.coerceAtLeast(1)))
      } else {
        mergedNode
      }
    return ResumeActiveTaskTarget(
      node = safeNode,
      tapX = pillTapX,
      tapY = mergedNode.bounds.centerY,
    )
  }

  fun findResumeActiveTaskButton(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): UiNodeSnapshot? = findResumeActiveTaskTarget(nodes, screenWidth, screenHeight)?.node

  private fun findTopInstagramTaskNode(
    nodes: List<UiNodeSnapshot>,
    screenHeight: Int,
    activeBannerBottom: Int? = null,
  ): Pair<UiNodeSnapshot, InstagramTaskType>? {
    val minHeight = (screenHeight * 0.008f).toInt().coerceAtLeast(10)
    val maxHeight = (screenHeight * 0.13f).toInt().coerceAtLeast(110)
    val minRowTop = maxOf((screenHeight * 0.14f).toInt(), activeBannerBottom ?: 0)
    val bottomNavTop =
      nodes
        .filter { node ->
          val l = node.normalizedLabel()
          node.bounds.top >= (screenHeight * 0.70f).toInt() &&
            (l == "accueil" || l == "vues" || l == "mes tâches" || l == "mes taches" || l == "portefeuille" || l == "plus")
        }
        .minOfOrNull { it.bounds.top }
    val maxRowBottom =
      minOf(
        (screenHeight * 0.88f).toInt(),
        bottomNavTop?.minus((screenHeight * 0.006f).toInt()) ?: (screenHeight * 0.88f).toInt(),
      )
    val siblingRowTol = (screenHeight * 0.045f).toInt().coerceAtLeast(28)

    fun isRowCandidate(node: UiNodeSnapshot): Boolean {
      if (node.bounds.top < minRowTop ||
        node.bounds.bottom > maxRowBottom ||
        node.bounds.height !in minHeight..maxHeight
      ) {
        return false
      }
      val hasNonIgSibling =
        nodes.any { sibling ->
          if (sibling.id == node.id) return@any false
          if (abs(sibling.bounds.centerY - node.bounds.centerY) > siblingRowTol) return@any false
          val sibNorm = sibling.normalizedLabel()
          if (
            sibNorm.contains("tâche en cours") ||
              sibNorm.contains("tache en cours") ||
              sibNorm.contains("continuer") ||
              sibNorm.contains("nouvelle") ||
              sibNorm.contains("premium")
          ) {
            return@any true
          }
          val cleanSib = stripTaskHandleSuffix(sibNorm)
          cleanSib.isNotEmpty() &&
            !cleanSib.contains("autres réseaux") &&
            !cleanSib.contains("autres reseaux") &&
            containsNonInstagramTaskKeyword(cleanSib)
        }
      return !hasNonIgSibling
    }

    val followRow =
      nodes
        .filter { node ->
          val label = node.normalizedLabel()
          val clean = stripTaskHandleSuffix(label)
          val isExactIgFollow =
            isInstagramFollowRowLabel(label) &&
              !containsNonInstagramTaskKeyword(clean) &&
              !label.contains("tâche en cours") &&
              !label.contains("tache en cours") &&
              !label.contains("autres réseaux") &&
              !label.contains("autres reseaux") &&
              !label.contains("associer un compte") &&
              !label.contains("· @") &&
              !label.contains("tâches") &&
              !label.contains("taches") &&
              !label.contains("type") &&
              !label.contains("tri")
          isExactIgFollow && isRowCandidate(node)
        }
        .minByOrNull { it.bounds.top }
    if (followRow != null) {
      return followRow to InstagramTaskType.FOLLOW_ACCOUNT
    }

    val likeRow =
      nodes
        .filter { node ->
          val label = node.normalizedLabel()
          val clean = stripTaskHandleSuffix(label)
          val isExactIgLike =
            isInstagramLikeRowLabel(label) &&
              !containsNonInstagramTaskKeyword(clean) &&
              !label.contains("tâche en cours") &&
              !label.contains("tache en cours") &&
              !label.contains("autres réseaux") &&
              !label.contains("autres reseaux") &&
              !label.contains("associer un compte") &&
              !label.contains("· @") &&
              !label.contains("tâches") &&
              !label.contains("taches") &&
              !label.contains("type") &&
              !label.contains("tri")
          isExactIgLike && isRowCandidate(node)
        }
        .minByOrNull { it.bounds.top }
    return likeRow?.let { it to InstagramTaskType.LIKE_POST }
  }

  private val inlineAtHandleRegex = Regex("""(?:^|\s)(@[a-zA-Z0-9._]{2,35})(?:\s|$)""")

  fun extractTargetHandle(
    nodes: List<UiNodeSnapshot>,
    screenHeight: Int,
    screenWidth: Int = 1080,
  ): String? {
    if (detectModalTaskType(nodes) == InstagramTaskType.LIKE_POST) return null
    val compteLabelNodes =
      nodes.filter { node ->
        val l = node.normalizedLabel()
        (l == "compte" ||
          l == "account" ||
          l.startsWith("compte ") ||
          l.contains("depuis le compte") ||
          l == "depuis le") &&
          node.bounds.top in (screenHeight * 0.20f).toInt()..(screenHeight * 0.62f).toInt()
      }

    val modalHeaderTop =
      nodes
        .filter { node ->
          val l = node.normalizedLabel()
          l == "abonnement sur instagram" ||
            l.startsWith("abonnement sur instagram ") ||
            l == "s'abonner sur instagram" ||
            l == "s’abonner sur instagram" ||
            l.startsWith("s'abonner sur instagram ") ||
            l.startsWith("s’abonner sur instagram ") ||
            l.contains("confirmez votre abonnement") ||
            l.contains("confirme ton abonnement") ||
            l.contains("ouvrez le profil") ||
            l.contains("ouvre le profil") ||
            l.contains("le lien apparaît") ||
            l.contains("le lien apparait") ||
            l.contains("le lien s'ouvre") ||
            l.contains("le lien s’ouvre") ||
            l.contains("places restantes") ||
            l == "en cours" ||
            l.startsWith("en cours ") ||
            l.startsWith("en cours ·") ||
            l == "récompense" ||
            l == "recompense"
        }
        .minOfOrNull { it.bounds.top }

    val compteColumnTolX = (screenWidth * 0.30f).toInt().coerceAtLeast(120)
    fun isUnderCompteColumn(node: UiNodeSnapshot): Boolean {
      if (compteLabelNodes.isEmpty()) return false
      return compteLabelNodes.any { compte ->
        node.bounds.top >= compte.bounds.top &&
          node.bounds.top <= compte.bounds.bottom + (screenHeight * 0.10f).toInt() &&
          abs(node.bounds.centerX - compte.bounds.centerX) <= compteColumnTolX
      }
    }

    fun isPageHeaderOrMetadataHandle(node: UiNodeSnapshot): Boolean {
      val l = node.normalizedLabel()
      if (
        l.contains("tâches") ||
          l.contains("taches") ||
          l.contains("tasks") ||
          l.contains("places") ||
          l.contains("solde") ||
          l.contains("portefeuille") ||
          l.contains("compte ") ||
          l.contains("depuis le") ||
          l.contains("depuis @") ||
          l.contains("abonne-toi depuis") ||
          l.contains("instagram · @")
      ) {
        return true
      }
      if (modalHeaderTop != null && node.bounds.top < modalHeaderTop - (screenHeight * 0.03f).toInt()) {
        return true
      }
      return false
    }

    val minY = (screenHeight * 0.22f).toInt()
    val maxY = (screenHeight * 0.58f).toInt()

    val directHandle =
      nodes
        .asSequence()
        .filter {
          it.bounds.top in minY..maxY &&
            !isUnderCompteColumn(it) &&
            !isPageHeaderOrMetadataHandle(it)
        }
        .mapNotNull { node ->
          val raw = node.text?.trim() ?: return@mapNotNull null
          when {
            raw.startsWith("@") && raw.length in 3..40 && !raw.contains(" ") -> raw
            raw.contains("@") -> inlineAtHandleRegex.find(raw)?.groupValues?.getOrNull(1)
            else -> null
          }
        }
        .firstOrNull()

    val urlSlugHandle =
      nodes
        .asSequence()
        .filter { it.bounds.top in (screenHeight * 0.22f).toInt()..(screenHeight * 0.78f).toInt() }
        .mapNotNull { node ->
          val raw = normalize(node.text ?: node.contentDescription)
          if (!raw.contains("instagram.com/")) return@mapNotNull null
          val slug =
            raw.substringAfter("instagram.com/")
              .substringBefore("?")
              .substringBefore("/")
              .removePrefix("@")
              .trim()
          if (slug.length >= 2 && !slug.contains("...") && !slug.contains("…") && slug !in nonHandleUiTokens) {
            "@$slug"
          } else {
            null
          }
        }
        .firstOrNull()

    return urlSlugHandle ?: directHandle
  }

  private val rewardRegex = Regex("""(?:[$€]\s*([0-9]+(?:[.,][0-9]{1,5})?)|([0-9]+(?:[.,][0-9]{1,5})?)\s*(?:[$€]|eur\b))""", RegexOption.IGNORE_CASE)
  private val decimalRewardNoDollarRegex = Regex("""(?:^|\s|[sS])([0-9]+[.,][0-9]{3,5})(?:\s|$)""")

  private data class RewardCandidate(
    val value: Double,
    val score: Int,
  )

  fun extractRewardUsd(nodes: List<UiNodeSnapshot>, screenHeight: Int): Double? {
    val rewardAnchorNodes =
      nodes.filter {
        val l = it.normalizedLabel()
        (l.contains("récompense") || l.contains("recompense") || l.contains("reward")) &&
          it.bounds.top >= (screenHeight * 0.25f).toInt()
      }

    val modalTopAnchor =
      nodes
        .filter {
          val l = it.normalizedLabel()
          (l.contains("confirmez votre abonnement") ||
            l.contains("confirme ton abonnement") ||
            l.contains("confirmez votre j'aime") ||
            l.contains("confirmez votre j’aime") ||
            l.contains("confirme ton j'aime") ||
            l.contains("confirme ton j’aime") ||
            l.contains("ouvrez la publication et aimez-la") ||
            l.contains("ouvre la publication et aime") ||
            l.contains("le lien apparaît une fois") ||
            l.contains("le lien apparait une fois") ||
            l.contains("le lien s'ouvre une fois") ||
            l.contains("le lien s’ouvre une fois") ||
            l.contains("c'est noté") ||
            l.contains("c'est note") ||
            l.contains("places restantes") ||
            l.contains("récompense") ||
            l.contains("recompense") ||
            (l.startsWith("@") && !l.contains(" "))) &&
            it.bounds.top >= (screenHeight * 0.22f).toInt() &&
            it.bounds.bottom <= (screenHeight * 0.78f).toInt()
        }
        .minOfOrNull { it.bounds.top }

    val modalBottomAnchor =
      nodes
        .filter {
          val l = it.normalizedLabel()
          isStartActionLabel(l) ||
            isVerifyActionLabel(l) ||
            l.contains("annuler la tâche") ||
            l.contains("annuler la tache") ||
            l.contains("prochaine tâche") ||
            l.contains("prochaine tache") ||
            l.contains("tâche suivante") ||
            l.contains("tache suivante")
        }
        .maxOfOrNull { it.bounds.bottom }

    val minTop =
      maxOf(
        (screenHeight * 0.28f).toInt(),
        (modalTopAnchor ?: (screenHeight * 0.34f).toInt()) - (screenHeight * 0.04f).toInt(),
      )
    val maxBottom =
      (modalBottomAnchor ?: (screenHeight * 0.94f).toInt()) + (screenHeight * 0.02f).toInt()

    val candidates =
      nodes
        .filter { it.bounds.top in minTop..maxBottom }
        .mapNotNull { node ->
          val raw = node.text ?: node.contentDescription ?: return@mapNotNull null
          val l = normalize(raw)
          if (
            l.contains("solde") ||
              l.contains("balance") ||
              l.contains("retrait") ||
              l.contains("withdraw") ||
              l.contains("minimum") ||
              l.contains("portefeuille") ||
              l.contains("wallet") ||
              l.contains("gagné") ||
              l.contains("gagne") ||
              l.contains("earned") ||
              l.contains("total") ||
              l.contains("historique") ||
              l.contains("premium") ||
              l.contains("nouvelle") ||
              l.contains("en vérification") ||
              l.contains("en verification") ||
              l.contains("aujourd'hui")
          ) {
            return@mapNotNull null
          }

          val isOnStartBtn = isStartActionLabel(l) || l.contains("commencer")
          val sameNodeHasReward =
            l.contains("récompense") ||
              l.contains("recompense") ||
              l.contains("reward") ||
              l.contains("en attente")
          val nearRewardAnchor =
            rewardAnchorNodes.any { anchor ->
              abs(node.bounds.centerY - anchor.bounds.centerY) <= (screenHeight * 0.07f).toInt() ||
                node.bounds.top in anchor.bounds.top..(anchor.bounds.bottom + (screenHeight * 0.07f).toInt())
            }
          val isExplicitlyTagged = isOnStartBtn || sameNodeHasReward || nearRewardAnchor

          val match =
            rewardRegex.find(raw)
              ?: if (isExplicitlyTagged) decimalRewardNoDollarRegex.find(raw) else null
          val rawNum =
            match?.let { m ->
              val g1 = m.groupValues.getOrElse(1) { "" }
              val g2 = m.groupValues.getOrElse(2) { "" }
              g1.ifEmpty { g2 }
            } ?: return@mapNotNull null
          val numStr = rawNum.replace(',', '.')
          val value = numStr.toDoubleOrNull() ?: return@mapNotNull null

          val maxAllowed = if (isExplicitlyTagged) 1.0 else 0.25
          if (value !in 0.0001..maxAllowed) return@mapNotNull null

          var score = 0
          if (isOnStartBtn) score += 1000
          if (sameNodeHasReward) score += 700
          if (nearRewardAnchor) score += 500
          if (modalTopAnchor != null && node.bounds.top >= modalTopAnchor) score += 200
          if (node.bounds.top >= (screenHeight * 0.42f).toInt()) score += 100
          val fracDigits = numStr.substringAfter('.', "").length
          if (fracDigits >= 3) score += 80
          if (isInstagramFollowRowLabel(l) || isInstagramLikeRowLabel(l)) score -= 300

          RewardCandidate(value = value, score = score)
        }

    return candidates.maxByOrNull { it.score }?.value
  }

  private fun findOpenInInstagramPrompt(
    packageName: String,
    nodes: List<UiNodeSnapshot>,
    hasFollowedCurrentTask: Boolean,
    preferInstagramLite: Boolean,
    screenHeight: Int,
  ): ScreenDecision.TapOpenInInstagramPrompt? {
    if (hasFollowedCurrentTask) return null
    val isResolver =
      packageName == "android" ||
        packageName == "com.android.intentresolver" ||
        packageName == "com.huawei.android.internal.app" ||
        packageName == "com.miui.resolver"
    val isBrowser = AutomationConfig.isBrowserPackage(packageName)

    val hasExplicitLeaveBrowserDialog =
      nodes.any {
        val l = it.normalizedLabel()
        l.contains("quitter brave") ||
          l.contains("quitter chrome") ||
          l.contains("quitter le navigateur") ||
          l.contains("leave brave") ||
          l.contains("leave chrome") ||
          l.contains("application externe") ||
          l.contains("external app")
      }
    val hasResolverOcrMarkers =
      packageName.isBlank() &&
        !hasPrSocialModalMarkers(nodes) &&
        !hasInstagramProfileStructure(nodes, screenHeight) &&
        !hasInstagramMediaStructure(nodes, screenHeight) &&
        nodes.any { it.normalizedLabel().contains("instagram") } &&
        nodes.any {
          val l = it.normalizedLabel()
          l.contains("ouvrir avec") ||
            l.contains("open with") ||
            l == "une seule fois" ||
            l == "just once" ||
            l == "toujours" ||
            l == "always"
        }
    val isOcrLeaveBrowserDialog =
      packageName.isBlank() && hasExplicitLeaveBrowserDialog
    if (!isResolver && !isBrowser && !hasResolverOcrMarkers && !isOcrLeaveBrowserDialog) return null

    val effectiveResolver = isResolver || hasResolverOcrMarkers
    if (!effectiveResolver && !hasExplicitLeaveBrowserDialog && hasPrSocialModalMarkers(nodes)) return null

    // If user chose Instagram Lite in the resolver dialog ("Ouvrir avec")
    if (effectiveResolver && preferInstagramLite) {
      val liteChoice =
        nodes.firstOrNull { node ->
          val l = node.normalizedLabel()
          l.contains("instagram lite") &&
            !l.contains("installer") &&
            !l.contains("télécharger") &&
            node.bounds.height >= (screenHeight * 0.010f).toInt().coerceAtLeast(14)
        }
      if (liteChoice != null) {
        return ScreenDecision.TapOpenInInstagramPrompt(
          node = liteChoice,
          tapX = liteChoice.bounds.centerX,
          tapY = liteChoice.bounds.centerY,
          promptLabel = "Instagram Lite",
        )
      }
    }

    val hasExplicitInstagramPrompt =
      if (effectiveResolver) {
        nodes.any { it.normalizedLabel().contains("instagram") }
      } else {
        hasExplicitLeaveBrowserDialog
      }
    if (!hasExplicitInstagramPrompt) return null

    val minHeight = (screenHeight * 0.010f).toInt().coerceAtLeast(14)
    val button =
      nodes.firstOrNull { node ->
        val l = node.normalizedLabel()
        val forbidden =
          l.contains("lite") ||
            l.contains("installer") ||
            l.contains("télécharger") ||
            l.contains("annuler") ||
            l.contains("plus tard") ||
            l.contains("jamais")
        val allowed =
          l == "ouvrir" ||
            l == "continuer" ||
            l == "une seule fois" ||
            l == "just once" ||
            l == "ouvrir l'app" ||
            l == "ouvrir dans l'app" ||
            l == "open" ||
            (hasExplicitLeaveBrowserDialog && (l == "ok" || l == "autoriser" || l == "allow"))
        allowed && !forbidden && node.isClickable && node.bounds.height >= minHeight
      } ?: return null

    return ScreenDecision.TapOpenInInstagramPrompt(
      node = button,
      tapX = button.bounds.centerX,
      tapY = button.bounds.centerY,
      promptLabel = button.text ?: button.contentDescription ?: "Ouvrir Instagram",
    )
  }

  private fun detectInstagramAlert(nodes: List<UiNodeSnapshot>): String? {
    val all = nodes.joinToString(" ") { it.normalizedLabel() }
    return when {
      all.contains("action bloquée") || all.contains("action blocked") ->
        "Alerte Instagram : action bloquée temporairement — pause de sécurité."
      all.contains("nous limitons la fréquence") ||
        all.contains("réessayer plus tard") ||
        all.contains("try again later") ->
        "Limite Instagram détectée (« Réessayer plus tard ») — pause de sécurité."
      all.contains("connectez-vous à instagram") ||
        all.contains("connectez-vous pour continuer") ||
        all.contains("log in to continue") ->
        "Session Instagram déconnectée — reconnecte-toi sur Instagram."
      else -> null
    }
  }
}
