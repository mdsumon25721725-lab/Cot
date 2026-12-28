package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class PulseRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Pulse.")

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(128)

    private fun generateInviteCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val suffix = (1..4).map { chars[Random.nextInt(chars.length)] }.joinToString("")
        val tail = (1..2).map { chars[Random.nextInt(chars.length)] }.joinToString("")
        return "PLS-$suffix$tail"
    }

    // --- Real-time Streams ---

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(UserProfile::class.java, estimate) else null
                }
                .catch { error ->
                    logIfActiveUser(error, userId, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeJoinedServers(userId: String): Flow<List<JoinedServer>> = flow {
        val path = "users/$userId/joinedServers"
        emitAll(
            db.collection("users").document(userId)
                .collection("joinedServers")
                .snapshots()
                .map { snap ->
                    snap.toObjects(JoinedServer::class.java, estimate)
                        .sortedBy { it.joinedAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logIfActiveUser(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observePublicServers(userId: String): Flow<List<CommunityServer>> = flow {
        val path = "servers"
        emitAll(
            db.collection("servers")
                .whereEqualTo("publicServer", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CommunityServer::class.java, estimate)
                        .sortedByDescending { it.memberCount }
                }
                .catch { error ->
                    logIfActiveUser(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeServer(serverId: String, userId: String): Flow<CommunityServer?> = flow {
        val path = "servers/$serverId"
        emitAll(
            db.collection("servers").document(serverId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(CommunityServer::class.java, estimate) else null
                }
                .catch { error ->
                    logIfActiveUser(error, userId, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeChannels(serverId: String, publicServer: Boolean, userId: String): Flow<List<Channel>> = flow {
        val path = "servers/$serverId/channels"
        val query = if (publicServer) {
            db.collection("servers").document(serverId)
                .collection("channels")
                .whereEqualTo("publicRoom", true)
        } else {
            db.collection("servers").document(serverId)
                .collection("channels")
                .whereArrayContains("memberUids", userId)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(Channel::class.java, estimate)
                        .sortedWith(
                            compareBy<Channel> { if (it.id == "general" || it.name == "general") 0 else 1 }
                                .thenBy { it.createdAt ?: Timestamp(0, 0) }
                        )
                }
                .catch { error ->
                    logIfActiveUser(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeMembers(serverId: String, publicServer: Boolean, userId: String): Flow<List<ServerMember>> = flow {
        val path = "servers/$serverId/members"
        val query = if (publicServer) {
            db.collection("servers").document(serverId)
                .collection("members")
                .whereEqualTo("publicRoom", true)
        } else {
            db.collection("servers").document(serverId)
                .collection("members")
                .whereArrayContains("memberUids", userId)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(ServerMember::class.java, estimate)
                        .sortedWith(
                            compareBy<ServerMember> { if (it.role == "OWNER") 0 else 1 }
                                .thenBy { it.displayName.lowercase() }
                        )
                }
                .catch { error ->
                    logIfActiveUser(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeMessages(
        serverId: String,
        channelId: String,
        publicServer: Boolean,
        userId: String,
    ): Flow<List<ChatMessage>> = flow {
        val path = "servers/$serverId/channels/$channelId/messages"
        val query = if (publicServer) {
            db.collection("servers").document(serverId)
                .collection("channels").document(channelId)
                .collection("messages")
                .whereEqualTo("publicRoom", true)
        } else {
            db.collection("servers").document(serverId)
                .collection("channels").document(channelId)
                .collection("messages")
                .whereArrayContains("memberUids", userId)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, estimate)
                        .sortedBy { it.createdAt ?: Timestamp.now() }
                        .takeLast(120)
                }
                .catch { error ->
                    logIfActiveUser(error, userId, OperationType.LIST, path)
                    throw error
                }
        )
    }

    private fun logIfActiveUser(
        error: Throwable,
        userId: String,
        operationType: OperationType,
        path: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    // --- Profile Mutations ---

    suspend fun ensureUserProfile(
        privateUsername: String,
        displayNameFallback: String,
        photoUrl: String?,
    ): Result<Unit> {
        val userId = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val cleanName = displayNameFallback.trim().ifBlank { "Pulse Member" }.take(40)
                val cleanUsername = privateUsername.trim().lowercase().take(24)
                val payload = mapOf(
                    "userId" to uid,
                    "privateUsername" to cleanUsername.takeIf { it.length >= 3 },
                    "displayName" to cleanName,
                    "photoUrl" to photoUrl?.take(500),
                    "status" to "Online",
                    "bio" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        displayName: String,
        status: String,
        bio: String,
        photoUrl: String?,
        joinedServerIds: List<String>,
    ): Result<Unit> {
        val userId = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().take(40)
            require(cleanName.isNotEmpty()) { "Display name cannot be empty." }
            val safeStatus = if (status in PulseConstants.STATUSES) status else "Online"
            val cleanBio = bio.trim().take(160)

            val batch = db.batch()
            val profileUpdates = mapOf(
                "displayName" to cleanName,
                "photoUrl" to photoUrl?.take(500),
                "status" to safeStatus,
                "bio" to cleanBio,
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null } as Map<String, Any>
            batch.update(db.collection("users").document(uid), profileUpdates)

            // Sync member displayName/status in joined servers (best effort capped at 20)
            joinedServerIds.take(20).forEach { serverId ->
                val memberRef = db.collection("servers").document(serverId)
                    .collection("members").document(uid)
                val memberUpdates = mapOf(
                    "displayName" to cleanName,
                    "photoUrl" to photoUrl?.take(500),
                    "status" to safeStatus,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null } as Map<String, Any>
                batch.update(memberRef, memberUpdates)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Server Mutations ---

    suspend fun createServer(
        name: String,
        description: String,
        category: String,
        accentHex: String,
        publicServer: Boolean,
        profile: UserProfile,
    ): Result<String> {
        val path = "servers"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(50)
            require(cleanName.length >= 2) { "Server name must be at least 2 characters." }
            val cleanDesc = description.trim().take(200)
            val safeCategory = if (category in PulseConstants.CATEGORIES) category else "Hangout"
            val safeAccent = if (Regex("^#[0-9A-Fa-f]{6}$").matches(accentHex)) accentHex else PulseConstants.DEFAULT_ACCENT_HEX
            val initials = cleanName.toServerInitials()
            val inviteCode = generateInviteCode()
            val serverRef = db.collection("servers").document()
            val serverId = sanitizeId(serverRef.id)
            val safeDisplayName = profile.displayName.trim().ifBlank { "Pulse User" }.take(40)
            val safeStatus = if (profile.status in PulseConstants.STATUSES) profile.status else "Online"

            val batch = db.batch()
            val serverPayload = mapOf(
                "name" to cleanName,
                "description" to cleanDesc,
                "category" to safeCategory,
                "accentColorHex" to safeAccent,
                "iconInitials" to initials,
                "inviteCode" to inviteCode,
                "ownerId" to uid,
                "publicServer" to publicServer,
                "memberUids" to listOf(uid),
                "memberCount" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            batch.set(serverRef, serverPayload)

            batch.set(
                db.collection("inviteCodes").document(inviteCode),
                mapOf(
                    "serverId" to serverId,
                    "ownerId" to uid,
                    "serverName" to cleanName,
                    "publicServer" to publicServer,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )

            val memberPayload = mapOf(
                "userId" to uid,
                "serverId" to serverId,
                "displayName" to safeDisplayName,
                "photoUrl" to profile.photoUrl?.take(500),
                "status" to safeStatus,
                "role" to "OWNER",
                "publicRoom" to publicServer,
                "memberUids" to listOf(uid),
                "joinedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null } as Map<String, Any>
            batch.set(serverRef.collection("members").document(uid), memberPayload)

            val generalChannel = mapOf(
                "serverId" to serverId,
                "name" to "general",
                "topic" to "Welcome to $cleanName — real-time chat starts here.",
                "createdBy" to uid,
                "publicRoom" to publicServer,
                "memberUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            batch.set(serverRef.collection("channels").document("general"), generalChannel)

            batch.set(
                db.collection("users").document(uid).collection("joinedServers").document(serverId),
                mapOf(
                    "serverId" to serverId,
                    "serverName" to cleanName,
                    "iconInitials" to initials,
                    "accentColorHex" to safeAccent,
                    "inviteCode" to inviteCode,
                    "publicServer" to publicServer,
                    "role" to "OWNER",
                    "joinedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )

            batch.commit().await()
            Result.success(serverId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinServer(
        server: CommunityServer,
        profile: UserProfile,
    ): Result<Unit> {
        val serverId = sanitizeId(server.id)
        val path = "servers/$serverId"
        return try {
            val uid = requireUserId()
            require(serverId.isNotBlank()) { "Invalid server ID." }
            val serverRef = db.collection("servers").document(serverId)
            val memberRef = serverRef.collection("members").document(uid)
            val existingMember = memberRef.get().await()
            if (existingMember.exists()) {
                // Ensure bookmark exists
                db.collection("users").document(uid).collection("joinedServers").document(serverId)
                    .set(
                        mapOf(
                            "serverId" to serverId,
                            "serverName" to server.name.take(50),
                            "iconInitials" to server.iconInitials.take(2),
                            "accentColorHex" to server.accentColorHex,
                            "inviteCode" to server.inviteCode,
                            "publicServer" to server.publicServer,
                            "role" to if (server.ownerId == uid) "OWNER" else "MEMBER",
                            "joinedAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                return Result.success(Unit)
            }

            if (!server.publicServer && server.memberUids.size >= 50) {
                return Result.failure(IllegalStateException("This invite-only group has reached the 50-member limit."))
            }

            val updatedMemberUids = if (server.publicServer) {
                server.memberUids
            } else {
                (server.memberUids + uid).distinct()
            }

            val safeDisplayName = profile.displayName.trim().ifBlank { "Pulse User" }.take(40)
            val safeStatus = if (profile.status in PulseConstants.STATUSES) profile.status else "Online"

            val batch = db.batch()
            val memberPayload = mapOf(
                "userId" to uid,
                "serverId" to serverId,
                "displayName" to safeDisplayName,
                "photoUrl" to profile.photoUrl?.take(500),
                "status" to safeStatus,
                "role" to "MEMBER",
                "publicRoom" to server.publicServer,
                "memberUids" to updatedMemberUids,
                "joinedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null } as Map<String, Any>
            batch.set(memberRef, memberPayload)

            val serverUpdates = if (server.publicServer) {
                mapOf(
                    "memberCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            } else {
                mapOf(
                    "memberCount" to FieldValue.increment(1L),
                    "memberUids" to FieldValue.arrayUnion(uid),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            }
            batch.update(serverRef, serverUpdates)

            batch.set(
                db.collection("users").document(uid).collection("joinedServers").document(serverId),
                mapOf(
                    "serverId" to serverId,
                    "serverName" to server.name.take(50),
                    "iconInitials" to server.iconInitials.take(2),
                    "accentColorHex" to server.accentColorHex,
                    "inviteCode" to server.inviteCode,
                    "publicServer" to server.publicServer,
                    "role" to "MEMBER",
                    "joinedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun joinServerByInviteCode(
        rawCode: String,
        profile: UserProfile,
    ): Result<String> {
        val code = rawCode.trim().uppercase()
        val path = "inviteCodes/$code"
        return try {
            requireUserId()
            require(code.length in 4..16 && Regex("^[A-Z0-9\\-]+$").matches(code)) {
                "Enter a valid invite code (e.g. PLS-7K2M9A)."
            }
            val codeSnap = db.collection("inviteCodes").document(code).get().await()
            if (!codeSnap.exists()) {
                return Result.failure(IllegalArgumentException("No server found with code $code."))
            }
            val inviteDoc = codeSnap.toObject(InviteCodeDoc::class.java, estimate)
                ?: return Result.failure(IllegalStateException("Invalid invite record."))
            val serverId = sanitizeId(inviteDoc.serverId)
            val serverSnap = db.collection("servers").document(serverId).get().await()
            if (!serverSnap.exists()) {
                return Result.failure(IllegalStateException("That server is no longer available."))
            }
            val server = serverSnap.toObject(CommunityServer::class.java, estimate)
                ?: return Result.failure(IllegalStateException("Could not load server details."))
            joinServer(server, profile).map { serverId }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun leaveServer(server: CommunityServer): Result<Unit> {
        val serverId = sanitizeId(server.id)
        val path = "servers/$serverId"
        return try {
            val uid = requireUserId()
            require(server.ownerId != uid) { "Owners cannot leave their server. Delete it instead." }
            val serverRef = db.collection("servers").document(serverId)
            val batch = db.batch()
            batch.delete(serverRef.collection("members").document(uid))
            val serverUpdates = if (server.publicServer) {
                mapOf(
                    "memberCount" to FieldValue.increment(-1L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            } else {
                mapOf(
                    "memberCount" to FieldValue.increment(-1L),
                    "memberUids" to FieldValue.arrayRemove(uid),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            }
            batch.update(serverRef, serverUpdates)
            batch.delete(db.collection("users").document(uid).collection("joinedServers").document(serverId))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteServer(server: CommunityServer): Result<Unit> {
        val serverId = sanitizeId(server.id)
        val path = "servers/$serverId"
        return try {
            val uid = requireUserId()
            check(server.ownerId == uid) { "Only the server owner can delete this server." }
            val batch = db.batch()
            batch.delete(db.collection("servers").document(serverId))
            if (server.inviteCode.isNotBlank()) {
                batch.delete(db.collection("inviteCodes").document(server.inviteCode))
            }
            batch.delete(db.collection("users").document(uid).collection("joinedServers").document(serverId))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Channel Mutations ---

    suspend fun createChannel(
        server: CommunityServer,
        rawName: String,
        topic: String,
    ): Result<String> {
        val serverId = sanitizeId(server.id)
        val slug = rawName.toChannelSlug()
        val path = "servers/$serverId/channels/$slug"
        return try {
            val uid = requireUserId()
            require(slug.length >= 2) { "Channel name must have at least 2 letters or numbers." }
            val channelRef = db.collection("servers").document(serverId)
                .collection("channels").document(slug)
            val existing = channelRef.get().await()
            if (existing.exists()) {
                return Result.failure(IllegalArgumentException("#$slug already exists."))
            }
            val payload = mapOf(
                "serverId" to serverId,
                "name" to slug,
                "topic" to topic.trim().take(120),
                "createdBy" to uid,
                "publicRoom" to server.publicServer,
                "memberUids" to server.memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            channelRef.set(payload).await()
            Result.success(slug)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChannel(serverId: String, channelId: String): Result<Unit> {
        val safeServerId = sanitizeId(serverId)
        val safeChannelId = sanitizeId(channelId)
        val path = "servers/$safeServerId/channels/$safeChannelId"
        return try {
            requireUserId()
            require(safeChannelId != "general") { "The #general channel cannot be deleted." }
            db.collection("servers").document(safeServerId)
                .collection("channels").document(safeChannelId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Message Mutations ---

    suspend fun sendMessage(
        server: CommunityServer,
        channelId: String,
        text: String,
        profile: UserProfile,
    ): Result<Unit> {
        val serverId = sanitizeId(server.id)
        val safeChannelId = sanitizeId(channelId)
        val path = "servers/$serverId/channels/$safeChannelId/messages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim()
            require(cleanText.isNotEmpty() && cleanText.length <= 2000) {
                "Message must be between 1 and 2000 characters."
            }
            val msgRef = db.collection("servers").document(serverId)
                .collection("channels").document(safeChannelId)
                .collection("messages").document()
            val payload = mapOf(
                "serverId" to serverId,
                "channelId" to safeChannelId,
                "authorId" to uid,
                "authorName" to profile.displayName.trim().ifBlank { "Pulse User" }.take(40),
                "authorPhotoUrl" to profile.photoUrl?.take(500),
                "text" to cleanText,
                "publicRoom" to server.publicServer,
                "memberUids" to server.memberUids,
                "edited" to false,
                "reactions" to emptyMap<String, String>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null } as Map<String, Any>
            msgRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun editMessage(
        serverId: String,
        channelId: String,
        messageId: String,
        newText: String,
    ): Result<Unit> {
        val safeServerId = sanitizeId(serverId)
        val safeChannelId = sanitizeId(channelId)
        val safeMessageId = sanitizeId(messageId)
        val path = "servers/$safeServerId/channels/$safeChannelId/messages/$safeMessageId"
        return try {
            requireUserId()
            val cleanText = newText.trim()
            require(cleanText.isNotEmpty() && cleanText.length <= 2000) {
                "Message must be between 1 and 2000 characters."
            }
            db.collection("servers").document(safeServerId)
                .collection("channels").document(safeChannelId)
                .collection("messages").document(safeMessageId)
                .update(
                    mapOf(
                        "text" to cleanText,
                        "edited" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(
        serverId: String,
        channelId: String,
        messageId: String,
    ): Result<Unit> {
        val safeServerId = sanitizeId(serverId)
        val safeChannelId = sanitizeId(channelId)
        val safeMessageId = sanitizeId(messageId)
        val path = "servers/$safeServerId/channels/$safeChannelId/messages/$safeMessageId"
        return try {
            requireUserId()
            db.collection("servers").document(safeServerId)
                .collection("channels").document(safeChannelId)
                .collection("messages").document(safeMessageId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(
        serverId: String,
        channelId: String,
        message: ChatMessage,
        emoji: String,
    ): Result<Unit> {
        val safeServerId = sanitizeId(serverId)
        val safeChannelId = sanitizeId(channelId)
        val safeMessageId = sanitizeId(message.id)
        val path = "servers/$safeServerId/channels/$safeChannelId/messages/$safeMessageId"
        return try {
            val uid = requireUserId()
            require(emoji in PulseConstants.REACTION_EMOJIS) { "Unsupported reaction emoji." }
            val current = message.reactions[uid]
            val value: Any = if (current == emoji) FieldValue.delete() else emoji
            db.collection("servers").document(safeServerId)
                .collection("channels").document(safeChannelId)
                .collection("messages").document(safeMessageId)
                .update(
                    mapOf(
                        "reactions.$uid" to value,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
