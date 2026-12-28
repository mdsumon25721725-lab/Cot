package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Channel
import com.example.data.ChatMessage
import com.example.data.CommunityServer
import com.example.data.JoinedServer
import com.example.data.PulseRepository
import com.example.data.ServerMember
import com.example.data.StarterServerTemplate
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.unwrapFirestoreError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class WorkspaceMode {
    DISCOVER,
    SERVER,
}

data class ActiveChannelKey(
    val serverId: String,
    val publicServer: Boolean,
    val channelId: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
class PulseViewModel(
    private val repository: PulseRepository,
    val currentUserId: String,
    initialPrivateUsername: String,
    initialDisplayName: String,
    initialPhotoUrl: String?,
) : ViewModel() {

    private val _workspaceMode = MutableStateFlow(WorkspaceMode.DISCOVER)
    val workspaceMode: StateFlow<WorkspaceMode> = _workspaceMode.asStateFlow()

    private val _selectedServerId = MutableStateFlow<String?>(null)
    val selectedServerId: StateFlow<String?> = _selectedServerId.asStateFlow()

    private val _selectedChannelId = MutableStateFlow<String>("general")
    val selectedChannelId: StateFlow<String> = _selectedChannelId.asStateFlow()

    // For compact phones: false = channel sidebar, true = active chat message view
    private val _isChatOpen = MutableStateFlow(false)
    val isChatOpen: StateFlow<Boolean> = _isChatOpen.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    val fallbackProfile = UserProfile(
        id = currentUserId,
        userId = currentUserId,
        privateUsername = initialPrivateUsername,
        displayName = initialDisplayName.ifBlank { "Pulse Member" }.take(40),
        photoUrl = initialPhotoUrl,
        status = "Online",
    )

    val profileState: StateFlow<UserProfile> = repository.observeProfile(currentUserId)
        .map { it ?: fallbackProfile }
        .catch { error ->
            val root = error.unwrapFirestoreError()
            Log.w(TAG, "Profile stream error", root)
            emit(fallbackProfile)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = fallbackProfile,
        )

    val joinedServersState: StateFlow<UiState<List<JoinedServer>>> =
        repository.observeJoinedServers(currentUserId)
            .map<List<JoinedServer>, UiState<List<JoinedServer>>> { UiState.Success(it) }
            .catch { error ->
                val root = error.unwrapFirestoreError()
                Log.w(TAG, "Joined servers stream error", root)
                emit(UiState.Error(root.message ?: "Failed to load your servers"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading,
            )

    val publicServersState: StateFlow<UiState<List<CommunityServer>>> =
        repository.observePublicServers(currentUserId)
            .map<List<CommunityServer>, UiState<List<CommunityServer>>> { UiState.Success(it) }
            .catch { error ->
                val root = error.unwrapFirestoreError()
                Log.w(TAG, "Public servers stream error", root)
                emit(UiState.Error(root.message ?: "Failed to load public servers"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading,
            )

    val activeServerState: StateFlow<UiState<CommunityServer?>> = _selectedServerId
        .flatMapLatest { serverId ->
            if (serverId.isNullOrBlank()) {
                flowOf(UiState.Success(null))
            } else {
                repository.observeServer(serverId, currentUserId)
                    .map<CommunityServer?, UiState<CommunityServer?>> { UiState.Success(it) }
                    .catch { error ->
                        val root = error.unwrapFirestoreError()
                        Log.w(TAG, "Server stream error", root)
                        emit(UiState.Error(root.message ?: "Failed to load server"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Success(null),
        )

    private val activeServerInfo = activeServerState.map { state ->
        (state as? UiState.Success)?.data
    }

    val channelsState: StateFlow<UiState<List<Channel>>> = activeServerInfo
        .flatMapLatest { server ->
            if (server == null || server.id.isBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeChannels(server.id, server.publicServer, currentUserId)
                    .map<List<Channel>, UiState<List<Channel>>> { UiState.Success(it) }
                    .catch { error ->
                        val root = error.unwrapFirestoreError()
                        Log.w(TAG, "Channels stream error", root)
                        emit(UiState.Error(root.message ?: "Failed to load channels"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    val membersState: StateFlow<UiState<List<ServerMember>>> = activeServerInfo
        .flatMapLatest { server ->
            if (server == null || server.id.isBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMembers(server.id, server.publicServer, currentUserId)
                    .map<List<ServerMember>, UiState<List<ServerMember>>> { UiState.Success(it) }
                    .catch { error ->
                        val root = error.unwrapFirestoreError()
                        Log.w(TAG, "Members stream error", root)
                        emit(UiState.Error(root.message ?: "Failed to load members"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    private val activeChannelKey = combine(activeServerInfo, _selectedChannelId) { server, channelId ->
        if (server == null || server.id.isBlank() || channelId.isBlank()) null
        else ActiveChannelKey(server.id, server.publicServer, channelId)
    }

    val messagesState: StateFlow<UiState<List<ChatMessage>>> = activeChannelKey
        .flatMapLatest { key ->
            if (key == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(key.serverId, key.channelId, key.publicServer, currentUserId)
                    .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val root = error.unwrapFirestoreError()
                        Log.w(TAG, "Messages stream error", root)
                        emit(UiState.Error(root.message ?: "Failed to load messages"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(initialPrivateUsername, initialDisplayName, initialPhotoUrl)
        }
    }

    fun selectDiscover() {
        _workspaceMode.value = WorkspaceMode.DISCOVER
        _isChatOpen.value = false
    }

    fun selectServer(serverId: String) {
        _selectedServerId.value = serverId
        _selectedChannelId.value = "general"
        _workspaceMode.value = WorkspaceMode.SERVER
        _isChatOpen.value = false
    }

    fun selectChannel(channelId: String) {
        _selectedChannelId.value = channelId
        _isChatOpen.value = true
    }

    fun closeChatPane() {
        _isChatOpen.value = false
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateSelectedCategory(category: String) {
        _selectedCategory.value = category
    }

    fun createServer(
        name: String,
        description: String,
        category: String,
        accentHex: String,
        publicServer: Boolean,
        onDone: () -> Unit = {},
    ) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createServer(
                name = name,
                description = description,
                category = category,
                accentHex = accentHex,
                publicServer = publicServer,
                profile = profileState.value,
            )
            _isBusy.value = false
            result.onSuccess { serverId ->
                _selectedServerId.value = serverId
                _selectedChannelId.value = "general"
                _workspaceMode.value = WorkspaceMode.SERVER
                _isChatOpen.value = true
                _events.emit("Server created! Share the invite code to grow it.")
                onDone()
            }.onFailure { err ->
                _events.emit(err.message ?: "Could not create server.")
            }
        }
    }

    fun launchStarterTemplate(template: StarterServerTemplate) {
        createServer(
            name = template.name,
            description = template.description,
            category = template.category,
            accentHex = template.accentHex,
            publicServer = true,
        )
    }

    fun joinServer(server: CommunityServer) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.joinServer(server, profileState.value)
            _isBusy.value = false
            result.onSuccess {
                _selectedServerId.value = server.id
                _selectedChannelId.value = "general"
                _workspaceMode.value = WorkspaceMode.SERVER
                _isChatOpen.value = true
                _events.emit("Joined ${server.name}!")
            }.onFailure { err ->
                _events.emit(err.message ?: "Could not join server.")
            }
        }
    }

    fun joinByInviteCode(code: String, onDone: () -> Unit = {}) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.joinServerByInviteCode(code, profileState.value)
            _isBusy.value = false
            result.onSuccess { serverId ->
                _selectedServerId.value = serverId
                _selectedChannelId.value = "general"
                _workspaceMode.value = WorkspaceMode.SERVER
                _isChatOpen.value = true
                _events.emit("Joined server!")
                onDone()
            }.onFailure { err ->
                _events.emit(err.message ?: "Invalid invite code.")
            }
        }
    }

    fun leaveServer(server: CommunityServer, onDone: () -> Unit = {}) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.leaveServer(server)
            _isBusy.value = false
            result.onSuccess {
                _selectedServerId.value = null
                _workspaceMode.value = WorkspaceMode.DISCOVER
                _isChatOpen.value = false
                _events.emit("Left ${server.name}.")
                onDone()
            }.onFailure { err ->
                _events.emit(err.message ?: "Could not leave server.")
            }
        }
    }

    fun deleteServer(server: CommunityServer, onDone: () -> Unit = {}) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteServer(server)
            _isBusy.value = false
            result.onSuccess {
                _selectedServerId.value = null
                _workspaceMode.value = WorkspaceMode.DISCOVER
                _isChatOpen.value = false
                _events.emit("Deleted ${server.name}.")
                onDone()
            }.onFailure { err ->
                _events.emit(err.message ?: "Could not delete server.")
            }
        }
    }

    fun createChannel(
        server: CommunityServer,
        name: String,
        topic: String,
        onDone: () -> Unit = {},
    ) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createChannel(server, name, topic)
            _isBusy.value = false
            result.onSuccess { slug ->
                _selectedChannelId.value = slug
                _isChatOpen.value = true
                _events.emit("Created #$slug")
                onDone()
            }.onFailure { err ->
                _events.emit(err.message ?: "Could not create channel.")
            }
        }
    }

    fun deleteChannel(serverId: String, channelId: String) {
        viewModelScope.launch {
            val result = repository.deleteChannel(serverId, channelId)
            result.onSuccess {
                if (_selectedChannelId.value == channelId) {
                    _selectedChannelId.value = "general"
                }
                _events.emit("Channel deleted.")
            }.onFailure { err ->
                _events.emit(err.message ?: "Could not delete channel.")
            }
        }
    }

    fun sendMessage(server: CommunityServer, channelId: String, text: String, onSent: () -> Unit = {}) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val result = repository.sendMessage(server, channelId, trimmed, profileState.value)
            result.onSuccess {
                onSent()
            }.onFailure { err ->
                _events.emit(err.message ?: "Failed to send message.")
            }
        }
    }

    fun editMessage(serverId: String, channelId: String, messageId: String, newText: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.editMessage(serverId, channelId, messageId, newText)
            result.onSuccess {
                onDone()
            }.onFailure { err ->
                _events.emit(err.message ?: "Failed to edit message.")
            }
        }
    }

    fun deleteMessage(serverId: String, channelId: String, messageId: String) {
        viewModelScope.launch {
            val result = repository.deleteMessage(serverId, channelId, messageId)
            result.onFailure { err ->
                _events.emit(err.message ?: "Failed to delete message.")
            }
        }
    }

    fun toggleReaction(serverId: String, channelId: String, message: ChatMessage, emoji: String) {
        viewModelScope.launch {
            val result = repository.toggleReaction(serverId, channelId, message, emoji)
            result.onFailure { err ->
                _events.emit(err.message ?: "Failed to update reaction.")
            }
        }
    }

    fun saveProfile(displayName: String, status: String, bio: String, onDone: () -> Unit = {}) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val joinedIds = (joinedServersState.value as? UiState.Success)?.data?.map { it.serverId }.orEmpty()
            val result = repository.updateProfile(
                displayName = displayName,
                status = status,
                bio = bio,
                photoUrl = profileState.value.photoUrl,
                joinedServerIds = joinedIds,
            )
            _isBusy.value = false
            result.onSuccess {
                _events.emit("Profile updated!")
                onDone()
            }.onFailure { err ->
                _events.emit(err.message ?: "Could not update profile.")
            }
        }
    }

    fun emitMessage(message: String) {
        viewModelScope.launch { _events.emit(message) }
    }

    private companion object {
        const val TAG = "PulseVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
