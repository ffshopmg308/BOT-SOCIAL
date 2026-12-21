package com.example.automation

enum class IgScreenOutcome(val label: String) {
  READY_TO_ACT("Prêt à exécuter"),
  ALREADY_DONE("Déjà effectué"),
  BLOCKED_OR_ERROR("Erreur / Page indisponible"),
  LOGIN_REQUIRED("Connexion IG requise"),
  LOADING("Chargement Instagram"),
}

data class IgNodeActionResult(
  val outcome: IgScreenOutcome,
  val targetNode: UiNodeSnapshot? = null,
  val reason: String,
)

/**
 * Pure-Kotlin Accessibility node analyzer strictly for Instagram Lite (and Instagram Android fallback).
 * Supports FR/EN/ES/PT labels, protects against un-following or un-liking already completed tasks,
 * and allows gesture-tap fallback for IG Lite views where isClickable is reported as false.
 */
object InstagramLiteEngine {
  const val IG_LITE_PACKAGE = "com.instagram.lite"
  const val IG_ANDROID_PACKAGE = "com.instagram.android"

  private val ALREADY_FOLLOWING_WORDS = listOf(
    "suivi(e)", "suivie", "suivi", "abonné(e)", "abonnée", "abonnee", "abonné", "abonne",
    "followed", "following", "requested", "demandé", "demande", "en attente",
    "se désabonner", "unfollow", "siguiendo", "seguindo",
  )

  private val FOLLOW_BUTTON_WORDS = listOf(
    "s'abonner", "sabonner", "suivre en retour", "follow back", "follow", "suivre",
    "seguir", "seguir de vuelta",
  )

  private val ALREADY_LIKED_WORDS = listOf(
    "unlike", "je n'aime plus", "retirer le j'aime", "ne plus aimer", "liked", "déjà aimé",
    "ya no me gusta", "descurtir",
  )

  private val LIKE_BUTTON_WORDS = listOf(
    "j'aime", "jaime", "like", "aimer", "me gusta", "curtir",
  )

  private val ERROR_WORDS = listOf(
    "cette page n'est pas disponible", "page isn't available",
    "sorry, this page", "introuvable", "user not found", "utilisateur introuvable",
    "action blocked", "action bloquée", "try again later", "réessayez plus tard",
    "reessayez plus tard", "nous limitons", "we restrict", "compte suspendu",
    "no se puede mostrar", "esta página no está disponible",
  )

  private val LOGIN_WORDS = listOf(
    "se connecter à instagram", "log in to instagram", "create new account", "créer un compte",
  )

  fun isInstagramPackage(pkg: String?): Boolean =
    pkg == IG_LITE_PACKAGE || pkg == IG_ANDROID_PACKAGE || (pkg?.startsWith("com.instagram.") == true)

  fun analyzeFollowScreen(nodes: List<UiNodeSnapshot>): IgNodeActionResult {
    if (nodes.isEmpty()) return IgNodeActionResult(IgScreenOutcome.LOADING, null, "Écran vide")

    detectGlobalIgIssue(nodes)?.let { return it }

    // 1. Check already-following indicators first (never un-follow!)
    val alreadyNode = nodes.firstOrNull { node ->
      if (!node.isVisibleToUser) return@firstOrNull false
      val t = node.combinedText.trim().lowercase()
      t.length in 3..26 && ALREADY_FOLLOWING_WORDS.any { w -> t == w || t.startsWith("$w ") }
    }
    if (alreadyNode != null) {
      return IgNodeActionResult(
        IgScreenOutcome.ALREADY_DONE,
        alreadyNode,
        "Déjà abonné (${alreadyNode.combinedText.trim().take(24)})",
      )
    }

    // 2. Find primary Follow / S'abonner button (clickable preferred; IG Lite sometimes exposes text-only node)
    val candidates = nodes.filter { node ->
      if (!node.isVisibleToUser || !node.isEnabled || !node.bounds.isValid()) return@filter false
      val t = node.combinedText.trim().lowercase()
      if (t.length !in 3..24) return@filter false
      val matches = FOLLOW_BUTTON_WORDS.any { w -> t == w || t == "$w +" }
      val excluded = t.contains("abonnés") || t.contains("followers") || t.contains("followed") ||
        t.contains("following") || t.contains("abonné") || t.contains("unfollow")
      matches && !excluded
    }

    val followNode =
      candidates.firstOrNull { it.isClickable || it.className.contains("Button", ignoreCase = true) }
        ?: candidates.firstOrNull { it.bounds.top in 150..1800 && it.bounds.width >= 80 }

    return if (followNode != null) {
      IgNodeActionResult(
        IgScreenOutcome.READY_TO_ACT,
        followNode,
        "Bouton '${followNode.combinedText.trim().take(22)}' trouvé",
      )
    } else {
      IgNodeActionResult(IgScreenOutcome.LOADING, null, "Recherche bouton S'abonner")
    }
  }

  fun analyzeLikeScreen(nodes: List<UiNodeSnapshot>): IgNodeActionResult {
    if (nodes.isEmpty()) return IgNodeActionResult(IgScreenOutcome.LOADING, null, "Écran vide")

    detectGlobalIgIssue(nodes)?.let { return it }

    // 1. Check already-liked state (never un-like!)
    val alreadyNode = nodes.firstOrNull { node ->
      if (!node.isVisibleToUser) return@firstOrNull false
      val t = node.combinedText.trim().lowercase()
      val id = node.viewIdResourceName.lowercase()
      val isLikeId = id.contains("like") || id.contains("heart")
      (isLikeId && node.isSelected) ||
        (t.length in 3..34 && ALREADY_LIKED_WORDS.any { w -> t.contains(w) })
    }
    if (alreadyNode != null) {
      return IgNodeActionResult(
        IgScreenOutcome.ALREADY_DONE,
        alreadyNode,
        "Déjà liké (protection anti-délike)",
      )
    }

    // 2. Find primary Like / J'aime button
    val likeNode = nodes.firstOrNull { node ->
      if (!node.isVisibleToUser || !node.isEnabled || !node.bounds.isValid()) return@firstOrNull false
      val t = node.combinedText.trim().lowercase()
      val id = node.viewIdResourceName.lowercase()
      if (t.length > 28) return@firstOrNull false
      val isCommentOrShare = t.contains("comment") || t.contains("partag") || t.contains("share")
      if (isCommentOrShare) return@firstOrNull false
      val matchesText = LIKE_BUTTON_WORDS.any { w -> t == w || t.startsWith("$w ") }
      val matchesId = (id.contains("row_feed_button_like") || id.contains("like_button")) && !node.isSelected
      (matchesText || matchesId) && (node.isClickable || matchesId)
    }

    return if (likeNode != null) {
      IgNodeActionResult(
        IgScreenOutcome.READY_TO_ACT,
        likeNode,
        "Bouton Like trouvé",
      )
    } else {
      IgNodeActionResult(IgScreenOutcome.LOADING, null, "Recherche bouton J'aime")
    }
  }

  private fun detectGlobalIgIssue(nodes: List<UiNodeSnapshot>): IgNodeActionResult? {
    for (n in nodes) {
      if (!n.isVisibleToUser) continue
      val t = n.combinedText.lowercase()
      if (t.length < 6) continue
      val err = ERROR_WORDS.firstOrNull { t.contains(it) }
      if (err != null) {
        return IgNodeActionResult(IgScreenOutcome.BLOCKED_OR_ERROR, n, "IG Lite : $err")
      }
      val login = LOGIN_WORDS.firstOrNull { t.contains(it) }
      if (login != null) {
        return IgNodeActionResult(IgScreenOutcome.LOGIN_REQUIRED, n, "Compte Instagram déconnecté")
      }
    }
    return null
  }
}
