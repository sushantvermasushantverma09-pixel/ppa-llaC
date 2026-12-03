package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.QuadCallRepository
import com.example.data.model.AppPreferences
import com.example.data.model.CallInvite
import com.example.data.model.CallMode
import com.example.data.model.CallRoom
import com.example.data.model.ContactEntry
import com.example.data.model.InviteStatus
import com.example.data.model.NetworkQuality
import com.example.data.model.RoomParticipant
import com.example.data.model.RoomStatus
import com.example.data.model.ThemeMode
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.preferences.UserPreferencesRepository
import com.example.rtc.RtcEngineState
import com.example.rtc.WebRtcEngine
import com.example.service.CallNotificationAction
import com.example.service.CallNotificationBus
import com.example.service.CallNotificationService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ActiveCallUiState(
    val room: CallRoom? = null,
    val participants: List<RoomParticipant> = emptyList(),
    val localMuted: Boolean = false,
    val localVideoEnabled: Boolean = false,
    val noiseSuppressionDb: Int = -24,
    val isJoining: Boolean = false,
    val error: String? = null
)

class QuadCallViewModel(
    private val repository: QuadCallRepository,
    private val prefsRepository: UserPreferencesRepository,
    private val appContext: Context,
    val currentUserId: String
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = prefsRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppPreferences())

    val userProfile: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catchFirestore("observeUserProfile")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val contacts: StateFlow<UiState<List<ContactEntry>>> = repository.observeContacts(currentUserId)
        .map<List<ContactEntry>, UiState<List<ContactEntry>>> { UiState.Success(it) }
        .catchFirestore("observeContacts")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val activeRooms: StateFlow<UiState<List<CallRoom>>> = repository.observeMyActiveRooms(currentUserId)
        .map<List<CallRoom>, UiState<List<CallRoom>>> { UiState.Success(it) }
        .catchFirestore("observeMyActiveRooms")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _simulatedInvite = MutableStateFlow<CallInvite?>(null)
    val incomingInvite: StateFlow<CallInvite?> = combine(
        repository.observeIncomingInvites(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(emptyList())
            },
        _simulatedInvite
    ) { remoteInvites, simulated ->
        remoteInvites.firstOrNull() ?: simulated
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _activeCallState = MutableStateFlow(ActiveCallUiState())
    val activeCallState: StateFlow<ActiveCallUiState> = _activeCallState.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents = _toastEvents.asSharedFlow()

    private val _navigateToCallEvent = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val navigateToCallEvent = _navigateToCallEvent.asSharedFlow()

    private val _callEndedEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val callEndedEvent = _callEndedEvent.asSharedFlow()

    private var activeRoomCode: String? = null
    private var roomObserverJob: Job? = null
    private var signalObserverJob: Job? = null
    private val participantObserverJobs = mutableMapOf<String, Job>()
    private val participantMap = mutableMapOf<String, RoomParticipant>()

    val rtcEngine: WebRtcEngine = WebRtcEngine(appContext) { toUid, type, payload, sdpMid, sdpMLineIndex ->
        val roomCode = activeRoomCode ?: return@WebRtcEngine
        viewModelScope.launch {
            repository.sendWebRtcSignal(roomCode, toUid, type, payload, sdpMid, sdpMLineIndex)
        }
    }

    val rtcState: StateFlow<RtcEngineState> = rtcEngine.state

    init {
        viewModelScope.launch {
            repository.ensureUserProfile().onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to sync user profile")
            }
        }
        observeIncomingAlertSideEffects()
        observeNotificationActionBus()
    }

    private fun observeIncomingAlertSideEffects() {
        var lastRingingId: String? = null
        viewModelScope.launch {
            incomingInvite.collectLatest { invite ->
                if (invite != null && invite.id != lastRingingId && activeRoomCode == null) {
                    lastRingingId = invite.id
                    val prefs = preferences.value
                    CallNotificationService.startIncomingCallAlert(
                        context = appContext,
                        inviteId = invite.id,
                        callerName = invite.callerName,
                        roomCode = invite.roomId,
                        roomName = invite.roomName,
                        callMode = invite.callMode,
                        highVolumeOverride = prefs.highVolumeRingtoneOverride,
                        vibrate = prefs.vibrateOnIncoming
                    )
                } else if (invite == null && lastRingingId != null) {
                    lastRingingId = null
                    if (activeRoomCode == null) {
                        CallNotificationService.stopRingtoneAndDismiss(appContext)
                    }
                }
            }
        }
    }

    private fun observeNotificationActionBus() {
        viewModelScope.launch {
            CallNotificationBus.actions.collectLatest { action ->
                when (action) {
                    is CallNotificationAction.Answer -> {
                        val invite = incomingInvite.value
                        if (invite != null) {
                            answerIncomingInvite(invite)
                        } else if (action.roomCode.length == 6) {
                            _navigateToCallEvent.tryEmit(action.roomCode)
                        }
                    }
                    is CallNotificationAction.Decline -> {
                        val invite = incomingInvite.value
                        if (invite != null) {
                            declineIncomingInvite(invite)
                        } else if (action.inviteId.isNotBlank() && !action.inviteId.startsWith("test_")) {
                            repository.respondToInvite(action.inviteId, InviteStatus.DECLINED)
                        }
                    }
                    CallNotificationAction.Hangup -> {
                        leaveActiveCall()
                    }
                }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepository.setThemeMode(mode) }
    }

    fun toggleThemeLightDark() {
        val next = if (preferences.value.themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
        setThemeMode(next)
    }

    fun setAiNoiseCancellation(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setAiNoiseCancellation(enabled)
            rtcEngine.updateNoiseCancellation(enabled)
            activeRoomCode?.let { code ->
                syncLocalParticipantDoc(code)
            }
        }
    }

    fun setSpatialAudio(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setSpatialAudio(enabled)
            val peers = _activeCallState.value.room?.participantUids?.filter { it != currentUserId }.orEmpty()
            rtcEngine.updateSpatialAudio(enabled, peers)
        }
    }

    fun setLowDataMode(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setLowDataMode(enabled)
            rtcEngine.updateAdaptiveAndLowData(enabled)
            activeRoomCode?.let { code ->
                syncLocalParticipantDoc(code)
            }
        }
    }

    fun setHighVolumeRingtoneOverride(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setHighVolumeRingtoneOverride(enabled) }
    }

    fun setVibrateOnIncoming(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setVibrateOnIncoming(enabled) }
    }

    fun addContactByDialCode(dialCode: String, speedDialSlot: Int = 0) {
        viewModelScope.launch {
            repository.addContactByDialCode(dialCode, speedDialSlot)
                .onSuccess { contact ->
                    _toastEvents.tryEmit("Added ${contact.displayName} (${contact.dialCode})")
                }
                .onFailure { err ->
                    _toastEvents.tryEmit(err.localizedMessage ?: "Unable to add contact")
                }
        }
    }

    fun removeContact(contactId: String) {
        viewModelScope.launch {
            repository.removeContact(contactId)
                .onFailure { _toastEvents.tryEmit(it.localizedMessage ?: "Failed to remove contact") }
        }
    }

    fun createAndEnterRoom(
        roomName: String,
        callMode: CallMode,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val prefs = preferences.value
            val displayName = currentDisplayName()
            _activeCallState.update { it.copy(isJoining = true, error = null) }
            repository.createCallRoom(
                roomName = roomName,
                callMode = callMode,
                lowDataMode = prefs.lowDataMode,
                noiseCancellationEnabled = prefs.aiNoiseCancellation,
                spatialAudioEnabled = prefs.spatialAudio,
                displayName = displayName
            ).onSuccess { room ->
                _activeCallState.update { it.copy(isJoining = false) }
                onCreated(room.roomCode)
            }.onFailure { err ->
                _activeCallState.update { it.copy(isJoining = false, error = err.localizedMessage) }
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to create room")
            }
        }
    }

    fun joinRoomByCode(roomCode: String, onJoined: (String) -> Unit) {
        viewModelScope.launch {
            val prefs = preferences.value
            _activeCallState.update { it.copy(isJoining = true, error = null) }
            repository.joinCallRoom(
                roomCode = roomCode,
                displayName = currentDisplayName(),
                lowDataMode = prefs.lowDataMode,
                noiseCancellationEnabled = prefs.aiNoiseCancellation
            ).onSuccess { room ->
                _activeCallState.update { it.copy(isJoining = false) }
                onJoined(room.roomCode)
            }.onFailure { err ->
                _activeCallState.update { it.copy(isJoining = false, error = err.localizedMessage) }
                _toastEvents.tryEmit(err.localizedMessage ?: "Unable to join room")
            }
        }
    }

    fun dialFriendByCode(dialCode: String, callMode: CallMode, onRoomReady: (String) -> Unit) {
        viewModelScope.launch {
            val lookup = repository.lookupByDialCode(dialCode)
            val target = lookup.getOrNull()
            if (target == null) {
                _toastEvents.tryEmit("No QuadCall user found for dial code $dialCode")
                return@launch
            }
            if (target.ownerUid == currentUserId) {
                _toastEvents.tryEmit("Cannot dial your own code")
                return@launch
            }
            val prefs = preferences.value
            repository.createCallRoom(
                roomName = "${currentDisplayName()} & ${target.displayName}",
                callMode = callMode,
                lowDataMode = prefs.lowDataMode,
                noiseCancellationEnabled = prefs.aiNoiseCancellation,
                spatialAudioEnabled = prefs.spatialAudio,
                displayName = currentDisplayName()
            ).onSuccess { room ->
                repository.sendCallInvite(
                    calleeUid = target.ownerUid,
                    callerName = currentDisplayName(),
                    roomCode = room.roomCode,
                    roomName = room.roomName,
                    callMode = callMode
                )
                _toastEvents.tryEmit("Ringing ${target.displayName}...")
                onRoomReady(room.roomCode)
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Call failed")
            }
        }
    }

    fun ringContactInActiveRoom(contact: ContactEntry) {
        val room = _activeCallState.value.room ?: return
        if (room.participantUids.size >= 4) {
            _toastEvents.tryEmit("Room is at 4/4 maximum capacity")
            return
        }
        viewModelScope.launch {
            repository.sendCallInvite(
                calleeUid = contact.contactUid,
                callerName = currentDisplayName(),
                roomCode = room.roomCode,
                roomName = room.roomName,
                callMode = room.parsedCallMode
            ).onSuccess {
                _toastEvents.tryEmit("Sent high-volume ring alert to ${contact.displayName}")
            }.onFailure {
                _toastEvents.tryEmit(it.localizedMessage ?: "Could not ring friend")
            }
        }
    }

    fun triggerTestIncomingAlert() {
        viewModelScope.launch {
            val prefs = preferences.value
            val created = repository.createCallRoom(
                roomName = "4-Person E2EE Test Room",
                callMode = CallMode.VIDEO,
                lowDataMode = prefs.lowDataMode,
                noiseCancellationEnabled = prefs.aiNoiseCancellation,
                spatialAudioEnabled = prefs.spatialAudio,
                displayName = currentDisplayName()
            ).getOrNull() ?: return@launch

            _simulatedInvite.value = CallInvite(
                id = "test_invite_${created.roomCode}",
                callerUid = "demo_caller",
                callerName = "Alex Rivera",
                calleeUid = currentUserId,
                roomId = created.roomCode,
                roomName = created.roomName,
                callMode = CallMode.VIDEO.name,
                status = InviteStatus.RINGING.name
            )
        }
    }

    fun handlePendingRoomIntent(
        roomCode: String,
        inviteId: String?,
        fromAnswerAction: Boolean,
        onJoined: (String) -> Unit
    ) {
        if (fromAnswerAction) {
            CallNotificationService.stopRingtoneAndDismiss(appContext)
            _simulatedInvite.value = null
            if (!inviteId.isNullOrBlank() && !inviteId.startsWith("test_")) {
                viewModelScope.launch {
                    repository.respondToInvite(inviteId, InviteStatus.ACCEPTED)
                }
            }
        }
        joinRoomByCode(roomCode, onJoined)
    }

    fun answerIncomingInvite(invite: CallInvite) {
        CallNotificationService.stopRingtoneAndDismiss(appContext)
        _simulatedInvite.value = null
        viewModelScope.launch {
            if (!invite.id.startsWith("test_")) {
                repository.respondToInvite(invite.id, InviteStatus.ACCEPTED)
            }
            joinRoomByCode(invite.roomId) { code ->
                _navigateToCallEvent.tryEmit(code)
            }
        }
    }

    fun declineIncomingInvite(invite: CallInvite) {
        CallNotificationService.stopRingtoneAndDismiss(appContext)
        _simulatedInvite.value = null
        viewModelScope.launch {
            if (invite.id.startsWith("test_")) {
                if (invite.roomId.length == 6) {
                    repository.leaveCallRoom(invite.roomId)
                }
            } else {
                repository.respondToInvite(invite.id, InviteStatus.DECLINED)
            }
        }
    }

    fun attachToCallRoom(
        roomCode: String,
        hasMicPermission: Boolean,
        hasCameraPermission: Boolean
    ) {
        if (activeRoomCode == roomCode && roomObserverJob != null) return
        activeRoomCode = roomCode
        val prefs = preferences.value

        roomObserverJob?.cancel()
        roomObserverJob = viewModelScope.launch {
            repository.observeRoom(roomCode).collectLatest { room ->
                if (room == null || room.parsedStatus == RoomStatus.ENDED) {
                    if (room?.parsedStatus == RoomStatus.ENDED && activeRoomCode == roomCode) {
                        _toastEvents.tryEmit("Call room ended")
                        cleanupLocalCallSession()
                        _callEndedEvent.tryEmit(Unit)
                    } else {
                        _activeCallState.update { it.copy(room = room) }
                    }
                    return@collectLatest
                }
                val isVideo = room.parsedCallMode == CallMode.VIDEO
                if (!rtcEngine.state.value.isInitialized) {
                    rtcEngine.startSession(
                        localUserId = currentUserId,
                        enableVideo = isVideo,
                        hasMicPermission = hasMicPermission,
                        hasCameraPermission = hasCameraPermission,
                        aiNoiseCancellation = prefs.aiNoiseCancellation,
                        spatialAudio = prefs.spatialAudio,
                        lowData = prefs.lowDataMode
                    )
                    _activeCallState.update {
                        it.copy(
                            room = room,
                            localMuted = false,
                            localVideoEnabled = isVideo && hasCameraPermission
                        )
                    }
                    CallNotificationService.startOngoingCall(appContext, room.roomCode, room.roomName)
                } else {
                    _activeCallState.update { it.copy(room = room) }
                }

                syncParticipantObservers(roomCode, room.participantUids)
                rtcEngine.syncMeshPeers(room.participantUids)
            }
        }

        signalObserverJob?.cancel()
        signalObserverJob = viewModelScope.launch {
            repository.observeIncomingSignals(roomCode, currentUserId).collectLatest { signals ->
                signals.forEach { sig ->
                    rtcEngine.handleIncomingSignal(sig) { consumedId ->
                        viewModelScope.launch {
                            repository.deleteSignal(roomCode, consumedId)
                        }
                    }
                }
            }
        }
    }

    private fun syncParticipantObservers(roomCode: String, participantUids: List<String>) {
        val currentKeys = participantObserverJobs.keys.toList()
        for (uid in currentKeys) {
            if (uid !in participantUids) {
                participantObserverJobs.remove(uid)?.cancel()
                participantMap.remove(uid)
            }
        }
        for (uid in participantUids.take(4)) {
            if (!participantObserverJobs.containsKey(uid)) {
                participantObserverJobs[uid] = viewModelScope.launch {
                    repository.observeParticipant(roomCode, uid).collectLatest { participant ->
                        if (participant != null) {
                            participantMap[uid] = participant
                        } else {
                            participantMap.remove(uid)
                        }
                        val ordered = participantUids.mapNotNull { participantMap[it] }
                        _activeCallState.update { it.copy(participants = ordered) }
                    }
                }
            }
        }
        val ordered = participantUids.mapNotNull { participantMap[it] }
        _activeCallState.update { it.copy(participants = ordered) }
    }

    fun toggleLocalMute() {
        val next = !_activeCallState.value.localMuted
        rtcEngine.updateAudioMuted(next)
        _activeCallState.update { it.copy(localMuted = next) }
        activeRoomCode?.let { code ->
            viewModelScope.launch { syncLocalParticipantDoc(code) }
        }
    }

    fun toggleLocalVideo(hasCameraPermission: Boolean) {
        if (!hasCameraPermission) {
            _toastEvents.tryEmit("Camera permission is required for video")
            return
        }
        val next = !_activeCallState.value.localVideoEnabled
        rtcEngine.updateVideoEnabled(next)
        _activeCallState.update { it.copy(localVideoEnabled = next) }
        activeRoomCode?.let { code ->
            viewModelScope.launch { syncLocalParticipantDoc(code) }
        }
    }

    fun toggleSpeakerphone() {
        val next = !rtcEngine.state.value.speakerphoneOn
        rtcEngine.setSpeakerphone(next)
    }

    fun switchCamera() {
        rtcEngine.switchCamera()
    }

    private suspend fun syncLocalParticipantDoc(roomCode: String) {
        val call = _activeCallState.value
        val room = call.room
        val slot = room?.participantUids?.indexOf(currentUserId)?.coerceIn(0, 3) ?: 0
        val prefs = preferences.value
        val quality = if (prefs.lowDataMode) NetworkQuality.LOW_DATA else rtcEngine.state.value.currentNetworkQuality
        repository.upsertParticipantState(
            roomCode = roomCode,
            displayName = currentDisplayName(),
            audioMuted = call.localMuted,
            videoEnabled = call.localVideoEnabled,
            spatialSlot = slot,
            noiseCancellationActive = prefs.aiNoiseCancellation,
            networkQuality = quality
        )
    }

    private fun cleanupLocalCallSession() {
        activeRoomCode = null
        roomObserverJob?.cancel()
        roomObserverJob = null
        signalObserverJob?.cancel()
        signalObserverJob = null
        participantObserverJobs.values.forEach { it.cancel() }
        participantObserverJobs.clear()
        participantMap.clear()
        rtcEngine.release()
        CallNotificationService.stopService(appContext)
        _activeCallState.value = ActiveCallUiState()
    }

    fun leaveActiveCall() {
        val code = activeRoomCode
        cleanupLocalCallSession()

        if (code != null) {
            viewModelScope.launch {
                repository.leaveCallRoom(code)
            }
        }
    }

    private fun currentDisplayName(): String {
        val state = userProfile.value
        return (state as? UiState.Success)?.data?.displayName?.takeIf { it.isNotBlank() } ?: "Caller"
    }

    private fun <T> kotlinx.coroutines.flow.Flow<UiState<T>>.catchFirestore(
        source: String
    ): kotlinx.coroutines.flow.Flow<UiState<T>> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error in $source", rootError)
        emit(UiState.Error(rootError.message ?: "Unable to sync with QuadCall"))
    }

    override fun onCleared() {
        super.onCleared()
        rtcEngine.release()
    }

    private companion object {
        const val TAG = "QuadCallVM"
    }
}
