package com.example.afree

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class ActivationResult(
  val ok: Boolean,
  val botId: String = "",
  val botToken: String = "",
  val pseudo: String = "",
  val isActive: Boolean = true,
  val maintenanceActive: Boolean = false,
  val maintenanceMessage: String = "",
  val message: String = "",
)

data class HeartbeatResult(
  val ok: Boolean,
  val unauthorized: Boolean = false,
  val botId: String = "",
  val pseudo: String = "",
  val bio: String = "",
  val avatarEmoji: String = "🤖",
  val themeId: String = "",
  val displayStyle: String = "",
  val isActive: Boolean = true,
  val isBanned: Boolean = false,
  val bannedUntil: String = "",
  val maintenanceActive: Boolean = false,
  val maintenanceMessage: String = "",
  val unreadNotifications: Int = 0,
  val message: String = "",
)

data class ChatPeersResult(
  val ok: Boolean,
  val selfId: String = "",
  val selfPseudo: String = "",
  val peers: List<ChatPeer> = emptyList(),
  val groups: List<ChatGroup> = emptyList(),
  val message: String = "",
)

/**
 * Client réseau sécurisé HTTPS-only pour Supabase RPC.
 * - Toutes les tables sont verrouillées côté serveur par RLS : aucun accès direct table.
 * - Aucun code d'activation ni clé privée n'est jamais exposé aux autres utilisateurs ni à l'IA.
 */
object SupabaseBotClient {
  private val baseUrl: String
    get() = BuildConfig.SUPABASE_URL.trim().trimEnd('/')

  private val anonKey: String
    get() = BuildConfig.SUPABASE_ANON_KEY.trim()

  val isConfigured: Boolean
    get() = baseUrl.startsWith("https://", ignoreCase = true) && anonKey.length > 20

  private suspend fun callRpc(name: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
    if (!isConfigured) {
      return@withContext JSONObject()
        .put("ok", false)
        .put("message", "Configuration cloud absente (mode local uniquement).")
    }
    if (!baseUrl.startsWith("https://", ignoreCase = true)) {
      return@withContext JSONObject()
        .put("ok", false)
        .put("message", "Connexion refusée : HTTPS obligatoire.")
    }

    var conn: HttpURLConnection? = null
    try {
      val endpoint = URL("$baseUrl/rest/v1/rpc/$name")
      conn = (endpoint.openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 10_000
        readTimeout = 12_000
        doOutput = true
        useCaches = false
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        setRequestProperty("apikey", anonKey)
        setRequestProperty("Authorization", "Bearer $anonKey")
      }
      OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
        writer.write(body.toString())
        writer.flush()
      }
      val status = conn.responseCode
      val stream = if (status in 200..299) conn.inputStream else conn.errorStream
      val raw = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
      val parsed = runCatching { JSONObject(raw) }.getOrNull()
      if (status !in 200..299) {
        val errMsg = parsed?.optString("message").orEmpty().ifBlank { "Erreur serveur ($status)" }
        return@withContext JSONObject().put("ok", false).put("message", errMsg)
      }
      parsed ?: JSONObject().put("ok", false).put("message", "Réponse serveur invalide.")
    } catch (e: Exception) {
      JSONObject().put("ok", false).put("message", e.localizedMessage ?: "Erreur réseau")
    } finally {
      conn?.disconnect()
    }
  }

  suspend fun activate(code: String, pseudo: String, deviceId: String, appVersion: String): ActivationResult {
    val res = callRpc(
      "activate_bot_code",
      JSONObject()
        .put("p_code", code)
        .put("p_pseudo", pseudo)
        .put("p_device_id", deviceId)
        .put("p_app_version", appVersion),
    )
    return ActivationResult(
      ok = res.optBoolean("ok", false),
      botId = res.optString("bot_id"),
      botToken = res.optString("bot_token"),
      pseudo = res.optString("pseudo"),
      isActive = res.optBoolean("is_active", true),
      maintenanceActive = res.optBoolean("maintenance_active", false),
      maintenanceMessage = res.optString("maintenance_message"),
      message = res.optString("message"),
    )
  }

  suspend fun heartbeat(
    botToken: String,
    likes: Int,
    totalTasks: Int,
    appVersion: String,
  ): HeartbeatResult {
    val res = callRpc(
      "bot_heartbeat",
      JSONObject()
        .put("p_bot_token", botToken)
        .put("p_follows", 0)
        .put("p_likes", likes)
        .put("p_total_tasks", totalTasks)
        .put("p_earnings_usd", 0)
        .put("p_app_version", appVersion),
    )
    val errCode = res.optString("code")
    return HeartbeatResult(
      ok = res.optBoolean("ok", false),
      unauthorized = errCode == "UNAUTHORIZED" || errCode == "NOT_FOUND",
      botId = res.optString("bot_id"),
      pseudo = res.optString("pseudo"),
      bio = res.optString("bio"),
      avatarEmoji = res.optString("avatar_emoji", "🤖"),
      themeId = res.optString("theme_id"),
      displayStyle = res.optString("display_style"),
      isActive = res.optBoolean("is_active", true),
      isBanned = res.optBoolean("is_banned", false),
      bannedUntil = res.optString("banned_until"),
      maintenanceActive = res.optBoolean("maintenance_active", false),
      maintenanceMessage = res.optString("maintenance_message"),
      unreadNotifications = res.optInt("unread_notifications", 0),
      message = res.optString("message"),
    )
  }

  suspend fun updateProfile(
    botToken: String,
    bio: String,
    avatarEmoji: String,
    themeId: String,
    displayStyle: String,
  ): Boolean {
    val res = callRpc(
      "bot_update_profile",
      JSONObject()
        .put("p_bot_token", botToken)
        .put("p_bio", bio)
        .put("p_avatar_emoji", avatarEmoji)
        .put("p_theme_id", themeId)
        .put("p_display_style", displayStyle),
    )
    return res.optBoolean("ok", false)
  }

  suspend fun rotateToken(botToken: String): Pair<Boolean, String> {
    val res = callRpc("bot_rotate_token", JSONObject().put("p_bot_token", botToken))
    return res.optBoolean("ok", false) to res.optString("bot_token")
  }

  suspend fun getNotifications(botToken: String): List<AdminNotificationItem> {
    val res = callRpc(
      "bot_get_notifications",
      JSONObject().put("p_bot_token", botToken).put("p_limit", 40),
    )
    if (!res.optBoolean("ok", false)) return emptyList()
    val arr = res.optJSONArray("notifications") ?: return emptyList()
    return List(arr.length()) { idx ->
      val o = arr.optJSONObject(idx) ?: JSONObject()
      AdminNotificationItem(
        id = o.optString("id"),
        title = o.optString("title"),
        message = o.optString("message"),
        severity = o.optString("severity", "info"),
        targetType = o.optString("target_type", "all"),
        createdAt = o.optString("created_at"),
        isRead = o.optBoolean("is_read", false),
      )
    }
  }

  suspend fun markAllNotificationsRead(botToken: String): Boolean {
    val res = callRpc(
      "bot_mark_notifications_read",
      JSONObject().put("p_bot_token", botToken),
    )
    return res.optBoolean("ok", false)
  }

  suspend fun listChatPeers(botToken: String): ChatPeersResult {
    val res = callRpc("bot_list_chat_peers", JSONObject().put("p_bot_token", botToken))
    if (!res.optBoolean("ok", false)) {
      return ChatPeersResult(ok = false, message = res.optString("message"))
    }
    val peersArr = res.optJSONArray("peers") ?: JSONArray()
    val peers = List(peersArr.length()) { i ->
      val o = peersArr.optJSONObject(i) ?: JSONObject()
      ChatPeer(
        id = o.optString("id"),
        pseudo = o.optString("pseudo"),
        avatarEmoji = o.optString("avatar_emoji", "🤖").ifBlank { "🤖" },
        bio = o.optString("bio"),
        themeId = o.optString("theme_id"),
        likesDone = o.optInt("likes_done", 0),
        isOnline = o.optBoolean("is_online", false),
      )
    }
    val groupsArr = res.optJSONArray("groups") ?: JSONArray()
    val groups = List(groupsArr.length()) { i ->
      val o = groupsArr.optJSONObject(i) ?: JSONObject()
      ChatGroup(
        id = o.optString("id"),
        name = o.optString("name"),
        description = o.optString("description"),
        memberCount = o.optInt("member_count", 0),
        isMember = o.optBoolean("is_member", false),
      )
    }
    return ChatPeersResult(
      ok = true,
      selfId = res.optString("self_id"),
      selfPseudo = res.optString("self_pseudo"),
      peers = peers,
      groups = groups,
    )
  }

  suspend fun createChatGroup(
    botToken: String,
    name: String,
    description: String,
    memberIds: List<String>,
  ): Pair<Boolean, String> {
    val arr = JSONArray()
    memberIds.forEach { arr.put(it) }
    val res = callRpc(
      "bot_create_chat_group",
      JSONObject()
        .put("p_bot_token", botToken)
        .put("p_name", name)
        .put("p_description", description)
        .put("p_member_ids", arr),
    )
    return res.optBoolean("ok", false) to res.optString("message", res.optString("group_id"))
  }

  suspend fun joinChatGroup(botToken: String, groupId: String): Boolean {
    val res = callRpc(
      "bot_join_chat_group",
      JSONObject().put("p_bot_token", botToken).put("p_group_id", groupId),
    )
    return res.optBoolean("ok", false)
  }

  suspend fun getChatMessages(
    botToken: String,
    channel: ChatChannelType,
    peerBotId: String? = null,
    groupId: String? = null,
  ): List<ChatMessage> {
    val payload = JSONObject()
      .put("p_bot_token", botToken)
      .put("p_channel_type", channel.rpcKey)
      .put("p_limit", 80)
    if (!peerBotId.isNullOrBlank()) payload.put("p_peer_bot_id", peerBotId)
    if (!groupId.isNullOrBlank()) payload.put("p_group_id", groupId)

    val res = callRpc("bot_get_chat_messages", payload)
    if (!res.optBoolean("ok", false)) return emptyList()
    val arr = res.optJSONArray("messages") ?: return emptyList()
    return List(arr.length()) { i ->
      val o = arr.optJSONObject(i) ?: JSONObject()
      ChatMessage(
        id = o.optString("id"),
        channelType = o.optString("channel_type"),
        senderPseudo = o.optString("sender_pseudo"),
        senderEmoji = o.optString("sender_emoji", "🤖").ifBlank { "🤖" },
        body = o.optString("body"),
        createdAt = o.optString("created_at"),
        isMine = o.optBoolean("is_mine", false),
      )
    }
  }

  suspend fun sendChatMessage(
    botToken: String,
    channel: ChatChannelType,
    body: String,
    peerBotId: String? = null,
    groupId: String? = null,
  ): Pair<Boolean, String> {
    val payload = JSONObject()
      .put("p_bot_token", botToken)
      .put("p_channel_type", channel.rpcKey)
      .put("p_body", body)
    if (!peerBotId.isNullOrBlank()) payload.put("p_peer_bot_id", peerBotId)
    if (!groupId.isNullOrBlank()) payload.put("p_group_id", groupId)

    val res = callRpc("bot_send_chat_message", payload)
    return res.optBoolean("ok", false) to res.optString("message")
  }
}
