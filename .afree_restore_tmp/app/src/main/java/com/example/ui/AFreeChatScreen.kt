package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.afree.AFreeCoordinator
import com.example.afree.AFreeState
import com.example.afree.ChatChannelType
import com.example.afree.ChatGroup
import com.example.afree.ChatMessage
import com.example.afree.ChatPeer
import com.example.afree.SupabaseBotClient
import com.example.ui.theme.LocalAFreeTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AFreeChatScreen(
  state: AFreeState,
  onOpenActivation: () -> Unit,
) {
  val theme = LocalAFreeTheme.current
  val scope = rememberCoroutineScope()
  val botToken = AFreeCoordinator.currentBotToken()

  var activeChannel by remember { mutableStateOf(ChatChannelType.GLOBAL) }
  var selectedPeer by remember { mutableStateOf<ChatPeer?>(null) }
  var selectedGroup by remember { mutableStateOf<ChatGroup?>(null) }

  var peers by remember { mutableStateOf<List<ChatPeer>>(emptyList()) }
  var groups by remember { mutableStateOf<List<ChatGroup>>(emptyList()) }
  var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
  var loading by remember { mutableStateOf(false) }
  var sending by remember { mutableStateOf(false) }
  var errorMsg by remember { mutableStateOf<String?>(null) }

  var draft by remember { mutableStateOf("") }
  var peerSearch by remember { mutableStateOf("") }
  var showCreateGroup by remember { mutableStateOf(false) }

  BackHandler(enabled = selectedPeer != null || selectedGroup != null) {
    selectedPeer = null
    selectedGroup = null
    messages = emptyList()
  }

  suspend fun reloadDirectoryAndMessages(showSpinner: Boolean = false) {
    if (botToken.isBlank() || !SupabaseBotClient.isConfigured) return
    if (showSpinner) loading = true
    val dir = SupabaseBotClient.listChatPeers(botToken)
    if (dir.ok) {
      peers = dir.peers
      groups = dir.groups
      errorMsg = null
    } else if (dir.message.isNotBlank()) {
      errorMsg = dir.message
    }

    val shouldLoadMessages = when (activeChannel) {
      ChatChannelType.GLOBAL -> true
      ChatChannelType.DM -> selectedPeer != null
      ChatChannelType.GROUP -> selectedGroup != null
    }
    if (shouldLoadMessages) {
      messages = SupabaseBotClient.getChatMessages(
        botToken = botToken,
        channel = activeChannel,
        peerBotId = selectedPeer?.id,
        groupId = selectedGroup?.id,
      )
    }
    loading = false
  }

  LaunchedEffect(botToken, activeChannel, selectedPeer?.id, selectedGroup?.id) {
    if (botToken.isNotBlank() && SupabaseBotClient.isConfigured) {
      reloadDirectoryAndMessages(showSpinner = true)
      while (true) {
        delay(6_000L)
        reloadDirectoryAndMessages(showSpinner = false)
      }
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // En-tête Chat avec identité du bot
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(state.profile.avatarEmoji, fontSize = 22.sp)
        Column {
          Text("Chat Communautaire", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
          Text("Pseudo : ${state.profile.pseudo}", color = theme.primaryLight, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
      }
      if (botToken.isNotBlank() && SupabaseBotClient.isConfigured) {
        IconButton(
          onClick = { scope.launch { reloadDirectoryAndMessages(showSpinner = true) } },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("chat_refresh_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser chat", tint = theme.textSecondary)
        }
      }
    }

    if (!state.profile.cloudConfigured || !state.profile.isActivated || botToken.isBlank()) {
      ThemedCard(highlighted = true) {
        Text("Messagerie cloud verrouillée", color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
          if (!state.profile.cloudConfigured) {
            "Configure SUPABASE_URL et SUPABASE_ANON_KEY dans les Secrets AI Studio pour activer le chat Global, Individuel et Groupes."
          } else {
            "Active ton bot avec un code d'activation pour discuter avec les autres utilisateurs sous le pseudo de ton bot."
          },
          color = theme.textSecondary,
          fontSize = 12.sp,
        )
        Button(
          onClick = onOpenActivation,
          colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("chat_open_activation_btn"),
        ) {
          Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("Activer ma licence", fontWeight = FontWeight.Bold)
        }
      }
      return
    }

    // Sélecteur Global / Individuel / Groupes
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      ChatChannelType.entries.forEach { chan ->
        val selected = activeChannel == chan
        val icon = when (chan) {
          ChatChannelType.GLOBAL -> Icons.Rounded.Public
          ChatChannelType.DM -> Icons.Rounded.Person
          ChatChannelType.GROUP -> Icons.Rounded.Groups
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (selected) theme.primarySoft else theme.surface,
          border = BorderStroke(1.dp, if (selected) theme.primary else theme.border),
          modifier = Modifier
            .weight(1f)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable {
              activeChannel = chan
              selectedPeer = null
              selectedGroup = null
              messages = emptyList()
            }
            .testTag("chat_tab_${chan.rpcKey}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            Icon(icon, contentDescription = chan.label, tint = if (selected) theme.primary else theme.textMuted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(
              chan.label,
              color = if (selected) theme.primaryLight else theme.textSecondary,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
            )
          }
        }
      }
    }

    errorMsg?.let {
      Text(it, color = theme.danger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }

    val showingConversation = activeChannel == ChatChannelType.GLOBAL ||
      (activeChannel == ChatChannelType.DM && selectedPeer != null) ||
      (activeChannel == ChatChannelType.GROUP && selectedGroup != null)

    if (!showingConversation) {
      if (activeChannel == ChatChannelType.DM) {
        OutlinedTextField(
          value = peerSearch,
          onValueChange = { peerSearch = it },
          label = { Text("Rechercher un pseudo de bot…") },
          singleLine = true,
          colors = themedTextFieldColors(),
          modifier = Modifier.fillMaxWidth(),
        )
        val filteredPeers = peers.filter {
          peerSearch.isBlank() || it.pseudo.contains(peerSearch.trim(), ignoreCase = true)
        }
        LazyColumn(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (filteredPeers.isEmpty()) {
            item {
              Text("Aucun autre bot disponible pour le moment.", color = theme.textMuted, fontSize = 13.sp)
            }
          } else {
            items(filteredPeers, key = { it.id }) { peer ->
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = theme.surface,
                border = BorderStroke(1.dp, theme.border),
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable { selectedPeer = peer },
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Text(peer.avatarEmoji, fontSize = 24.sp)
                  Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                      Text(peer.pseudo, color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                      Box(
                        modifier = Modifier
                          .size(8.dp)
                          .clip(CircleShape)
                          .background(if (peer.isOnline) theme.secondary else theme.textMuted),
                      )
                    }
                    Text(
                      peer.bio.ifBlank { "${peer.likesDone} likes réalisés" },
                      color = theme.textMuted,
                      fontSize = 11.sp,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Text("Écrire", color = theme.primaryLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }
      } else if (activeChannel == ChatChannelType.GROUP) {
        Button(
          onClick = { showCreateGroup = true },
          colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("create_group_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Créer un groupe", fontWeight = FontWeight.Bold)
        }
        LazyColumn(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (groups.isEmpty()) {
            item {
              Text("Aucun groupe pour l'instant. Crée le premier !", color = theme.textMuted, fontSize = 13.sp)
            }
          } else {
            items(groups, key = { it.id }) { grp ->
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = theme.surface,
                border = BorderStroke(1.dp, theme.border),
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable {
                    scope.launch {
                      if (!grp.isMember) SupabaseBotClient.joinChatGroup(botToken, grp.id)
                      selectedGroup = grp.copy(isMember = true)
                    }
                  },
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(Icons.Rounded.Groups, contentDescription = null, tint = theme.primary, modifier = Modifier.size(26.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(grp.name, color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                      grp.description.ifBlank { "${grp.memberCount} membre(s)" },
                      color = theme.textMuted,
                      fontSize = 11.sp,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  ThemedStatusPill(
                    text = if (grp.isMember) "Ouvrir" else "Rejoindre",
                    color = if (grp.isMember) theme.secondary else theme.primary,
                  )
                }
              }
            }
          }
        }
      }
    } else {
      // Conversation ouverte (Global, DM ou Groupe)
      if (selectedPeer != null || selectedGroup != null) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = theme.surface,
          border = BorderStroke(1.dp, theme.border),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            IconButton(
              onClick = {
                selectedPeer = null
                selectedGroup = null
                messages = emptyList()
              },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = theme.textPrimary)
            }
            Text(
              selectedPeer?.let { "${it.avatarEmoji} ${it.pseudo}" }
                ?: "👥 ${selectedGroup?.name.orEmpty()}",
              color = theme.textPrimary,
              fontWeight = FontWeight.Bold,
              fontSize = 14.sp,
            )
          }
        }
      }

      val listState = rememberLazyListState()
      LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
      }

      if (loading && messages.isEmpty()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = theme.primary)
        }
      } else {
        LazyColumn(
          state = listState,
          modifier = Modifier.weight(1f).fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (messages.isEmpty()) {
            item {
              Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                Text("Aucun message pour le moment. Lance la discussion !", color = theme.textMuted, fontSize = 13.sp)
              }
            }
          } else {
            items(messages, key = { it.id }) { msg ->
              ChatBubble(msg)
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = draft,
          onValueChange = { draft = it.take(800) },
          placeholder = { Text("Écrire un message…", color = theme.textMuted) },
          maxLines = 3,
          colors = themedTextFieldColors(),
          modifier = Modifier.weight(1f).testTag("chat_message_input"),
        )
        Button(
          onClick = {
            val txt = draft.trim()
            if (txt.isEmpty()) return@Button
            scope.launch {
              sending = true
              val (ok, err) = SupabaseBotClient.sendChatMessage(
                botToken = botToken,
                channel = activeChannel,
                body = txt,
                peerBotId = selectedPeer?.id,
                groupId = selectedGroup?.id,
              )
              if (ok) {
                draft = ""
                errorMsg = null
                reloadDirectoryAndMessages(showSpinner = false)
              } else {
                errorMsg = err.ifBlank { "Envoi impossible." }
              }
              sending = false
            }
          },
          enabled = !sending && draft.isNotBlank(),
          colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
          contentPadding = PaddingValues(0.dp),
          modifier = Modifier.size(52.dp).testTag("chat_send_button"),
        ) {
          Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Envoyer")
        }
      }
    }
  }

  if (showCreateGroup) {
    CreateGroupDialog(
      peers = peers,
      onDismiss = { showCreateGroup = false },
      onCreate = { name, desc, memberIds ->
        scope.launch {
          val (ok, res) = SupabaseBotClient.createChatGroup(botToken, name, desc, memberIds)
          if (ok) {
            showCreateGroup = false
            reloadDirectoryAndMessages(showSpinner = true)
          } else {
            errorMsg = res
          }
        }
      },
    )
  }
}

@Composable
private fun ChatBubble(msg: ChatMessage) {
  val theme = LocalAFreeTheme.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (msg.isMine) Arrangement.End else Arrangement.Start,
  ) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = if (msg.isMine) theme.primarySoft else theme.surface,
      border = BorderStroke(1.dp, if (msg.isMine) theme.primary else theme.border),
      modifier = Modifier.widthIn(max = 310.dp),
    ) {
      Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(msg.senderEmoji, fontSize = 13.sp)
          Text(
            msg.senderPseudo,
            color = if (msg.isMine) theme.primaryLight else theme.secondary,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
          )
          Text(
            msg.createdAt.drop(11).take(5),
            color = theme.textMuted,
            fontSize = 10.sp,
          )
        }
        Text(msg.body, color = theme.textPrimary, fontSize = 13.sp)
      }
    }
  }
}

@Composable
private fun CreateGroupDialog(
  peers: List<ChatPeer>,
  onDismiss: () -> Unit,
  onCreate: (String, String, List<String>) -> Unit,
) {
  val theme = LocalAFreeTheme.current
  var name by remember { mutableStateOf("") }
  var desc by remember { mutableStateOf("") }
  var selectedIds by remember { mutableStateOf(setOf<String>()) }

  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = theme.surface,
      border = BorderStroke(1.dp, theme.border),
      modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Nouveau groupe", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
        OutlinedTextField(
          value = name,
          onValueChange = { name = it.take(48) },
          label = { Text("Nom du groupe") },
          singleLine = true,
          colors = themedTextFieldColors(),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = desc,
          onValueChange = { desc = it.take(140) },
          label = { Text("Description (optionnelle)") },
          singleLine = true,
          colors = themedTextFieldColors(),
          modifier = Modifier.fillMaxWidth(),
        )
        if (peers.isNotEmpty()) {
          Text("Inviter des bots (${selectedIds.size})", color = theme.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
          LazyColumn(modifier = Modifier.weight(1f, fill = false).heightIn(max = 180.dp)) {
            items(peers, key = { it.id }) { peer ->
              val checked = selectedIds.contains(peer.id)
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clickable {
                    selectedIds = if (checked) selectedIds - peer.id else selectedIds + peer.id
                  }
                  .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                  contentDescription = null,
                  tint = if (checked) theme.primary else theme.textMuted,
                )
                Text("${peer.avatarEmoji} ${peer.pseudo}", color = theme.textPrimary, fontSize = 13.sp)
              }
            }
          }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = onDismiss,
            border = BorderStroke(1.dp, theme.border),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Text("Annuler", color = theme.textSecondary)
          }
          Button(
            onClick = { onCreate(name.trim(), desc.trim(), selectedIds.toList()) },
            enabled = name.trim().length >= 2,
            colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Text("Créer", fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}
