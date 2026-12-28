package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.auth.signOutUser
import com.example.data.Channel
import com.example.data.ChatMessage
import com.example.data.CommunityServer
import com.example.data.ServerMember
import com.example.data.UiState
import com.example.ui.PulseViewModel
import com.example.ui.WorkspaceMode
import com.example.ui.components.CreateChannelDialog
import com.example.ui.components.CreateServerSheet
import com.example.ui.components.EditMessageDialog
import com.example.ui.components.MembersAndInfoSheet
import com.example.ui.components.MessageRow
import com.example.ui.components.ProfileSheet
import com.example.ui.components.ServerRail
import com.example.ui.components.parseHexColor

@Composable
fun WorkspaceScreen(
    viewModel: PulseViewModel,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val profile by viewModel.profileState.collectAsStateWithLifecycle()
    val joinedServersState by viewModel.joinedServersState.collectAsStateWithLifecycle()
    val publicServersState by viewModel.publicServersState.collectAsStateWithLifecycle()
    val activeServerState by viewModel.activeServerState.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val membersState by viewModel.membersState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val workspaceMode by viewModel.workspaceMode.collectAsStateWithLifecycle()
    val selectedServerId by viewModel.selectedServerId.collectAsStateWithLifecycle()
    val selectedChannelId by viewModel.selectedChannelId.collectAsStateWithLifecycle()
    val isChatOpen by viewModel.isChatOpen.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()

    var showCreateServer by remember { mutableStateOf(false) }
    var showCreateChannel by remember { mutableStateOf(false) }
    var showMembersSheet by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val joinedServers = (joinedServersState as? UiState.Success)?.data.orEmpty()
    val joinedServerIds = remember(joinedServers) { joinedServers.map { it.serverId }.toSet() }
    val activeServer = (activeServerState as? UiState.Success)?.data
    val channels = (channelsState as? UiState.Success)?.data.orEmpty()
    val members = (membersState as? UiState.Success)?.data.orEmpty()
    val activeChannel = channels.firstOrNull { it.id == selectedChannelId || it.name == selectedChannelId }
        ?: channels.firstOrNull()

    fun copyInvite(code: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Pulse Invite Code", code))
        viewModel.emitMessage("Invite code $code copied!")
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
        ) {
            val isExpanded = maxWidth >= 720.dp

            if (isExpanded) {
                // Classic 3-pane desktop Discord layout
                Row(modifier = Modifier.fillMaxSize()) {
                    ServerRail(
                        joinedServers = joinedServers,
                        workspaceMode = workspaceMode,
                        selectedServerId = selectedServerId,
                        profile = profile,
                        onSelectDiscover = viewModel::selectDiscover,
                        onSelectServer = viewModel::selectServer,
                        onCreateServer = { showCreateServer = true },
                        onOpenProfile = { showProfileSheet = true },
                    )
                    if (workspaceMode == WorkspaceMode.DISCOVER || activeServer == null) {
                        DiscoverScreen(
                            publicServersState = publicServersState,
                            joinedServerIds = joinedServerIds,
                            searchQuery = searchQuery,
                            selectedCategory = selectedCategory,
                            isBusy = isBusy,
                            onSearchChange = viewModel::updateSearchQuery,
                            onCategorySelect = viewModel::updateSelectedCategory,
                            onJoinServer = viewModel::joinServer,
                            onOpenJoinedServer = viewModel::selectServer,
                            onJoinByInviteCode = { code -> viewModel.joinByInviteCode(code) },
                            onCreateServer = { showCreateServer = true },
                            onLaunchTemplate = viewModel::launchStarterTemplate,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        ChannelSidebarPane(
                            server = activeServer,
                            channelsState = channelsState,
                            selectedChannelId = activeChannel?.id ?: selectedChannelId,
                            currentUserId = viewModel.currentUserId,
                            memberCount = members.size.takeIf { it > 0 }?.toLong() ?: activeServer.memberCount,
                            onSelectChannel = viewModel::selectChannel,
                            onNewChannel = { showCreateChannel = true },
                            onDeleteChannel = { chId -> viewModel.deleteChannel(activeServer.id, chId) },
                            onCopyInvite = { copyInvite(activeServer.inviteCode) },
                            onOpenMembers = { showMembersSheet = true },
                            modifier = Modifier.width(240.dp),
                        )
                        LiveChatPane(
                            server = activeServer,
                            channel = activeChannel,
                            messagesState = messagesState,
                            currentUserId = viewModel.currentUserId,
                            memberCount = members.size.takeIf { it > 0 }?.toLong() ?: activeServer.memberCount,
                            showBackButton = false,
                            onBack = viewModel::closeChatPane,
                            onOpenMembers = { showMembersSheet = true },
                            onSendMessage = { text, onSent ->
                                activeChannel?.let { ch ->
                                    viewModel.sendMessage(activeServer, ch.id, text, onSent)
                                }
                            },
                            onToggleReaction = { msg, emoji ->
                                activeChannel?.let { ch ->
                                    viewModel.toggleReaction(activeServer.id, ch.id, msg, emoji)
                                }
                            },
                            onEditMessage = { msg -> editingMessage = msg },
                            onDeleteMessage = { msg ->
                                activeChannel?.let { ch ->
                                    viewModel.deleteMessage(activeServer.id, ch.id, msg.id)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                // Compact phone layout: smooth switch between ServerRail+Channels/Discover and full-width Chat
                if (workspaceMode == WorkspaceMode.SERVER && isChatOpen && activeServer != null) {
                    BackHandler { viewModel.closeChatPane() }
                }

                AnimatedContent(
                    targetState = Triple(workspaceMode, isChatOpen, activeServer != null),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "compactWorkspace",
                ) { (mode, chatOpen, hasServer) ->
                    if (mode == WorkspaceMode.SERVER && chatOpen && hasServer && activeServer != null) {
                        LiveChatPane(
                            server = activeServer,
                            channel = activeChannel,
                            messagesState = messagesState,
                            currentUserId = viewModel.currentUserId,
                            memberCount = members.size.takeIf { it > 0 }?.toLong() ?: activeServer.memberCount,
                            showBackButton = true,
                            onBack = viewModel::closeChatPane,
                            onOpenMembers = { showMembersSheet = true },
                            onSendMessage = { text, onSent ->
                                activeChannel?.let { ch ->
                                    viewModel.sendMessage(activeServer, ch.id, text, onSent)
                                }
                            },
                            onToggleReaction = { msg, emoji ->
                                activeChannel?.let { ch ->
                                    viewModel.toggleReaction(activeServer.id, ch.id, msg, emoji)
                                }
                            },
                            onEditMessage = { msg -> editingMessage = msg },
                            onDeleteMessage = { msg ->
                                activeChannel?.let { ch ->
                                    viewModel.deleteMessage(activeServer.id, ch.id, msg.id)
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Row(modifier = Modifier.fillMaxSize()) {
                            ServerRail(
                                joinedServers = joinedServers,
                                workspaceMode = mode,
                                selectedServerId = selectedServerId,
                                profile = profile,
                                onSelectDiscover = viewModel::selectDiscover,
                                onSelectServer = viewModel::selectServer,
                                onCreateServer = { showCreateServer = true },
                                onOpenProfile = { showProfileSheet = true },
                            )

                            if (mode == WorkspaceMode.DISCOVER || activeServer == null) {
                                DiscoverScreen(
                                    publicServersState = publicServersState,
                                    joinedServerIds = joinedServerIds,
                                    searchQuery = searchQuery,
                                    selectedCategory = selectedCategory,
                                    isBusy = isBusy,
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onCategorySelect = viewModel::updateSelectedCategory,
                                    onJoinServer = viewModel::joinServer,
                                    onOpenJoinedServer = viewModel::selectServer,
                                    onJoinByInviteCode = { code -> viewModel.joinByInviteCode(code) },
                                    onCreateServer = { showCreateServer = true },
                                    onLaunchTemplate = viewModel::launchStarterTemplate,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                ChannelSidebarPane(
                                    server = activeServer,
                                    channelsState = channelsState,
                                    selectedChannelId = activeChannel?.id ?: selectedChannelId,
                                    currentUserId = viewModel.currentUserId,
                                    memberCount = members.size.takeIf { it > 0 }?.toLong() ?: activeServer.memberCount,
                                    onSelectChannel = viewModel::selectChannel,
                                    onNewChannel = { showCreateChannel = true },
                                    onDeleteChannel = { chId -> viewModel.deleteChannel(activeServer.id, chId) },
                                    onCopyInvite = { copyInvite(activeServer.inviteCode) },
                                    onOpenMembers = { showMembersSheet = true },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateServer) {
        CreateServerSheet(
            isBusy = isBusy,
            onDismiss = { showCreateServer = false },
            onCreate = { name, desc, cat, color, publicServer ->
                viewModel.createServer(name, desc, cat, color, publicServer) {
                    showCreateServer = false
                }
            },
        )
    }

    if (showCreateChannel && activeServer != null) {
        CreateChannelDialog(
            isBusy = isBusy,
            onDismiss = { showCreateChannel = false },
            onCreate = { name, topic ->
                viewModel.createChannel(activeServer, name, topic) {
                    showCreateChannel = false
                }
            },
        )
    }

    if (showMembersSheet && activeServer != null) {
        MembersAndInfoSheet(
            server = activeServer,
            members = members,
            currentUserId = viewModel.currentUserId,
            onCopyInviteCode = ::copyInvite,
            onLeaveServer = {
                viewModel.leaveServer(activeServer) {
                    showMembersSheet = false
                }
            },
            onDeleteServer = {
                viewModel.deleteServer(activeServer) {
                    showMembersSheet = false
                }
            },
            onDismiss = { showMembersSheet = false },
        )
    }

    if (showProfileSheet) {
        ProfileSheet(
            profile = profile,
            isBusy = isBusy,
            onSave = { name, status, bio ->
                viewModel.saveProfile(name, status, bio) {
                    showProfileSheet = false
                }
            },
            onSignOut = {
                showProfileSheet = false
                signOutUser(credentialManager, scope)
            },
            onDismiss = { showProfileSheet = false },
        )
    }

    editingMessage?.let { msg ->
        EditMessageDialog(
            message = msg,
            onDismiss = { editingMessage = null },
            onSave = { newText ->
                activeChannel?.let { ch ->
                    viewModel.editMessage(msg.serverId, ch.id, msg.id, newText) {
                        editingMessage = null
                    }
                }
            },
        )
    }
}

@Composable
private fun ChannelSidebarPane(
    server: CommunityServer,
    channelsState: UiState<List<Channel>>,
    selectedChannelId: String,
    currentUserId: String,
    memberCount: Long,
    onSelectChannel: (String) -> Unit,
    onNewChannel: () -> Unit,
    onDeleteChannel: (String) -> Unit,
    onCopyInvite: () -> Unit,
    onOpenMembers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = parseHexColor(server.accentColorHex, MaterialTheme.colorScheme.primary)
    val isOwner = server.ownerId == currentUserId

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Server header
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenMembers),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accent,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = server.iconInitials,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = server.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = if (server.publicServer) Icons.Rounded.Public else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = if (memberCount == 1L) {
                                    stringResource(R.string.label_member_count_singular)
                                } else {
                                    stringResource(R.string.label_member_count_plural, memberCount)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Invite code & Members quick pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onCopyInvite)
                            .testTag("sidebar_copy_invite_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = server.inviteCode,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenMembers)
                            .testTag("sidebar_members_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Group,
                                contentDescription = stringResource(R.string.action_members),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = memberCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))

        // Channel section header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.label_text_channels),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(
                onClick = onNewChannel,
                modifier = Modifier.testTag("new_channel_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.action_new_channel),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        when (channelsState) {
            is UiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                }
            }

            is UiState.Error -> {
                Text(
                    text = channelsState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(14.dp),
                )
            }

            is UiState.Success -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(channelsState.data, key = { it.id }) { channel ->
                        val active = channel.id == selectedChannelId || channel.name == selectedChannelId
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            } else {
                                Color.Transparent
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectChannel(channel.id) }
                                .testTag("channel_row_${channel.id}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tag,
                                    contentDescription = null,
                                    tint = if (active) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = channel.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isOwner && channel.id != "general") {
                                    IconButton(
                                        onClick = { onDeleteChannel(channel.id) },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = stringResource(R.string.action_delete),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!server.publicServer) {
            Text(
                text = stringResource(R.string.label_private_notice),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun LiveChatPane(
    server: CommunityServer,
    channel: Channel?,
    messagesState: UiState<List<ChatMessage>>,
    currentUserId: String,
    memberCount: Long,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onOpenMembers: () -> Unit,
    onSendMessage: (text: String, onSent: () -> Unit) -> Unit,
    onToggleReaction: (ChatMessage, String) -> Unit,
    onEditMessage: (ChatMessage) -> Unit,
    onDeleteMessage: (ChatMessage) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(channel?.id) { mutableStateOf("") }
    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(messages.size, channel?.id) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        // Chat top bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showBackButton) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("chat_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.Tag,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier
                        .padding(start = if (showBackButton) 0.dp else 10.dp)
                        .size(22.dp),
                )
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = channel?.name ?: "general",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondary),
                                )
                                Text(
                                    text = stringResource(R.string.label_live),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                    Text(
                        text = channel?.topic?.takeIf { it.isNotBlank() } ?: server.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onOpenMembers,
                    modifier = Modifier.testTag("chat_members_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Group,
                        contentDescription = stringResource(R.string.action_members),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

        // Real-time messages list
        Box(modifier = Modifier.weight(1f)) {
            when (messagesState) {
                is UiState.Loading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                is UiState.Error -> {
                    Text(
                        text = messagesState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                    )
                }

                is UiState.Success -> {
                    if (messages.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.size(64.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tag,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(34.dp),
                                    )
                                }
                            }
                            Text(
                                text = stringResource(
                                    R.string.label_empty_messages_title,
                                    channel?.name ?: "general",
                                ),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(
                                    R.string.label_empty_messages_body,
                                    channel?.name ?: "general",
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 8.dp),
                        ) {
                            itemsIndexed(
                                items = messages,
                                key = { _, msg -> msg.id },
                            ) { index, msg ->
                                val prev = messages.getOrNull(index - 1)
                                val grouped = prev != null && prev.authorId == msg.authorId &&
                                    ((msg.createdAt?.seconds ?: 0L) - (prev.createdAt?.seconds ?: 0L)) < 300L
                                MessageRow(
                                    message = msg,
                                    currentUserId = currentUserId,
                                    isGroupedWithPrevious = grouped,
                                    onToggleReaction = { emoji -> onToggleReaction(msg, emoji) },
                                    onEditClick = { onEditMessage(msg) },
                                    onDeleteClick = { onDeleteMessage(msg) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Message composer bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f),
                ) {
                    TextField(
                        value = draft,
                        onValueChange = { if (it.length <= 2000) draft = it },
                        placeholder = {
                            Text(
                                text = stringResource(
                                    R.string.hint_message_channel,
                                    channel?.name ?: "general",
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        maxLines = 4,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = MaterialTheme.colorScheme.secondary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("message_composer_input"),
                    )
                }

                val canSend = draft.trim().isNotEmpty() && channel != null
                Surface(
                    shape = CircleShape,
                    color = if (canSend) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canSend) {
                            val outgoing = draft
                            draft = ""
                            onSendMessage(outgoing) {}
                        }
                        .testTag("send_message_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.action_send),
                            tint = if (canSend) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
