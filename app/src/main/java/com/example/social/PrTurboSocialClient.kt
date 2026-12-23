package com.example.social

import com.example.licensing.LicenseManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ChatPeer(
  val botId: String,
  val pseudo: String,
  val avatarEmoji: String,
  val isOnline: Boolean,
)

data class ChatGroup(
  val id: String,
  val name: String,
  val createdByPseudo: String,
  val memberCount: Int,
)

data class ChatMessage(
  val id: String,
  val senderPseudo: String,
  val senderAvatar: String,
  val content: String,
  val createdAt: String,
  val isMine: Boolean,
)

data class AdminNotification(
  val id: String,
  val title: String,
  val body: String,
  val severity: String,
  val targetScope: String,
  val isRead: Boolean,
  val createdAt: String,
)

sealed interface ChatPeersResult {
  data class Success(val peers: List<ChatPeer>, val groups: List<ChatGroup>) : ChatPeersResult
  data class Error(val message: String) : ChatPeersResult
}

sealed interface ChatMessagesResult {
  data class Success(val messages: List<ChatMessage>) : ChatMessagesResult
  data class Error(val message: String) : ChatMessagesResult
}

sealed interface NotificationsResult {
  data class Success(val items: List<AdminNotification>, val unreadCount: Int) : NotificationsResult
  data class Error(val message: String) : NotificationsResult
}

sealed interface SimpleRpcResult {
  data class Success(val id: String = "", val message: String = "") : SimpleRpcResult
  data class Error(val message: String) : SimpleRpcResult
}

/**
 * Client RPC HTTPS sécurisé pour les fonctions sociales PR-Turbo :
 * - Chat communautaire (Global / Privé DM / Groupe) identifié par le pseudo unique du bot.
 * - Profil synchronisé (bio, avatar emoji, thème, style d'affichage).
 * - Boîte de réception des notifications envoyées par l'administrateur.
 */
object PrTurboSocialClient {
  private fun requireToken(): String? = LicenseManager.currentBotToken().takeIf { it.isNotBlank() }

  suspend fun fetchPeersAndGroups(): ChatPeersResult = withContext(Dispatchers.IO) {
    val token = requireToken() ?: return@withContext ChatPeersResult.Error("Bot non activé.")
    val payload = JSONObject().put("p_bot_token", token).toString()
    val (code, body) = LicenseManager.postAuthorizedRpc("fetch_chat_peers_and_groups", payload)
    if (code !in 200..299) {
      return@withContext ChatPeersResult.Error(parseError(body, "Impossible de charger les membres du chat."))
    }
    runCatching {
      val obj = JSONObject(body)
      if (!obj.optBoolean("ok", false)) {
        return@runCatching ChatPeersResult.Error(obj.optString("message", "Erreur chat."))
      }
      val peersJson = obj.optJSONArray("peers") ?: JSONArray()
      val peers = buildList {
        for (i in 0 until peersJson.length()) {
          val p = peersJson.getJSONObject(i)
          add(
            ChatPeer(
              botId = p.optString("id"),
              pseudo = p.optString("pseudo"),
              avatarEmoji = p.optString("avatar_emoji").ifBlank { "⚡" },
              isOnline = p.optBoolean("is_online", false),
            ),
          )
        }
      }
      val groupsJson = obj.optJSONArray("groups") ?: JSONArray()
      val groups = buildList {
        for (i in 0 until groupsJson.length()) {
          val g = groupsJson.getJSONObject(i)
          add(
            ChatGroup(
              id = g.optString("id"),
              name = g.optString("name"),
              createdByPseudo = g.optString("created_by_pseudo"),
              memberCount = g.optInt("member_count", 0),
            ),
          )
        }
      }
      ChatPeersResult.Success(peers, groups)
    }.getOrElse {
      ChatPeersResult.Error("Réponse chat invalide.")
    }
  }

  suspend fun fetchMessages(
    channelType: String,
    peerBotId: String? = null,
    groupId: String? = null,
    limit: Int = 80,
  ): ChatMessagesResult = withContext(Dispatchers.IO) {
    val token = requireToken() ?: return@withContext ChatMessagesResult.Error("Bot non activé.")
    val myPseudo = LicenseManager.state.value.botPseudo
    val payload = JSONObject()
      .put("p_bot_token", token)
      .put("p_channel_type", channelType)
      .put("p_peer_bot_id", peerBotId?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
      .put("p_group_id", groupId?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
      .put("p_limit", limit.coerceIn(1, 200))
      .toString()

    val (code, body) = LicenseManager.postAuthorizedRpc("fetch_chat_messages", payload)
    if (code !in 200..299) {
      return@withContext ChatMessagesResult.Error(parseError(body, "Impossible de charger les messages."))
    }
    runCatching {
      val obj = JSONObject(body)
      if (!obj.optBoolean("ok", false)) {
        return@runCatching ChatMessagesResult.Error(obj.optString("message", "Erreur messages."))
      }
      val arr = obj.optJSONArray("messages") ?: JSONArray()
      val items = buildList {
        for (i in 0 until arr.length()) {
          val m = arr.getJSONObject(i)
          val sender = m.optString("sender_pseudo")
          add(
            ChatMessage(
              id = m.optString("id"),
              senderPseudo = sender,
              senderAvatar = m.optString("sender_avatar").ifBlank { "⚡" },
              content = m.optString("content"),
              createdAt = m.optString("created_at"),
              isMine = m.optBoolean("is_mine", sender.equals(myPseudo, ignoreCase = true)),
            ),
          )
        }
      }
      ChatMessagesResult.Success(items)
    }.getOrElse {
      ChatMessagesResult.Error("Format des messages invalide.")
    }
  }

  suspend fun sendMessage(
    channelType: String,
    content: String,
    peerBotId: String? = null,
    groupId: String? = null,
  ): SimpleRpcResult = withContext(Dispatchers.IO) {
    val token = requireToken() ?: return@withContext SimpleRpcResult.Error("Bot non activé.")
    val trimmed = content.trim().take(1000)
    if (trimmed.isEmpty()) return@withContext SimpleRpcResult.Error("Message vide.")
    val payload = JSONObject()
      .put("p_bot_token", token)
      .put("p_channel_type", channelType)
      .put("p_content", trimmed)
      .put("p_peer_bot_id", peerBotId?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
      .put("p_group_id", groupId?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
      .toString()

    val (code, body) = LicenseManager.postAuthorizedRpc("send_chat_message", payload)
    if (code !in 200..299) {
      return@withContext SimpleRpcResult.Error(parseError(body, "Envoi impossible."))
    }
    runCatching {
      val obj = JSONObject(body)
      if (obj.optBoolean("ok", false)) {
        SimpleRpcResult.Success(id = obj.optString("id"))
      } else {
        SimpleRpcResult.Error(obj.optString("message", "Message refusé."))
      }
    }.getOrElse { SimpleRpcResult.Error("Réponse serveur illisible.") }
  }

  suspend fun createGroup(name: String, memberBotIds: List<String>): SimpleRpcResult = withContext(Dispatchers.IO) {
    val token = requireToken() ?: return@withContext SimpleRpcResult.Error("Bot non activé.")
    val cleanName = name.trim().take(48)
    if (cleanName.length < 3) return@withContext SimpleRpcResult.Error("Nom du groupe : 3 caractères minimum.")
    val idsArray = JSONArray()
    memberBotIds.distinct().forEach { idsArray.put(it) }
    val payload = JSONObject()
      .put("p_bot_token", token)
      .put("p_name", cleanName)
      .put("p_member_ids", idsArray)
      .toString()

    val (code, body) = LicenseManager.postAuthorizedRpc("create_chat_group", payload)
    if (code !in 200..299) {
      return@withContext SimpleRpcResult.Error(parseError(body, "Impossible de créer le groupe."))
    }
    runCatching {
      val obj = JSONObject(body)
      if (obj.optBoolean("ok", false)) {
        SimpleRpcResult.Success(id = obj.optString("group_id"), message = "Groupe créé ✓")
      } else {
        SimpleRpcResult.Error(obj.optString("message", "Création impossible."))
      }
    }.getOrElse { SimpleRpcResult.Error("Réponse serveur illisible.") }
  }

  suspend fun updateProfile(
    bio: String,
    avatarEmoji: String,
    themeId: String,
    displayStyle: String,
  ): SimpleRpcResult = withContext(Dispatchers.IO) {
    val token = requireToken() ?: return@withContext SimpleRpcResult.Error("Bot non activé.")
    val payload = JSONObject()
      .put("p_bot_token", token)
      .put("p_bio", bio.trim().take(180))
      .put("p_avatar_emoji", avatarEmoji.trim().take(8))
      .put("p_theme_id", themeId.trim().take(40))
      .put("p_display_style", displayStyle.trim().take(24))
      .toString()

    val (code, body) = LicenseManager.postAuthorizedRpc("update_bot_profile", payload)
    if (code !in 200..299) {
      return@withContext SimpleRpcResult.Error(parseError(body, "Synchronisation profil impossible."))
    }
    runCatching {
      val obj = JSONObject(body)
      if (obj.optBoolean("ok", false)) {
        LicenseManager.updateProfileSnapshot(bio.trim().take(180), avatarEmoji, themeId, displayStyle)
        SimpleRpcResult.Success(message = "Profil synchronisé ✓")
      } else {
        SimpleRpcResult.Error(obj.optString("message", "Erreur profil."))
      }
    }.getOrElse { SimpleRpcResult.Error("Réponse serveur illisible.") }
  }

  suspend fun fetchNotifications(): NotificationsResult = withContext(Dispatchers.IO) {
    val token = requireToken() ?: return@withContext NotificationsResult.Error("Bot non activé.")
    val payload = JSONObject().put("p_bot_token", token).toString()
    val (code, body) = LicenseManager.postAuthorizedRpc("fetch_bot_notifications", payload)
    if (code !in 200..299) {
      return@withContext NotificationsResult.Error(parseError(body, "Impossible de charger les notifications."))
    }
    runCatching {
      val obj = JSONObject(body)
      if (!obj.optBoolean("ok", false)) {
        return@runCatching NotificationsResult.Error(obj.optString("message", "Erreur notifications."))
      }
      val arr = obj.optJSONArray("notifications") ?: JSONArray()
      val items = buildList {
        for (i in 0 until arr.length()) {
          val n = arr.getJSONObject(i)
          add(
            AdminNotification(
              id = n.optString("id"),
              title = n.optString("title"),
              body = n.optString("body"),
              severity = n.optString("severity", "info"),
              targetScope = n.optString("target_scope", "all"),
              isRead = n.optBoolean("is_read", false),
              createdAt = n.optString("created_at"),
            ),
          )
        }
      }
      val unread = items.count { !it.isRead }
      LicenseManager.updateUnreadNotifications(unread)
      NotificationsResult.Success(items, unread)
    }.getOrElse {
      NotificationsResult.Error("Réponse notifications invalide.")
    }
  }

  suspend fun markNotificationRead(notificationId: String): SimpleRpcResult = withContext(Dispatchers.IO) {
    val token = requireToken() ?: return@withContext SimpleRpcResult.Error("Bot non activé.")
    val payload = JSONObject()
      .put("p_bot_token", token)
      .put("p_notification_id", notificationId)
      .toString()
    val (code, body) = LicenseManager.postAuthorizedRpc("mark_notification_read", payload)
    if (code !in 200..299) {
      return@withContext SimpleRpcResult.Error(parseError(body, "Mise à jour impossible."))
    }
    runCatching {
      val obj = JSONObject(body)
      if (obj.optBoolean("ok", false)) SimpleRpcResult.Success()
      else SimpleRpcResult.Error(obj.optString("message", "Erreur."))
    }.getOrElse { SimpleRpcResult.Error("Réponse illisible.") }
  }

  private fun parseError(body: String, fallback: String): String =
    runCatching {
      JSONObject(body).optString("message", fallback).ifBlank { fallback }
    }.getOrDefault(fallback)
}
