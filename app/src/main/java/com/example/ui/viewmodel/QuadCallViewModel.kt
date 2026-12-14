package com.example.ui.viewmodel

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.firestore.QuadCallRepository
import com.example.data.model.AppPreferences
import com.example.data.model.CallHistoryDirection
import com.example.data.model.CallHistoryItem
import com.example.data.model.CallInvite
import com.example.data.model.CallMode
import com.example.data.model.CallRoom
import com.example.data.model.ChatMessage
import com.example.data.model.ContactEntry
import com.example.data.model.ContactsFilter
import com.example.data.model.InviteStatus
import com.example.data.model.NetworkQuality
import com.example.data.model.PendingWhatsAppInvite
import com.example.data.model.PhonebookContact
import com.example.data.model.RoomParticipant
import com.example.data.model.RoomStatus
import com.example.data.model.SyncedContactItem
import com.example.data.model.ThemeMode
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.preferences.UserPreferencesRepository
import com.example.rtc.AudioAppliedDiagnostics
import com.example.rtc.AudioDiagnosticsHelper
import com.example.rtc.CallEventSoundPlayer
import com.example.rtc.LiveKitCallingService
import com.example.rtc.LiveKitCallingState
import com.example.rtc.LiveKitConfigStatus
import com.example.rtc.RingtoneController
import com.example.rtc.RtcEngineState
import com.example.rtc.WebRtcEngine
import com.example.service.CallNotificationAction
import com.example.service.CallNotificationBus
import com.example.service.CallNotificationService
import com.example.service.ChatNotificationHelper
import com.example.util.PhoneNumberHelper
import com.example.util.PhonebookContactsHelper
import com.example.util.WhatsAppInviteHelper
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.messaging.FirebaseMessaging
import kotlin.random.Random
import kotlinx.coroutines.tasks.await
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    val currentUserId: String,
    private val preferredEmail: String? = null
) : ViewModel() {

    private val settingsSyncMutex = Mutex()

    val preferences: StateFlow<AppPreferences> = prefsRepository.preferencesFlowForUser(currentUserId)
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

    private val _hasContactsPermission = MutableStateFlow(
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
    )
    val hasContactsPermission: StateFlow<Boolean> = _hasContactsPermission.asStateFlow()

    private val _syncedContacts = MutableStateFlow<UiState<List<SyncedContactItem>>>(UiState.Success(emptyList()))
    val syncedContacts: StateFlow<UiState<List<SyncedContactItem>>> = _syncedContacts.asStateFlow()

    private val _isSyncingPhonebook = MutableStateFlow(false)
    val isSyncingPhonebook: StateFlow<Boolean> = _isSyncingPhonebook.asStateFlow()

    private val _contactsSearchQuery = MutableStateFlow("")
    val contactsSearchQuery: StateFlow<String> = _contactsSearchQuery.asStateFlow()

    private val _contactsFilter = MutableStateFlow(ContactsFilter.ALL)
    val contactsFilter: StateFlow<ContactsFilter> = _contactsFilter.asStateFlow()

    private val _pendingWhatsAppInvite = MutableStateFlow<PendingWhatsAppInvite?>(null)
    val pendingWhatsAppInvite: StateFlow<PendingWhatsAppInvite?> = _pendingWhatsAppInvite.asStateFlow()

    private val _isSavingPhone = MutableStateFlow(false)
    val isSavingPhone: StateFlow<Boolean> = _isSavingPhone.asStateFlow()

    private val _phoneConfirmError = MutableStateFlow<String?>(null)
    val phoneConfirmError: StateFlow<String?> = _phoneConfirmError.asStateFlow()

    val callHistory: StateFlow<UiState<List<CallHistoryItem>>> = combine(
        repository.observeCallHistory(currentUserId),
        contacts,
        _syncedContacts
    ) { invites, savedState, syncedState ->
        val savedNames = (savedState as? UiState.Success)?.data
            ?.associate { it.contactUid to it.displayName }
            .orEmpty()
        val syncedNames = (syncedState as? UiState.Success)?.data
            ?.mapNotNull { item ->
                item.matchedUser?.ownerUid?.let { uid -> uid to item.phonebook.displayName }
            }
            ?.toMap()
            .orEmpty()

        val items = invites.map { invite ->
            val isOutgoing = invite.callerUid == currentUserId
            val peerUid = if (isOutgoing) invite.calleeUid else invite.callerUid
            val status = invite.parsedStatus
            val direction = when {
                isOutgoing -> CallHistoryDirection.OUTGOING
                status == InviteStatus.ACCEPTED -> CallHistoryDirection.INCOMING
                else -> CallHistoryDirection.MISSED
            }
            val peerName = if (isOutgoing) {
                invite.calleeName?.takeIf { it.isNotBlank() }
                    ?: syncedNames[peerUid]
                    ?: savedNames[peerUid]
                    ?: invite.roomName.substringAfter("& ", missingDelimiterValue = "").takeIf { it.isNotBlank() }
                    ?: "QuadCall Contact"
            } else {
                invite.callerName.takeIf { it.isNotBlank() }
                    ?: syncedNames[peerUid]
                    ?: savedNames[peerUid]
                    ?: "QuadCall Caller"
            }
            val ts = invite.createdAt ?: invite.updatedAt
            val millis = if (ts != null) {
                ts.seconds * 1000L + (ts.nanoseconds / 1_000_000L)
            } else {
                System.currentTimeMillis()
            }
            CallHistoryItem(
                id = invite.id,
                peerUid = peerUid,
                peerName = peerName,
                direction = direction,
                callMode = invite.parsedCallMode,
                timestampMillis = millis,
                roomId = invite.roomId,
                inviteStatus = status
            )
        }
        UiState.Success(items) as UiState<List<CallHistoryItem>>
    }
        .catchFirestore("observeCallHistory")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private var activeRoomCode: String? = null
    private var roomObserverJob: Job? = null
    private var signalObserverJob: Job? = null
    private val participantObserverJobs = mutableMapOf<String, Job>()
    private val participantMap = mutableMapOf<String, RoomParticipant>()
    private val activeOutgoingInviteIds = mutableListOf<String>()
    private var meshSoundRemotePeers: Set<String> = emptySet()
    private var meshCallHadRemotePeer: Boolean = false

    val rtcEngine: WebRtcEngine = WebRtcEngine(appContext) { toUid, type, payload, sdpMid, sdpMLineIndex ->
        if (liveKitCallingService.state.value.isActive) return@WebRtcEngine
        val roomCode = activeRoomCode ?: return@WebRtcEngine
        viewModelScope.launch {
            repository.sendWebRtcSignal(roomCode, toUid, type, payload, sdpMid, sdpMLineIndex)
        }
    }

    val rtcState: StateFlow<RtcEngineState> = rtcEngine.state

    val liveKitCallingService: LiveKitCallingService = LiveKitCallingService(appContext)
    val liveKitState: StateFlow<LiveKitCallingState> = liveKitCallingService.state

    private val _audioDiagnosticsRefreshTick = MutableStateFlow(0)
    val audioDiagnostics: StateFlow<AudioAppliedDiagnostics> = combine(
        liveKitCallingService.state,
        rtcEngine.state,
        preferences,
        _audioDiagnosticsRefreshTick
    ) { lk, rtc, prefs, _ ->
        AudioDiagnosticsHelper.readSnapshot(
            context = appContext,
            liveKitState = lk,
            rtcState = rtc,
            aiNoiseCancellationPref = prefs.aiNoiseCancellation,
            autoGainControlPref = prefs.autoGainControl
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000L),
        AudioDiagnosticsHelper.readSnapshot(
            context = appContext,
            liveKitState = liveKitCallingService.state.value,
            rtcState = rtcEngine.state.value,
            aiNoiseCancellationPref = preferences.value.aiNoiseCancellation,
            autoGainControlPref = preferences.value.autoGainControl
        )
    )

    fun refreshAudioDiagnostics() {
        _audioDiagnosticsRefreshTick.update { it + 1 }
    }

    private var liveKitConnectJob: Job? = null

    init {
        ChatNotificationHelper.ensureMessageChannel(appContext)
        viewModelScope.launch {
            repository.ensureUserProfile(preferredEmail).onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to sync user profile")
            }
            syncFcmRegistrationToken()
            if (_hasContactsPermission.value) {
                syncPhonebookContacts(granted = true)
            }
        }
        observeAccountSettingsSync()
        observeIncomingAlertSideEffects()
        observeIncomingChatMessageAlerts()
        observeNotificationActionBus()
        observeRnnoiseTelemetry()
        observeAudioRouteNotifications()
    }

    private fun observeAccountSettingsSync() {
        viewModelScope.launch {
            var pushedInitialSnapshot = false
            repository.observeUserSettings(currentUserId)
                .catch { err ->
                    Log.w(TAG, "Cloud settings listener skipped: ${err.localizedMessage}")
                }
                .collectLatest { remote ->
                    if (remote != null) {
                        pushedInitialSnapshot = true
                        prefsRepository.applyCloudSettings(currentUserId, remote)
                    } else if (!pushedInitialSnapshot) {
                        pushedInitialSnapshot = true
                        val localSnapshot = prefsRepository.preferencesFlowForUser(currentUserId).first()
                        repository.saveUserSettings(localSnapshot)
                    }
                }
        }
    }

    @Suppress("DEPRECATION")
    private fun syncFcmRegistrationToken() {
        viewModelScope.launch {
            runCatching {
                val token = FirebaseMessaging.getInstance().token.await()
                if (token.isNotBlank()) {
                    repository.updateFcmToken(token)
                }
            }.onFailure { err ->
                Log.d("QuadCallViewModel", "FCM token unavailable yet: ${err.localizedMessage}")
            }
        }
    }

    private fun observeAudioRouteNotifications() {
        var wasActive = false
        var prevEarbuds: Boolean? = null
        viewModelScope.launch {
            combine(
                liveKitCallingService.state,
                rtcEngine.state
            ) { lk, rtc ->
                val active = lk.isActive || rtc.isInitialized
                val earbuds = if (lk.isActive) lk.earbudsConnected else rtc.earbudsConnected
                val label = if (lk.isActive) lk.activeAudioRouteLabel else rtc.activeAudioRouteLabel
                Triple(active, earbuds, label)
            }.collectLatest { (active, earbuds, label) ->
                if (!active) {
                    wasActive = false
                    prevEarbuds = null
                    return@collectLatest
                }
                if (wasActive && prevEarbuds != null && prevEarbuds != earbuds) {
                    val msg = if (earbuds) {
                        "Audio switched to $label"
                    } else {
                        "Earbuds disconnected • Speaker On"
                    }
                    _toastEvents.tryEmit(msg)
                }
                wasActive = true
                prevEarbuds = earbuds
            }
        }
    }

    private fun observeRnnoiseTelemetry() {
        viewModelScope.launch {
            combine(
                liveKitCallingService.state,
                rtcEngine.state
            ) { lkState, rtcState ->
                if (!preferences.value.aiNoiseCancellation) {
                    0
                } else if (lkState.isActive) {
                    lkState.rnnoiseTelemetry.attenuationDb
                } else {
                    rtcState.rnnoiseTelemetry.attenuationDb
                }
            }.collectLatest { attenuation ->
                _activeCallState.update { it.copy(noiseSuppressionDb = attenuation) }
            }
        }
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

    private fun observeIncomingChatMessageAlerts() {
        viewModelScope.launch {
            repository.observeIncomingMessageAlerts(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Message alerts listener skipped: ${error.localizedMessage}")
                }
                .collect { alerts ->
                    val savedNames = (contacts.value as? UiState.Success)?.data
                        ?.associate { it.contactUid to it.displayName }
                        .orEmpty()
                    val notifyEnabled = preferences.value.messageNotificationsEnabled
                    alerts.forEach { alert ->
                        if (alert.senderUid.isNotBlank() &&
                            alert.senderUid != currentUserId &&
                            alert.text.isNotBlank()
                        ) {
                            val resolvedName = savedNames[alert.senderUid]?.takeIf { it.isNotBlank() }
                                ?: alert.senderName.takeIf { it.isNotBlank() }
                                ?: "QuadCall Contact"
                            val ts = alert.createdAt
                            val tsMillis = if (ts != null) {
                                ts.seconds * 1000L + (ts.nanoseconds / 1_000_000L)
                            } else {
                                System.currentTimeMillis()
                            }
                            ChatNotificationHelper.showIncomingMessageNotification(
                                context = appContext,
                                messageId = alert.messageId.ifBlank { alert.id },
                                senderUid = alert.senderUid,
                                senderName = resolvedName,
                                messageText = alert.text,
                                notificationsEnabled = notifyEnabled,
                                timestampMillis = tsMillis
                            )
                        }
                        viewModelScope.launch {
                            repository.consumeMessageAlert(alert.id)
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

    private fun canModifySettings(): Boolean {
        if (preferences.value.settingsLocked) {
            _toastEvents.tryEmit(appContext.getString(R.string.settings_locked_toast))
            return false
        }
        return true
    }

    private suspend fun persistUserSettingChange(updateLocal: suspend () -> Unit) {
        settingsSyncMutex.withLock {
            updateLocal()
            val latest = prefsRepository.preferencesFlowForUser(currentUserId).first()
            repository.saveUserSettings(latest)
        }
    }

    fun setSettingsLocked(locked: Boolean) {
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setSettingsLocked(locked, currentUserId)
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setThemeMode(mode, currentUserId)
            }
        }
    }

    fun toggleThemeLightDark() {
        if (!canModifySettings()) return
        val next = if (preferences.value.themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
        setThemeMode(next)
    }

    fun setAiNoiseCancellation(enabled: Boolean) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setAiNoiseCancellation(enabled, currentUserId)
            }
            _activeCallState.update {
                it.copy(
                    noiseSuppressionDb = if (enabled) {
                        val activeDb = if (liveKitCallingService.state.value.isActive) {
                            liveKitCallingService.state.value.rnnoiseTelemetry.attenuationDb
                        } else {
                            rtcEngine.state.value.rnnoiseTelemetry.attenuationDb
                        }
                        activeDb.takeIf { db -> db < 0 } ?: -24
                    } else {
                        0
                    }
                )
            }
            val hasMic = ContextCompat.checkSelfPermission(
                appContext, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (liveKitCallingService.state.value.isActive) {
                liveKitCallingService.updateAudioProcessing(
                    aiNoiseCancellation = enabled,
                    autoGainControl = preferences.value.autoGainControl,
                    currentlyMuted = _activeCallState.value.localMuted,
                    hasMicPermission = hasMic
                )
            } else {
                rtcEngine.updateNoiseCancellation(enabled)
            }
            activeRoomCode?.let { code ->
                syncLocalParticipantDoc(code)
            }
        }
    }

    fun setAutoGainControl(enabled: Boolean) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setAutoGainControl(enabled, currentUserId)
            }
            val hasMic = ContextCompat.checkSelfPermission(
                appContext, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (liveKitCallingService.state.value.isActive) {
                liveKitCallingService.updateAudioProcessing(
                    aiNoiseCancellation = preferences.value.aiNoiseCancellation,
                    autoGainControl = enabled,
                    currentlyMuted = _activeCallState.value.localMuted,
                    hasMicPermission = hasMic
                )
            } else {
                rtcEngine.updateAutoGainControl(enabled)
            }
        }
    }

    fun setOpusCodecEnabled(enabled: Boolean) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setOpusCodecEnabled(enabled, currentUserId)
            }
            liveKitCallingService.updateOpusCodec(enabled, preferences.value.lowDataMode)
            rtcEngine.updateOpusCodec(enabled)
        }
    }

    fun setSpatialAudio(enabled: Boolean) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setSpatialAudio(enabled, currentUserId)
            }
            val peers = _activeCallState.value.room?.participantUids?.filter { it != currentUserId }.orEmpty()
            rtcEngine.updateSpatialAudio(enabled, peers)
        }
    }

    fun setLowDataMode(enabled: Boolean) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setLowDataMode(enabled, currentUserId)
            }
            rtcEngine.updateAdaptiveAndLowData(enabled)
            liveKitCallingService.updateLowData(enabled)
            liveKitCallingService.updateOpusCodec(preferences.value.opusCodecEnabled, enabled)
            activeRoomCode?.let { code ->
                syncLocalParticipantDoc(code)
            }
        }
    }

    fun setHighVolumeRingtoneOverride(enabled: Boolean) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setHighVolumeRingtoneOverride(enabled, currentUserId)
            }
        }
    }

    fun setVibrateOnIncoming(enabled: Boolean) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setVibrateOnIncoming(enabled, currentUserId)
            }
        }
    }

    fun setMessageNotificationsEnabled(enabled: Boolean) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setMessageNotificationsEnabled(enabled, currentUserId)
            }
        }
    }

    fun setCallJoinLeaveSoundsEnabled(enabled: Boolean) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setCallJoinLeaveSoundsEnabled(enabled, currentUserId)
            }
            liveKitCallingService.setJoinLeaveSoundsEnabled(enabled)
        }
    }

    fun setChatWallpaperUri(uri: String?) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setChatWallpaperUri(uri, currentUserId)
            }
        }
    }

    fun setChatMusicUri(uri: String?) {
        if (!canModifySettings()) return
        viewModelScope.launch {
            persistUserSettingChange {
                prefsRepository.setChatMusicUri(uri, currentUserId)
            }
        }
    }

    fun setBackgroundSetupPromptShown(shown: Boolean) {
        viewModelScope.launch { prefsRepository.setBackgroundSetupPromptShown(shown) }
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

    fun updateContactsSearchQuery(query: String) {
        _contactsSearchQuery.value = query
    }

    fun updateContactsFilter(filter: ContactsFilter) {
        _contactsFilter.value = filter
    }

    fun syncPhonebookContacts(granted: Boolean? = null) {
        val isGranted = granted ?: (
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
            )
        _hasContactsPermission.value = isGranted
        if (!isGranted) return
        if (_isSyncingPhonebook.value) return

        viewModelScope.launch {
            _isSyncingPhonebook.value = true
            if (_syncedContacts.value !is UiState.Success ||
                (_syncedContacts.value as? UiState.Success)?.data.isNullOrEmpty()
            ) {
                _syncedContacts.value = UiState.Loading
            }
            try {
                val rawContacts = PhonebookContactsHelper.loadPhonebookContacts(appContext)
                val hashes = rawContacts.map { it.phoneHash }
                val matchedMap = repository.matchPhoneHashes(hashes).getOrElse { emptyMap() }
                val myProfileHash = (userProfile.value as? UiState.Success)?.data?.phoneHash

                val synced = rawContacts
                    .filter { it.phoneHash != myProfileHash }
                    .map { phonebook ->
                        val match = matchedMap[phonebook.phoneHash]?.takeIf { it.ownerUid != currentUserId }
                        SyncedContactItem(phonebook = phonebook, matchedUser = match)
                    }
                    .sortedWith(
                        compareByDescending<SyncedContactItem> { it.isOnQuadCall }
                            .thenByDescending { it.phonebook.hasWhatsApp }
                            .thenBy { it.phonebook.displayName.lowercase() }
                    )
                _syncedContacts.value = UiState.Success(synced)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _syncedContacts.value = UiState.Error(e.localizedMessage ?: "Failed to sync phonebook contacts")
            } finally {
                _isSyncingPhonebook.value = false
            }
        }
    }

    fun clearPhoneConfirmError() {
        _phoneConfirmError.value = null
    }

    fun confirmAndSavePhoneNumber(rawPhone: String) {
        if (_isSavingPhone.value) return
        viewModelScope.launch {
            _isSavingPhone.value = true
            _phoneConfirmError.value = null
            val iso = PhoneNumberHelper.resolveDefaultCountryIso(appContext)
            val fcmToken = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
            repository.linkPhoneNumber(rawPhone, iso, fcmToken = fcmToken, preferredEmail = preferredEmail)
                .onSuccess { updated ->
                    _toastEvents.tryEmit("Saved ${updated.phoneNumber} for Phonebook Sync")
                    if (_hasContactsPermission.value) {
                        syncPhonebookContacts(granted = true)
                    }
                }
                .onFailure { err ->
                    _phoneConfirmError.value = err.localizedMessage ?: "Failed to save phone number"
                }
            _isSavingPhone.value = false
        }
    }

    fun linkMyPhoneNumber(rawPhone: String) {
        viewModelScope.launch {
            val iso = PhoneNumberHelper.resolveDefaultCountryIso(appContext)
            val fcmToken = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
            repository.linkPhoneNumber(rawPhone, iso, fcmToken = fcmToken, preferredEmail = preferredEmail)
                .onSuccess { updated ->
                    _toastEvents.tryEmit("Linked ${updated.phoneNumber} to QuadCall")
                    if (_hasContactsPermission.value) {
                        syncPhonebookContacts(granted = true)
                    }
                }
                .onFailure { err ->
                    _toastEvents.tryEmit(err.localizedMessage ?: "Failed to link phone number")
                }
        }
    }

    fun saveSyncedContact(item: SyncedContactItem, speedDialSlot: Int = 0) {
        val matched = item.matchedUser ?: return
        addContactByDialCode(matched.dialCode, speedDialSlot)
    }

    fun openWhatsAppInviteForContact(contact: PhonebookContact, callMode: CallMode = CallMode.VIDEO) {
        val activeRoom = (activeRooms.value as? UiState.Success)?.data?.firstOrNull {
            it.participantUids.size < 4
        }
        val roomCode = activeRoom?.roomCode ?: Random.nextInt(100000, 999999).toString()
        val roomName = activeRoom?.roomName ?: "${currentDisplayName()} & ${contact.displayName}".take(50)
        _pendingWhatsAppInvite.value = PendingWhatsAppInvite(
            contact = contact,
            roomCode = roomCode,
            roomName = roomName,
            callMode = callMode,
            isRoomReady = activeRoom != null,
            isBusy = false
        )
    }

    fun updatePendingWhatsAppInviteMode(mode: CallMode) {
        _pendingWhatsAppInvite.update { current ->
            current?.copy(callMode = mode)
        }
    }

    fun dismissWhatsAppInvite() {
        _pendingWhatsAppInvite.value = null
    }

    fun sendWhatsAppInvite(context: Context, shareQrImage: Boolean) {
        val pending = _pendingWhatsAppInvite.value ?: return
        viewModelScope.launch {
            _pendingWhatsAppInvite.update { it?.copy(isBusy = true) }
            val prefs = preferences.value
            val createdRoom = if (pending.isRoomReady) {
                Result.success(
                    CallRoom(
                        roomCode = pending.roomCode,
                        roomName = pending.roomName,
                        callMode = pending.callMode.name
                    )
                )
            } else {
                repository.createCallRoom(
                    roomName = pending.roomName,
                    callMode = pending.callMode,
                    lowDataMode = prefs.lowDataMode,
                    noiseCancellationEnabled = prefs.aiNoiseCancellation,
                    spatialAudioEnabled = prefs.spatialAudio,
                    displayName = currentDisplayName(),
                    preferredRoomCode = pending.roomCode
                )
            }

            createdRoom.onSuccess { room ->
                _pendingWhatsAppInvite.update {
                    it?.copy(
                        roomCode = room.roomCode,
                        roomName = room.roomName,
                        isRoomReady = true,
                        isBusy = false
                    )
                }
                val myDialCode = (userProfile.value as? UiState.Success)?.data?.dialCode.orEmpty()
                val msg = WhatsAppInviteHelper.buildInviteMessage(
                    inviterName = currentDisplayName(),
                    inviterDialCode = myDialCode,
                    roomCode = room.roomCode,
                    callMode = pending.callMode
                )
                val launched = if (shareQrImage) {
                    WhatsAppInviteHelper.shareQrInviteToWhatsApp(
                        context = context,
                        roomCode = room.roomCode,
                        callMode = pending.callMode,
                        message = msg
                    )
                } else {
                    WhatsAppInviteHelper.openWhatsAppDirectChat(
                        context = context,
                        phoneE164 = pending.contact.normalizedE164,
                        message = msg
                    )
                }
                if (!launched) {
                    _toastEvents.tryEmit("Unable to open WhatsApp or share sheet")
                }
            }.onFailure { err ->
                _pendingWhatsAppInvite.update { it?.copy(isBusy = false) }
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to prepare invite room")
            }
        }
    }

    fun joinPendingInviteRoom(onJoined: (String) -> Unit) {
        val pending = _pendingWhatsAppInvite.value ?: return
        viewModelScope.launch {
            if (pending.isRoomReady) {
                _pendingWhatsAppInvite.value = null
                onJoined(pending.roomCode)
                return@launch
            }
            _pendingWhatsAppInvite.update { it?.copy(isBusy = true) }
            val prefs = preferences.value
            repository.createCallRoom(
                roomName = pending.roomName,
                callMode = pending.callMode,
                lowDataMode = prefs.lowDataMode,
                noiseCancellationEnabled = prefs.aiNoiseCancellation,
                spatialAudioEnabled = prefs.spatialAudio,
                displayName = currentDisplayName(),
                preferredRoomCode = pending.roomCode
            ).onSuccess { room ->
                _pendingWhatsAppInvite.value = null
                onJoined(room.roomCode)
            }.onFailure { err ->
                _pendingWhatsAppInvite.update { it?.copy(isBusy = false) }
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to enter call room")
            }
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

    fun inviteContactOnWhatsApp(context: Context, contact: PhonebookContact) {
        val launched = WhatsAppInviteHelper.inviteContactToAppOnWhatsApp(
            context = context,
            phoneE164 = contact.normalizedE164,
            inviterName = currentDisplayName()
        )
        if (!launched) {
            _toastEvents.tryEmit("Unable to open WhatsApp or share sheet")
        }
    }

    fun observeChatMessages(peerUid: String): kotlinx.coroutines.flow.Flow<UiState<List<ChatMessage>>> {
        return repository.observeChatMessages(currentUserId, peerUid)
            .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
            .catchFirestore("observeChatMessages")
    }

    fun sendChatMessage(peerUid: String, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            repository.sendChatMessage(peerUid, text, currentDisplayName()).onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Unable to send message")
            }
        }
    }

    fun startDirectCall(
        calleeUid: String,
        calleeName: String,
        callMode: CallMode,
        onRoomReady: (String) -> Unit
    ) {
        if (calleeUid.isBlank() || calleeUid == currentUserId) {
            _toastEvents.tryEmit("Cannot ring your own account")
            return
        }
        viewModelScope.launch {
            val prefs = preferences.value
            val cleanPeerName = calleeName.trim().ifBlank { "Friend" }.take(32)
            repository.createCallRoom(
                roomName = cleanPeerName,
                callMode = callMode,
                lowDataMode = prefs.lowDataMode,
                noiseCancellationEnabled = prefs.aiNoiseCancellation,
                spatialAudioEnabled = prefs.spatialAudio,
                displayName = currentDisplayName()
            ).onSuccess { room ->
                repository.sendCallInvite(
                    calleeUid = calleeUid,
                    callerName = currentDisplayName(),
                    roomCode = room.roomCode,
                    roomName = cleanPeerName,
                    callMode = callMode,
                    calleeName = cleanPeerName
                ).onSuccess { inviteId ->
                    activeOutgoingInviteIds.add(inviteId)
                }
                _toastEvents.tryEmit("Calling $cleanPeerName...")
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
                callMode = room.parsedCallMode,
                calleeName = contact.displayName
            ).onSuccess { inviteId ->
                activeOutgoingInviteIds.add(inviteId)
                _toastEvents.tryEmit("Ringing ${contact.displayName}...")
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
        if (fromAnswerAction || !inviteId.isNullOrBlank()) {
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
        // Synchronously stop any ringing MediaPlayer and abandon ringtone AudioFocus before touching LiveKit/WebRTC.
        CallNotificationService.stopRingtoneAndDismiss(appContext)
        RingtoneController.stopAllActiveRinging()

        if (activeRoomCode == roomCode && roomObserverJob != null) {
            val prefs = preferences.value
            val currentRoom = _activeCallState.value.room
            val isVideo = currentRoom?.parsedCallMode == CallMode.VIDEO
            if (liveKitCallingService.state.value.isActive) {
                liveKitCallingService.refreshMediaPermissionsAndAudioRoute(
                    hasMicPermission = hasMicPermission,
                    hasCameraPermission = hasCameraPermission,
                    shouldEnableVideo = isVideo && _activeCallState.value.localVideoEnabled,
                    isMuted = _activeCallState.value.localMuted
                )
            } else if (rtcEngine.state.value.isInitialized) {
                rtcEngine.startSession(
                    localUserId = currentUserId,
                    enableVideo = isVideo,
                    hasMicPermission = hasMicPermission,
                    hasCameraPermission = hasCameraPermission,
                    aiNoiseCancellation = prefs.aiNoiseCancellation,
                    autoGainControl = prefs.autoGainControl,
                    opusCodec = prefs.opusCodecEnabled,
                    spatialAudio = prefs.spatialAudio,
                    lowData = prefs.lowDataMode
                )
                currentRoom?.participantUids?.let { rtcEngine.syncMeshPeers(it) }
            }
            return
        }
        activeRoomCode = roomCode
        val prefs = preferences.value

        roomObserverJob?.cancel()
        roomObserverJob = viewModelScope.launch {
            repository.observeRoom(roomCode).collectLatest { room ->
                if (room == null || room.parsedStatus == RoomStatus.ENDED) {
                    if (room?.parsedStatus == RoomStatus.ENDED && activeRoomCode == roomCode) {
                        if (!liveKitCallingService.state.value.isActive &&
                            rtcEngine.state.value.isInitialized &&
                            meshCallHadRemotePeer &&
                            preferences.value.callJoinLeaveSoundsEnabled
                        ) {
                            CallEventSoundPlayer.playLeaveKhat()
                        }
                        _toastEvents.tryEmit("Call room ended")
                        cleanupLocalCallSession()
                        _callEndedEvent.tryEmit(Unit)
                    } else {
                        _activeCallState.update { it.copy(room = room) }
                    }
                    return@collectLatest
                }
                val isVideo = room.parsedCallMode == CallMode.VIDEO
                val lkStatus = liveKitCallingService.refreshConfigStatus()
                val lkState = liveKitCallingService.state.value

                if (lkStatus is LiveKitConfigStatus.Ready && !lkState.isActive && !rtcEngine.state.value.isInitialized) {
                    _activeCallState.update {
                        it.copy(
                            room = room,
                            localMuted = false,
                            localVideoEnabled = isVideo && hasCameraPermission
                        )
                    }
                    CallNotificationService.startOngoingCall(
                        context = appContext,
                        roomCode = room.roomCode,
                        roomName = room.roomName,
                        transportLabel = "LiveKit Cloud TLS"
                    )
                    liveKitConnectJob?.cancel()
                    liveKitConnectJob = viewModelScope.launch {
                        val connectResult = liveKitCallingService.connectToRoom(
                            roomCode = room.roomCode,
                            localUserId = currentUserId,
                            displayName = currentDisplayName(),
                            enableVideo = isVideo,
                            hasMicPermission = hasMicPermission,
                            hasCameraPermission = hasCameraPermission,
                            aiNoiseCancellation = prefs.aiNoiseCancellation,
                            autoGainControl = prefs.autoGainControl,
                            opusCodec = prefs.opusCodecEnabled,
                            lowData = prefs.lowDataMode,
                            joinLeaveSoundsEnabled = prefs.callJoinLeaveSoundsEnabled
                        )
                        if (connectResult.isFailure && activeRoomCode == roomCode && !rtcEngine.state.value.isInitialized) {
                            _toastEvents.tryEmit("LiveKit unavailable; switching to E2EE mesh")
                            rtcEngine.startSession(
                                localUserId = currentUserId,
                                enableVideo = isVideo,
                                hasMicPermission = hasMicPermission,
                                hasCameraPermission = hasCameraPermission,
                                aiNoiseCancellation = prefs.aiNoiseCancellation,
                                autoGainControl = prefs.autoGainControl,
                                opusCodec = prefs.opusCodecEnabled,
                                spatialAudio = prefs.spatialAudio,
                                lowData = prefs.lowDataMode
                            )
                            CallNotificationService.startOngoingCall(
                                context = appContext,
                                roomCode = room.roomCode,
                                roomName = room.roomName,
                                transportLabel = "E2EE 4-Person Mesh"
                            )
                            rtcEngine.syncMeshPeers(room.participantUids)
                        }
                    }
                } else if (lkStatus !is LiveKitConfigStatus.Ready && !rtcEngine.state.value.isInitialized) {
                    rtcEngine.startSession(
                        localUserId = currentUserId,
                        enableVideo = isVideo,
                        hasMicPermission = hasMicPermission,
                        hasCameraPermission = hasCameraPermission,
                        aiNoiseCancellation = prefs.aiNoiseCancellation,
                        autoGainControl = prefs.autoGainControl,
                        opusCodec = prefs.opusCodecEnabled,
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
                    CallNotificationService.startOngoingCall(
                        context = appContext,
                        roomCode = room.roomCode,
                        roomName = room.roomName,
                        transportLabel = "E2EE 4-Person Mesh"
                    )
                } else {
                    _activeCallState.update { it.copy(room = room) }
                }

                syncParticipantObservers(roomCode, room.participantUids)
                val remoteMeshPeers = room.participantUids.filter { it != currentUserId }.toSet()
                if (!liveKitCallingService.state.value.isActive) {
                    if (rtcEngine.state.value.isInitialized) {
                        val joinedMeshPeers = remoteMeshPeers - meshSoundRemotePeers
                        val leftMeshPeers = meshSoundRemotePeers - remoteMeshPeers
                        if (joinedMeshPeers.isNotEmpty()) {
                            meshCallHadRemotePeer = true
                            if (preferences.value.callJoinLeaveSoundsEnabled) {
                                CallEventSoundPlayer.playJoinTuk()
                            }
                        } else if (leftMeshPeers.isNotEmpty() && preferences.value.callJoinLeaveSoundsEnabled) {
                            CallEventSoundPlayer.playLeaveKhat()
                        }
                    }
                    meshSoundRemotePeers = remoteMeshPeers
                    rtcEngine.syncMeshPeers(room.participantUids)
                }
            }
        }

        signalObserverJob?.cancel()
        signalObserverJob = viewModelScope.launch {
            repository.observeIncomingSignals(roomCode, currentUserId).collect { signals ->
                if (liveKitCallingService.state.value.isActive) return@collect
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
                        val latestUids = _activeCallState.value.room?.participantUids
                            ?.takeIf { it.isNotEmpty() }
                            ?: participantMap.keys.toList()
                        val ordered = latestUids.mapNotNull { participantMap[it] }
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
        if (liveKitCallingService.state.value.isActive) {
            liveKitCallingService.setMicrophoneMuted(next)
        } else {
            rtcEngine.updateAudioMuted(next)
        }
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
        if (liveKitCallingService.state.value.isActive) {
            liveKitCallingService.setVideoEnabled(next)
        } else {
            rtcEngine.updateVideoEnabled(next)
        }
        _activeCallState.update { it.copy(localVideoEnabled = next) }
        activeRoomCode?.let { code ->
            viewModelScope.launch { syncLocalParticipantDoc(code) }
        }
    }

    fun toggleSpeakerphone() {
        if (liveKitCallingService.state.value.isActive) {
            liveKitCallingService.toggleAudioRoute()
        } else {
            rtcEngine.toggleAudioRoute()
        }
    }

    fun switchCamera() {
        if (liveKitCallingService.state.value.isActive) {
            liveKitCallingService.switchCamera()
        } else {
            rtcEngine.switchCamera()
        }
    }

    private suspend fun syncLocalParticipantDoc(roomCode: String) {
        val call = _activeCallState.value
        val room = call.room
        val slot = room?.participantUids?.indexOf(currentUserId)?.coerceIn(0, 3) ?: 0
        val prefs = preferences.value
        val engineQuality = if (liveKitCallingService.state.value.isActive) {
            liveKitCallingService.state.value.currentNetworkQuality
        } else {
            rtcEngine.state.value.currentNetworkQuality
        }
        val quality = if (prefs.lowDataMode) NetworkQuality.LOW_DATA else engineQuality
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
        meshSoundRemotePeers = emptySet()
        meshCallHadRemotePeer = false
        liveKitConnectJob?.cancel()
        liveKitConnectJob = null
        roomObserverJob?.cancel()
        roomObserverJob = null
        signalObserverJob?.cancel()
        signalObserverJob = null
        participantObserverJobs.values.forEach { it.cancel() }
        participantObserverJobs.clear()
        participantMap.clear()
        liveKitCallingService.disconnect()
        rtcEngine.release()
        CallNotificationService.stopService(appContext)
        _activeCallState.value = ActiveCallUiState()
    }

    fun leaveActiveCall() {
        val code = activeRoomCode
        val inviteIdsToCancel = activeOutgoingInviteIds.toList()
        activeOutgoingInviteIds.clear()
        cleanupLocalCallSession()

        viewModelScope.launch {
            inviteIdsToCancel.forEach { inviteId ->
                runCatching {
                    repository.respondToInvite(inviteId, InviteStatus.CANCELLED)
                }
            }
            if (code != null) {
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
        liveKitCallingService.release()
        rtcEngine.release()
    }

    private companion object {
        const val TAG = "QuadCallVM"
    }
}
