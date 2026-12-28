package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

object PulseConstants {
    val CATEGORIES = listOf("Gaming", "Tech", "Study", "Hangout", "Music", "Creative")
    val STATUSES = listOf("Online", "Away", "Focus", "Gaming")
    val REACTION_EMOJIS = listOf("🔥", "👍", "❤️", "😂", "🎉", "👀")
    val DEFAULT_ACCENT_HEX = "#5865F2"
}

data class StarterServerTemplate(
    val name: String,
    val description: String,
    val category: String,
    val accentHex: String,
)

val STARTER_TEMPLATES = listOf(
    StarterServerTemplate(
        name = "Global Lounge",
        description = "Meet people from everywhere and chat live 24/7.",
        category = "Hangout",
        accentHex = "#5865F2",
    ),
    StarterServerTemplate(
        name = "Gaming Squad",
        description = "Find teammates, share highlights, and jump into lobbies.",
        category = "Gaming",
        accentHex = "#3BE8B0",
    ),
    StarterServerTemplate(
        name = "Dev Hub",
        description = "Android, GitHub builds, coding help, and cool projects.",
        category = "Tech",
        accentHex = "#06B6D4",
    ),
    StarterServerTemplate(
        name = "Study Club",
        description = "Focus sessions, notes, Q&A, and daily goals together.",
        category = "Study",
        accentHex = "#F59E0B",
    ),
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val privateUsername: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val status: String = "Online",
    val bio: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class JoinedServer(
    @DocumentId val id: String = "",
    val serverId: String = "",
    val serverName: String = "",
    val iconInitials: String = "P",
    val accentColorHex: String = PulseConstants.DEFAULT_ACCENT_HEX,
    val inviteCode: String = "",
    val publicServer: Boolean = true,
    val role: String = "MEMBER",
    @ServerTimestamp val joinedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CommunityServer(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = "Hangout",
    val accentColorHex: String = PulseConstants.DEFAULT_ACCENT_HEX,
    val iconInitials: String = "P",
    val inviteCode: String = "",
    val ownerId: String = "",
    val publicServer: Boolean = true,
    val memberUids: List<String> = emptyList(),
    val memberCount: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class InviteCodeDoc(
    @DocumentId val code: String = "",
    val serverId: String = "",
    val ownerId: String = "",
    val serverName: String = "",
    val publicServer: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ServerMember(
    @DocumentId val id: String = "",
    val userId: String = "",
    val serverId: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val status: String = "Online",
    val role: String = "MEMBER",
    val publicRoom: Boolean = true,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val joinedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Channel(
    @DocumentId val id: String = "",
    val serverId: String = "",
    val name: String = "general",
    val topic: String = "",
    val createdBy: String = "",
    val publicRoom: Boolean = true,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val serverId: String = "",
    val channelId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorPhotoUrl: String? = null,
    val text: String = "",
    val publicRoom: Boolean = true,
    val memberUids: List<String> = emptyList(),
    val edited: Boolean = false,
    val reactions: Map<String, String> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

fun String.toServerInitials(): String {
    val words = trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        words.isEmpty() -> "P"
        words.size == 1 -> words[0].take(2).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

fun String.toChannelSlug(): String =
    lowercase()
        .replace(Regex("[^a-z0-9\\s-]"), "")
        .trim()
        .replace(Regex("[\\s_]+"), "-")
        .replace(Regex("-+"), "-")
        .trim('-')
        .take(32)
