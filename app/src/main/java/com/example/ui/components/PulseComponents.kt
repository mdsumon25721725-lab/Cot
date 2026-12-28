package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ChatMessage
import com.example.data.JoinedServer
import com.example.data.PulseConstants
import com.example.data.UserProfile
import com.example.data.toServerInitials
import com.example.ui.WorkspaceMode
import com.example.ui.theme.StatusAwayColor
import com.example.ui.theme.StatusFocusColor
import com.example.ui.theme.StatusGamingColor
import com.example.ui.theme.StatusOnlineColor
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

fun parseHexColor(hex: String, fallback: Color): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (_: Exception) {
    fallback
}

@Composable
fun statusColorFor(status: String): Color = when (status) {
    "Away" -> StatusAwayColor
    "Focus" -> StatusFocusColor
    "Gaming" -> StatusGamingColor
    else -> StatusOnlineColor
}

@Composable
fun AvatarBadge(
    name: String,
    photoUrl: String?,
    size: Dp = 40.dp,
    status: String? = null,
    modifier: Modifier = Modifier,
) {
    val bgTint = remember(name) {
        val hash = name.hashCode().let { if (it < 0) -it else it }
        val palette = listOf(
            Color(0xFF5865F2),
            Color(0xFF3BE8B0),
            Color(0xFFEC4899),
            Color(0xFFF59E0B),
            Color(0xFF06B6D4),
            Color(0xFF8B5CF6),
        )
        palette[hash % palette.size]
    }
    Box(modifier = modifier.size(size)) {
        Surface(
            shape = CircleShape,
            color = bgTint.copy(alpha = 0.25f),
            border = BorderStroke(1.dp, bgTint.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (!photoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = photoUrl,
                    contentDescription = "$name avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = name.toServerInitials(),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        if (status != null) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(statusColorFor(status)),
            )
        }
    }
}

@Composable
fun ServerRail(
    joinedServers: List<JoinedServer>,
    workspaceMode: WorkspaceMode,
    selectedServerId: String?,
    profile: UserProfile,
    onSelectDiscover: () -> Unit,
    onSelectServer: (String) -> Unit,
    onCreateServer: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(68.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Discover button
        RailIconTile(
            isActive = workspaceMode == WorkspaceMode.DISCOVER,
            accentColor = MaterialTheme.colorScheme.secondary,
            contentDescription = stringResource(R.string.action_discover),
            testTag = "rail_discover_button",
            onClick = onSelectDiscover,
        ) {
            Icon(
                imageVector = Icons.Rounded.Explore,
                contentDescription = null,
                tint = if (workspaceMode == WorkspaceMode.DISCOVER) {
                    MaterialTheme.colorScheme.onSecondary
                } else {
                    MaterialTheme.colorScheme.secondary
                },
                modifier = Modifier.size(24.dp),
            )
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
            modifier = Modifier
                .width(32.dp)
                .padding(vertical = 8.dp),
        )

        // Joined servers list
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(joinedServers, key = { it.serverId }) { server ->
                val isSelected = workspaceMode == WorkspaceMode.SERVER && selectedServerId == server.serverId
                val accent = parseHexColor(server.accentColorHex, MaterialTheme.colorScheme.primary)
                RailIconTile(
                    isActive = isSelected,
                    accentColor = accent,
                    contentDescription = server.serverName,
                    testTag = "rail_server_${server.serverId}",
                    onClick = { onSelectServer(server.serverId) },
                ) {
                    Text(
                        text = server.iconInitials.take(2),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) Color.White else accent,
                        maxLines = 1,
                    )
                }
            }

            item {
                RailIconTile(
                    isActive = false,
                    accentColor = MaterialTheme.colorScheme.primary,
                    contentDescription = stringResource(R.string.action_create_server),
                    testTag = "rail_create_server_button",
                    onClick = onCreateServer,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
            modifier = Modifier
                .width(32.dp)
                .padding(vertical = 8.dp),
        )

        // Profile avatar shortcut
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable(onClick = onOpenProfile)
                .testTag("rail_profile_button")
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            AvatarBadge(
                name = profile.displayName,
                photoUrl = profile.photoUrl,
                size = 40.dp,
                status = profile.status,
            )
        }
    }
}

@Composable
private fun RailIconTile(
    isActive: Boolean,
    accentColor: Color,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val cornerRadius by animateDpAsState(
        targetValue = if (isActive) 14.dp else 24.dp,
        animationSpec = spring(),
        label = "railCorner",
    )
    val pillHeight by animateDpAsState(
        targetValue = if (isActive) 34.dp else 0.dp,
        animationSpec = spring(),
        label = "railPill",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClickLabel = contentDescription, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        if (pillHeight > 0.dp) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(4.dp)
                    .height(pillHeight)
                    .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                    .background(Color.White),
            )
        }
        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = if (isActive) accentColor else MaterialTheme.colorScheme.surfaceContainerHigh,
            border = if (isSelectedBorder(isActive)) {
                BorderStroke(1.5.dp, Color.White.copy(alpha = 0.2f))
            } else null,
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                content()
            }
        }
    }
}

private fun isSelectedBorder(active: Boolean): Boolean = active

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageRow(
    message: ChatMessage,
    currentUserId: String,
    isGroupedWithPrevious: Boolean,
    onToggleReaction: (String) -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var showActions by remember { mutableStateOf(false) }
    val isMine = message.authorId == currentUserId
    val formattedTime = remember(message.createdAt) {
        val ts = message.createdAt ?: Timestamp.now()
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(ts.toDate())
    }

    val groupedReactions = remember(message.reactions) {
        message.reactions.entries.groupBy({ it.value }, { it.key })
            .toList()
            .sortedByDescending { it.second.size }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showActions = !showActions }
            .padding(
                start = 14.dp,
                end = 14.dp,
                top = if (isGroupedWithPrevious) 2.dp else 12.dp,
                bottom = 2.dp,
            )
            .testTag("message_item_${message.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            if (isGroupedWithPrevious) {
                Spacer(modifier = Modifier.width(50.dp))
            } else {
                AvatarBadge(
                    name = message.authorName,
                    photoUrl = message.authorPhotoUrl,
                    size = 38.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                if (!isGroupedWithPrevious) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = message.authorName,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isMine) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                }

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (message.edited) {
                    Text(
                        text = stringResource(R.string.label_edited),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Reactions bar
                if (groupedReactions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        groupedReactions.forEach { (emoji, users) ->
                            val reactedByMe = currentUserId in users
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (reactedByMe) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (reactedByMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onToggleReaction(emoji) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(text = emoji, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = users.size.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (reactedByMe) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Expandable quick reaction + edit/delete strip on tap
        AnimatedVisibility(visible = showActions) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .padding(start = 50.dp, top = 6.dp)
                    .fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulseConstants.REACTION_EMOJIS.take(4).forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable {
                                        onToggleReaction(emoji)
                                        showActions = false
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = emoji, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if (isMine) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    showActions = false
                                    onEditClick()
                                },
                                modifier = Modifier.testTag("edit_message_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(R.string.action_edit),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    showActions = false
                                    onDeleteClick()
                                },
                                modifier = Modifier.testTag("delete_message_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
