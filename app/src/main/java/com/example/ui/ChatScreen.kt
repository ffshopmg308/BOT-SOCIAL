package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.licensing.LicenseState
import com.example.social.ChatGroup
import com.example.social.ChatMessage
import com.example.social.ChatMessagesResult
import com.example.social.ChatPeer
import com.example.social.ChatPeersResult
import com.example.social.PrTurboSocialClient
import com.example.social.SimpleRpcResult
import com.example.ui.theme.LocalPrTurboTheme
import kotlinx.coroutines.launch

private enum class ChatMode(val rpcType: String, val label: String, val icon: ImageVector) {
  GLOBAL("global", "Global", Icons.Rounded.Public),
  DM("dm", "Privé (DM)", Icons.Rounded.Person),
  GROUP("group", "Groupes", Icons.Rounded.Group),
}

@Composable
fun ChatScreen(
  licenseState: LicenseState,
  onBack: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val palette = LocalPrTurboTheme.current
  val scope = rememberCoroutineScope()
  val listState = rememberLazyListState()

  var mode by rememberSaveable { mutableStateOf(ChatMode.GLOBAL) }
  var peers by remember { mutableStateOf<List<ChatPeer>>(emptyList()) }
  var groups by remember { mutableStateOf<List<ChatGroup>>(emptyList()) }
  var selectedPeerId by rememberSaveable { mutableStateOf<String?>(null) }
  var selectedGroupId by rememberSaveable { mutableStateOf<String?>(null) }

  var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
  var isLoading by remember { mutableStateOf(false) }
  var isSending by remember { mutableStateOf(false) }
  var errorMsg by remember { mutableStateOf<String?>(null) }
  var messageInput by rememberSaveable { mutableStateOf("") }
  var showCreateGroup by remember { mutableStateOf(false) }

  fun reloadAll() {
    scope.launch {
      isLoading = true
      errorMsg = null
      when (val r = PrTurboSocialClient.fetchPeersAndGroups()) {
        is ChatPeersResult.Success -> {
          peers = r.peers
          groups = r.groups
          if (selectedPeerId == null && r.peers.isNotEmpty()) selectedPeerId = r.peers.first().botId
          if (selectedGroupId == null && r.groups.isNotEmpty()) selectedGroupId = r.groups.first().id
        }
        is ChatPeersResult.Error -> errorMsg = r.message
      }
      val canLoadMessages = when (mode) {
        ChatMode.GLOBAL -> true
        ChatMode.DM -> !selectedPeerId.isNullOrBlank()
        ChatMode.GROUP -> !selectedGroupId.isNullOrBlank()
      }
      if (canLoadMessages) {
        when (
          val m = PrTurboSocialClient.fetchMessages(
            channelType = mode.rpcType,
            peerBotId = if (mode == ChatMode.DM) selectedPeerId else null,
            groupId = if (mode == ChatMode.GROUP) selectedGroupId else null,
          )
        ) {
          is ChatMessagesResult.Success -> messages = m.messages
          is ChatMessagesResult.Error -> errorMsg = m.message
        }
      } else {
        messages = emptyList()
      }
      isLoading = false
    }
  }

  LaunchedEffect(mode, selectedPeerId, selectedGroupId) {
    reloadAll()
  }

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(palette.bg),
  ) {
    // Header
    Surface(
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (onBack != null) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).testTag("chat_back_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = palette.textPrimary)
          }
        } else {
          Spacer(Modifier.width(8.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
          Text("Chat PR-Turbo", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
          Text(
            text = "${licenseState.avatarEmoji} ${licenseState.botPseudo.ifBlank { "Mon bot" }} • ${peers.size} membres",
            fontSize = 11.sp,
            color = palette.textSecondary,
          )
        }
        if (mode == ChatMode.GROUP) {
          IconButton(
            onClick = { showCreateGroup = true },
            modifier = Modifier.size(48.dp).testTag("chat_create_group_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "Créer un groupe", tint = palette.primary)
          }
        }
        IconButton(
          onClick = { reloadAll() },
          enabled = !isLoading,
          modifier = Modifier.size(48.dp).testTag("chat_refresh_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = palette.textSecondary)
        }
      }
    }

    // Channel tabs
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = palette.surfaceHigh,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
      Row(modifier = Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ChatMode.entries.forEach { tab ->
          val active = mode == tab
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (active) palette.primary else palette.surfaceHigh,
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(10.dp))
              .clickable { mode = tab }
              .testTag("chat_tab_${tab.rpcType}"),
          ) {
            Row(
              modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center,
            ) {
              Icon(
                tab.icon,
                contentDescription = null,
                tint = if (active) palette.onPrimary else palette.textSecondary,
                modifier = Modifier.size(15.dp),
              )
              Spacer(Modifier.width(4.dp))
              Text(
                tab.label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (active) palette.onPrimary else palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }

    // Peer / Group selector strip
    if (mode == ChatMode.DM) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (peers.isEmpty()) {
          Text("Aucun autre bot disponible pour le moment.", fontSize = 11.sp, color = palette.textMuted, modifier = Modifier.padding(8.dp))
        } else {
          peers.forEach { peer ->
            val selected = selectedPeerId == peer.botId
            Surface(
              shape = RoundedCornerShape(99.dp),
              color = if (selected) palette.primarySoft else palette.surface,
              border = BorderStroke(1.dp, if (selected) palette.primary else palette.border),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(99.dp))
                .clickable { selectedPeerId = peer.botId }
                .testTag("chat_peer_${peer.pseudo}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (peer.isOnline) palette.secondary else palette.textMuted.copy(alpha = 0.45f)),
                )
                Text(
                  text = "${peer.avatarEmoji} ${peer.pseudo}",
                  fontSize = 11.sp,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  color = if (selected) palette.primary else palette.textPrimary,
                )
              }
            }
          }
        }
      }
    } else if (mode == ChatMode.GROUP) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (groups.isEmpty()) {
          Surface(
            shape = RoundedCornerShape(99.dp),
            color = palette.primarySoft,
            border = BorderStroke(1.dp, palette.primary),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(99.dp))
              .clickable { showCreateGroup = true }
              .testTag("chat_empty_create_group"),
          ) {
            Text(
              "+ Créer mon premier groupe",
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              color = palette.primary,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
        } else {
          groups.forEach { group ->
            val selected = selectedGroupId == group.id
            Surface(
              shape = RoundedCornerShape(99.dp),
              color = if (selected) palette.primarySoft else palette.surface,
              border = BorderStroke(1.dp, if (selected) palette.primary else palette.border),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(99.dp))
                .clickable { selectedGroupId = group.id }
                .testTag("chat_group_${group.id}"),
            ) {
              Text(
                text = "${group.name} (${group.memberCount})",
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) palette.primary else palette.textPrimary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              )
            }
          }
        }
      }
    }

    if (!errorMsg.isNullOrBlank()) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.dangerSoft,
        border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
      ) {
        Text(
          text = errorMsg.orEmpty(),
          fontSize = 11.sp,
          color = palette.textPrimary,
          modifier = Modifier.padding(10.dp),
        )
      }
    }

    // Message list
    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      when {
        isLoading && messages.isEmpty() -> {
          CircularProgressIndicator(color = palette.primary, modifier = Modifier.align(Alignment.Center))
        }
        messages.isEmpty() -> {
          Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(36.dp))
            Text("Aucun message ici", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = palette.textPrimary)
            Text(
              text = when (mode) {
                ChatMode.GLOBAL -> "Lance la discussion avec les autres bots PR-Turbo !"
                ChatMode.DM -> "Choisis un pseudo ci-dessus pour envoyer un message privé."
                ChatMode.GROUP -> "Sélectionne ou crée un groupe pour discuter à plusieurs."
              },
              fontSize = 12.sp,
              color = palette.textSecondary,
            )
          }
        }
        else -> {
          LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(messages, key = { it.id }) { m ->
              ChatMessageBubble(m)
            }
          }
        }
      }
    }

    // Input bar
    val canSend = messageInput.isNotBlank() && !isSending && when (mode) {
      ChatMode.GLOBAL -> true
      ChatMode.DM -> !selectedPeerId.isNullOrBlank()
      ChatMode.GROUP -> !selectedGroupId.isNullOrBlank()
    }
    Surface(
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = messageInput,
          onValueChange = { if (it.length <= 1000) messageInput = it },
          placeholder = {
            Text(
              when (mode) {
                ChatMode.GLOBAL -> "Message global…"
                ChatMode.DM -> "Message privé…"
                ChatMode.GROUP -> "Message au groupe…"
              },
              fontSize = 13.sp,
              color = palette.textMuted,
            )
          },
          maxLines = 3,
          shape = RoundedCornerShape(16.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            focusedBorderColor = palette.primary,
            unfocusedBorderColor = palette.border,
            cursorColor = palette.primary,
            focusedContainerColor = palette.surfaceHigh,
            unfocusedContainerColor = palette.surfaceHigh,
          ),
          modifier = Modifier.weight(1f).testTag("chat_message_input"),
        )
        Surface(
          shape = CircleShape,
          color = if (canSend) palette.primary else palette.surfaceHigh,
          modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = canSend) {
              val text = messageInput
              messageInput = ""
              scope.launch {
                isSending = true
                when (
                  val r = PrTurboSocialClient.sendMessage(
                    channelType = mode.rpcType,
                    content = text,
                    peerBotId = if (mode == ChatMode.DM) selectedPeerId else null,
                    groupId = if (mode == ChatMode.GROUP) selectedGroupId else null,
                  )
                ) {
                  is SimpleRpcResult.Success -> reloadAll()
                  is SimpleRpcResult.Error -> {
                    errorMsg = r.message
                    messageInput = text
                  }
                }
                isSending = false
              }
            }
            .testTag("chat_send_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            if (isSending) {
              CircularProgressIndicator(color = palette.onPrimary, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            } else {
              Icon(
                Icons.AutoMirrored.Rounded.Send,
                contentDescription = "Envoyer",
                tint = if (canSend) palette.onPrimary else palette.textMuted,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }

  if (showCreateGroup) {
    CreateGroupDialog(
      peers = peers,
      onDismiss = { showCreateGroup = false },
      onCreate = { name, memberIds ->
        scope.launch {
          when (val r = PrTurboSocialClient.createGroup(name, memberIds)) {
            is SimpleRpcResult.Success -> {
              showCreateGroup = false
              if (r.id.isNotBlank()) selectedGroupId = r.id
              reloadAll()
            }
            is SimpleRpcResult.Error -> errorMsg = r.message
          }
        }
      },
    )
  }
}

@Composable
private fun ChatMessageBubble(msg: ChatMessage) {
  val palette = LocalPrTurboTheme.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (msg.isMine) Arrangement.End else Arrangement.Start,
  ) {
    Surface(
      shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (msg.isMine) 18.dp else 4.dp,
        bottomEnd = if (msg.isMine) 4.dp else 18.dp,
      ),
      color = if (msg.isMine) palette.primary else palette.surface,
      border = if (msg.isMine) null else BorderStroke(1.dp, palette.border),
      modifier = Modifier.widthIn(max = 300.dp),
    ) {
      Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!msg.isMine) {
          Text(
            text = "${msg.senderAvatar} ${msg.senderPseudo}",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = palette.primary,
          )
        }
        Text(
          text = msg.content,
          fontSize = 13.sp,
          lineHeight = 18.sp,
          color = if (msg.isMine) palette.onPrimary else palette.textPrimary,
        )
      }
    }
  }
}

@Composable
private fun CreateGroupDialog(
  peers: List<ChatPeer>,
  onDismiss: () -> Unit,
  onCreate: (name: String, memberIds: List<String>) -> Unit,
) {
  val palette = LocalPrTurboTheme.current
  var groupName by rememberSaveable { mutableStateOf("") }
  val selectedIds = remember { mutableStateListOf<String>() }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Nouveau groupe", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
          IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = palette.textSecondary)
          }
        }
        OutlinedTextField(
          value = groupName,
          onValueChange = { if (it.length <= 48) groupName = it },
          label = { Text("Nom du groupe") },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            focusedBorderColor = palette.primary,
            unfocusedBorderColor = palette.border,
          ),
          modifier = Modifier.fillMaxWidth().testTag("chat_group_name_input"),
        )
        Text("Membres à inviter (${selectedIds.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textSecondary)
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .verticalScroll(rememberScrollState()),
        ) {
          peers.forEach { peer ->
            val checked = selectedIds.contains(peer.botId)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                  if (checked) selectedIds.remove(peer.botId) else selectedIds.add(peer.botId)
                }
                .padding(horizontal = 6.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = checked,
                onCheckedChange = {
                  if (it) { if (!selectedIds.contains(peer.botId)) selectedIds.add(peer.botId) }
                  else selectedIds.remove(peer.botId)
                },
                colors = CheckboxDefaults.colors(checkedColor = palette.primary),
              )
              Text("${peer.avatarEmoji} ${peer.pseudo}", fontSize = 13.sp, color = palette.textPrimary)
            }
          }
        }
        Button(
          onClick = { onCreate(groupName, selectedIds.toList()) },
          enabled = groupName.trim().length >= 3,
          colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("chat_group_confirm_button"),
        ) {
          Text("Créer le groupe", fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}
