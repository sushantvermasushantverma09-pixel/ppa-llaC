package com.example.rtc

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaRecorder
import android.util.Log
import com.example.data.model.NetworkQuality
import com.twilio.audioswitch.AudioDevice
import io.livekit.android.AudioOptions
import io.livekit.android.AudioType
import io.livekit.android.ConnectOptions
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.RoomOptions
import io.livekit.android.audio.AudioProcessorOptions
import io.livekit.android.audio.AudioSwitchHandler
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.renderer.SurfaceViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.participant.AudioTrackPublishDefaults
import io.livekit.android.room.participant.ConnectionQuality
import io.livekit.android.room.track.LocalAudioTrack
import io.livekit.android.room.track.LocalAudioTrackOptions
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LiveKitCallingState(
    val configStatus: LiveKitConfigStatus = LiveKitConfig.fromBuildConfig(),
    val isActive: Boolean = false,
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val localVideoTrack: VideoTrack? = null,
    val remoteVideoTracks: Map<String, VideoTrack> = emptyMap(),
    val connectedPeerUids: Set<String> = emptySet(),
    val currentNetworkQuality: NetworkQuality = NetworkQuality.GOOD,
    val speakerphoneOn: Boolean = true,
    val earbudsConnected: Boolean = false,
    val activeAudioRouteLabel: String = "Speaker",
    val aiNoiseCancellation: Boolean = true,
    val rnnoiseProcessorActive: Boolean = true,
    val autoGainControl: Boolean = true,
    val localMicTrackPublished: Boolean = false,
    val opusCodecEnabled: Boolean = true,
    val opusBitrateBps: Int = 64_000,
    val opusDtxEnabled: Boolean = true,
    val rnnoiseTelemetry: RnnoiseTelemetry = RnnoiseTelemetry(),
    val callStatusText: String = "Calling...",
    val participantNames: List<String> = listOf("You"),
    val speakingParticipantUids: Set<String> = emptySet(),
    val lastError: String? = null
)

class LiveKitCallingService(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val rnnoiseProcessor = RnnoiseAudioProcessor()
    private val audioSwitchHandler = AudioSwitchHandler(appContext).apply {
        manageAudioFocus = true
        audioMode = AudioManager.MODE_IN_COMMUNICATION
        focusMode = AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
        audioAttributeUsageType = AudioAttributes.USAGE_VOICE_COMMUNICATION
        audioAttributeContentType = AudioAttributes.CONTENT_TYPE_SPEECH
        preferredDeviceList = listOf(
            AudioDevice.BluetoothHeadset::class.java,
            AudioDevice.WiredHeadset::class.java,
            AudioDevice.Speakerphone::class.java,
            AudioDevice.Earpiece::class.java
        )
    }

    private val audioDeviceChangeListener: (List<AudioDevice>, AudioDevice?) -> Unit =
        { devices, selected ->
            updateRouteStateFromAudioSwitch(devices, selected)
        }

    private var room: Room? = null
    private var eventsJob: Job? = null
    private var telemetryJob: Job? = null
    private var micPublishJob: Job? = null
    private var activeRoomCode: String? = null
    private var hadRemoteParticipant: Boolean = false
    private var currentOpusEnabled: Boolean = true
    private var currentLowData: Boolean = false
    private var audioSwitchStarted: Boolean = false
    private var pendingHasMicPermission: Boolean = false
    private var pendingShouldEnableVideo: Boolean = false
    private var pendingIsMuted: Boolean = false
    private var currentNoiseCancel: Boolean = true
    private var currentAgcEnabled: Boolean = true
    private var joinLeaveSoundsEnabled: Boolean = true
    private val soundNotifiedRemoteUids = mutableSetOf<String>()

    private val _state = MutableStateFlow(LiveKitCallingState())
    val state: StateFlow<LiveKitCallingState> = _state.asStateFlow()

    init {
        startTelemetryCollection()
    }

    private fun startAudioSwitchCleanly() {
        runCatching {
            if (audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            }
            if (!audioSwitchStarted) {
                audioSwitchHandler.registerAudioDeviceChangeListener(audioDeviceChangeListener)
                audioSwitchHandler.start()
                audioSwitchStarted = true
            }
            // Select headset/earbuds automatically if present, otherwise default to speakerphone
            val devices = audioSwitchHandler.availableAudioDevices
            val preferred = devices.firstOrNull { it is AudioDevice.BluetoothHeadset }
                ?: devices.firstOrNull { it is AudioDevice.WiredHeadset }
                ?: devices.firstOrNull { it is AudioDevice.Speakerphone }
            if (preferred != null && audioSwitchHandler.selectedAudioDevice != preferred) {
                audioSwitchHandler.selectDevice(preferred)
            }
            updateRouteStateFromAudioSwitch(devices, audioSwitchHandler.selectedAudioDevice ?: preferred)
        }.onFailure { err ->
            Log.w(TAG, "AudioSwitchHandler start issue: ${err.message}")
        }
    }

    private fun stopAudioSwitchCleanly() {
        runCatching {
            if (audioSwitchStarted) {
                audioSwitchHandler.unregisterAudioDeviceChangeListener(audioDeviceChangeListener)
                audioSwitchHandler.stop()
                audioSwitchStarted = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        }.onFailure { err ->
            Log.w(TAG, "AudioSwitchHandler stop issue: ${err.message}")
        }
    }

    private fun updateRouteStateFromAudioSwitch(
        devices: List<AudioDevice>,
        selected: AudioDevice?
    ) {
        val hasEarbuds = devices.any {
            it is AudioDevice.BluetoothHeadset || it is AudioDevice.WiredHeadset
        }
        val activeDevice = selected ?: devices.firstOrNull {
            it is AudioDevice.BluetoothHeadset || it is AudioDevice.WiredHeadset || it is AudioDevice.Speakerphone
        }
        val speakerOn = activeDevice is AudioDevice.Speakerphone
        val label = when (activeDevice) {
            is AudioDevice.BluetoothHeadset -> activeDevice.name.takeIf { it.isNotBlank() }?.take(18) ?: "Earbuds"
            is AudioDevice.WiredHeadset -> "Headset"
            is AudioDevice.Earpiece -> "Phone"
            is AudioDevice.Speakerphone -> "Speaker"
            else -> if (hasEarbuds) "Earbuds" else "Speaker"
        }
        _state.update {
            it.copy(
                speakerphoneOn = speakerOn,
                earbudsConnected = hasEarbuds,
                activeAudioRouteLabel = label
            )
        }
    }

    private fun startTelemetryCollection() {
        telemetryJob?.cancel()
        telemetryJob = scope.launch {
            rnnoiseProcessor.telemetry.collectLatest { telemetry ->
                _state.update {
                    it.copy(
                        aiNoiseCancellation = telemetry.enabled,
                        rnnoiseProcessorActive = telemetry.enabled && currentNoiseCancel,
                        rnnoiseTelemetry = telemetry
                    )
                }
            }
        }
    }

    fun refreshConfigStatus(): LiveKitConfigStatus {
        val status = LiveKitConfig.fromBuildConfig()
        _state.update { it.copy(configStatus = status) }
        return status
    }

    fun setJoinLeaveSoundsEnabled(enabled: Boolean) {
        joinLeaveSoundsEnabled = enabled
    }

    suspend fun connectToRoom(
        roomCode: String,
        localUserId: String,
        displayName: String,
        enableVideo: Boolean,
        hasMicPermission: Boolean,
        hasCameraPermission: Boolean,
        aiNoiseCancellation: Boolean,
        autoGainControl: Boolean,
        opusCodec: Boolean = true,
        lowData: Boolean,
        joinLeaveSoundsEnabled: Boolean = true
    ): Result<Unit> {
        val status = refreshConfigStatus()
        val config = (status as? LiveKitConfigStatus.Ready)?.config
        if (config == null) {
            val message = when (status) {
                is LiveKitConfigStatus.MissingOrPlaceholder -> status.reason
                is LiveKitConfigStatus.InvalidUrl -> status.reason
                is LiveKitConfigStatus.Ready -> ""
            }
            Log.w(TAG, "LiveKit not initialized: $message")
            return Result.failure(IllegalStateException(message))
        }

        // Ensure any ringing MediaPlayer and ringtone AudioFocus are completely released BEFORE LiveKit touches audio.
        RingtoneController.stopAllActiveRinging()

        if (activeRoomCode == roomCode && room != null && _state.value.isConnected) {
            refreshMediaPermissionsAndAudioRoute(
                hasMicPermission = hasMicPermission,
                hasCameraPermission = hasCameraPermission,
                shouldEnableVideo = enableVideo && hasCameraPermission,
                isMuted = pendingIsMuted
            )
            return Result.success(Unit)
        }

        disconnect()
        activeRoomCode = roomCode

        return try {
            this.joinLeaveSoundsEnabled = joinLeaveSoundsEnabled
            soundNotifiedRemoteUids.clear()
            currentNoiseCancel = aiNoiseCancellation
            currentAgcEnabled = autoGainControl
            pendingHasMicPermission = hasMicPermission
            pendingShouldEnableVideo = enableVideo && hasCameraPermission
            pendingIsMuted = false

            rnnoiseProcessor.setEnabled(aiNoiseCancellation)
            rnnoiseProcessor.setBalancedPreGain(if (autoGainControl) 0.78f else 0.90f)
            currentOpusEnabled = opusCodec
            currentLowData = lowData
            hadRemoteParticipant = false
            val opusProfile = resolveOpusProfile(opusCodec, lowData)

            startAudioSwitchCleanly()
            val devices = audioSwitchHandler.availableAudioDevices
            val selectedDevice = audioSwitchHandler.selectedAudioDevice
            updateRouteStateFromAudioSwitch(devices, selectedDevice)

            _state.update {
                it.copy(
                    configStatus = status,
                    isActive = true,
                    isConnecting = true,
                    isConnected = false,
                    currentNetworkQuality = if (lowData) NetworkQuality.LOW_DATA else NetworkQuality.GOOD,
                    aiNoiseCancellation = aiNoiseCancellation,
                    rnnoiseProcessorActive = aiNoiseCancellation && rnnoiseProcessor.isEnabled(),
                    autoGainControl = autoGainControl,
                    localMicTrackPublished = false,
                    opusCodecEnabled = opusProfile.enabled,
                    opusBitrateBps = opusProfile.bitrateBps,
                    opusDtxEnabled = opusProfile.dtx,
                    callStatusText = "Calling...",
                    participantNames = listOf("You"),
                    lastError = null
                )
            }

            val audioCaptureDefaults = LocalAudioTrackOptions(
                noiseSuppression = aiNoiseCancellation,
                echoCancellation = true,
                autoGainControl = autoGainControl,
                highPassFilter = true,
                typingNoiseDetection = true
            )
            val roomOptions = RoomOptions(
                adaptiveStream = true,
                dynacast = true,
                audioTrackCaptureDefaults = audioCaptureDefaults,
                audioTrackPublishDefaults = AudioTrackPublishDefaults(
                    audioBitrate = opusProfile.bitrateBps,
                    dtx = opusProfile.dtx
                )
            )
            val overrides = LiveKitOverrides(
                audioOptions = AudioOptions(
                    audioOutputType = AudioType.CallAudioType(),
                    audioHandler = audioSwitchHandler,
                    javaAudioDeviceModuleCustomizer = { builder ->
                        builder.setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                        builder.setUseHardwareAcousticEchoCanceler(true)
                        builder.setUseHardwareNoiseSuppressor(aiNoiseCancellation)
                    },
                    audioProcessorOptions = AudioProcessorOptions(
                        capturePostProcessor = rnnoiseProcessor,
                        capturePostBypass = !aiNoiseCancellation
                    )
                )
            )
            val lkRoom = LiveKit.create(appContext, roomOptions, overrides = overrides)
            lkRoom.audioProcessingController.setBypassForCapturePostProcessing(!aiNoiseCancellation)
            room = lkRoom

            eventsJob?.cancel()
            eventsJob = scope.launch {
                lkRoom.events.collect { event ->
                    handleRoomEvent(event)
                }
            }

            val token = LiveKitAccessTokenGenerator.createRoomToken(
                config = config,
                roomCode = roomCode,
                participantUid = localUserId,
                participantName = displayName
            )

            // Defer microphone/camera publishing strictly until RoomEvent.Connected arrives.
            val connectOptions = ConnectOptions(
                autoSubscribe = true,
                audio = false,
                video = false
            )

            lkRoom.connect(
                url = config.url,
                token = token,
                options = connectOptions
            )

            val remoteCount = lkRoom.remoteParticipants.size.coerceAtMost(3)
            if (remoteCount > 0) hadRemoteParticipant = true
            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = true,
                    callStatusText = if (remoteCount == 0) "Ringing..." else "Connected (${remoteCount + 1}/4)",
                    lastError = null
                )
            }
            Log.i(TAG, "LiveKit room connected cleanly on host=${config.hostLabel}")
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w(TAG, "LiveKit connection failed: ${t.javaClass.simpleName}")
            disconnect()
            _state.update { it.copy(lastError = t.localizedMessage ?: "LiveKit connection failed") }
            Result.failure(t)
        }
    }

    private fun scheduleMicPublishAfterConnected(activeRoom: Room) {
        micPublishJob?.cancel()
        micPublishJob = scope.launch {
            if (audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            }
            startAudioSwitchCleanly()

            if (pendingHasMicPermission && !pendingIsMuted) {
                runCatching {
                    activeRoom.localParticipant.setMicrophoneEnabled(true)
                }
                // Retry check if the local microphone track has not finished publishing yet
                for (attempt in 1..3) {
                    delay(450L)
                    if (room !== activeRoom || !_state.value.isConnected || pendingIsMuted) break
                    val publishedTrack = activeRoom.localParticipant
                        .getTrackPublication(Track.Source.MICROPHONE)
                        ?.track as? LocalAudioTrack
                    if (publishedTrack != null) {
                        publishedTrack.enabled = true
                        break
                    }
                    Log.w(TAG, "Local mic track not published yet (attempt $attempt); retrying...")
                    runCatching {
                        if (attempt < 2) {
                            activeRoom.localParticipant.setMicrophoneEnabled(true)
                        } else {
                            val fallbackTrack = activeRoom.localParticipant.createAudioTrack(
                                options = LocalAudioTrackOptions(
                                    noiseSuppression = currentNoiseCancel,
                                    echoCancellation = true,
                                    autoGainControl = currentAgcEnabled,
                                    highPassFilter = true,
                                    typingNoiseDetection = true
                                )
                            )
                            fallbackTrack.enabled = true
                            activeRoom.localParticipant.publishAudioTrack(fallbackTrack)
                        }
                    }
                }
            }

            if (pendingShouldEnableVideo && room === activeRoom && _state.value.isConnected) {
                runCatching { activeRoom.localParticipant.setCameraEnabled(true) }
            }
            syncTracksFromRoom(activeRoom)
        }
    }

    fun initVideoRenderer(renderer: SurfaceViewRenderer) {
        val activeRoom = room ?: return
        runCatching { activeRoom.initVideoRenderer(renderer) }
    }

    fun setMicrophoneMuted(muted: Boolean) {
        pendingIsMuted = muted
        val activeRoom = room ?: return
        scope.launch {
            runCatching { activeRoom.localParticipant.setMicrophoneEnabled(!muted) }
            syncTracksFromRoom(activeRoom)
        }
    }

    fun setVideoEnabled(enabled: Boolean) {
        pendingShouldEnableVideo = enabled
        val activeRoom = room ?: return
        scope.launch {
            runCatching {
                activeRoom.localParticipant.setCameraEnabled(enabled)
                syncTracksFromRoom(activeRoom)
            }
        }
    }

    fun refreshMediaPermissionsAndAudioRoute(
        hasMicPermission: Boolean,
        hasCameraPermission: Boolean,
        shouldEnableVideo: Boolean,
        isMuted: Boolean
    ) {
        pendingHasMicPermission = hasMicPermission
        pendingShouldEnableVideo = shouldEnableVideo && hasCameraPermission
        pendingIsMuted = isMuted
        startAudioSwitchCleanly()
        val activeRoom = room ?: return
        if (_state.value.isConnected) {
            scheduleMicPublishAfterConnected(activeRoom)
        }
    }

    fun switchCamera() {
        val activeRoom = room ?: return
        val localTrack = activeRoom.localParticipant
            .getTrackPublication(Track.Source.CAMERA)
            ?.track as? LocalVideoTrack
        runCatching { localTrack?.switchCamera() }
    }

    fun setSpeakerphone(enabled: Boolean) {
        val devices = audioSwitchHandler.availableAudioDevices
        val target = if (enabled) {
            devices.firstOrNull { it is AudioDevice.Speakerphone }
        } else {
            devices.firstOrNull { it is AudioDevice.BluetoothHeadset }
                ?: devices.firstOrNull { it is AudioDevice.WiredHeadset }
                ?: devices.firstOrNull { it is AudioDevice.Earpiece }
        }
        if (target != null) {
            audioSwitchHandler.selectDevice(target)
        }
        updateRouteStateFromAudioSwitch(devices, audioSwitchHandler.selectedAudioDevice ?: target)
    }

    fun toggleAudioRoute() {
        setSpeakerphone(!_state.value.speakerphoneOn)
    }

    fun updateLowData(lowData: Boolean) {
        currentLowData = lowData
        val opusProfile = resolveOpusProfile(currentOpusEnabled, lowData)
        _state.update {
            it.copy(
                currentNetworkQuality = if (lowData) NetworkQuality.LOW_DATA else NetworkQuality.GOOD,
                opusCodecEnabled = opusProfile.enabled,
                opusBitrateBps = opusProfile.bitrateBps,
                opusDtxEnabled = opusProfile.dtx
            )
        }
    }

    fun updateOpusCodec(opusEnabled: Boolean, lowData: Boolean) {
        currentOpusEnabled = opusEnabled
        currentLowData = lowData
        val opusProfile = resolveOpusProfile(opusEnabled, lowData)
        _state.update {
            it.copy(
                opusCodecEnabled = opusProfile.enabled,
                opusBitrateBps = opusProfile.bitrateBps,
                opusDtxEnabled = opusProfile.dtx
            )
        }
    }

    fun updateAudioProcessing(
        aiNoiseCancellation: Boolean,
        autoGainControl: Boolean,
        currentlyMuted: Boolean,
        hasMicPermission: Boolean
    ) {
        currentNoiseCancel = aiNoiseCancellation
        currentAgcEnabled = autoGainControl
        pendingIsMuted = currentlyMuted
        pendingHasMicPermission = hasMicPermission
        rnnoiseProcessor.setEnabled(aiNoiseCancellation)
        rnnoiseProcessor.setBalancedPreGain(if (autoGainControl) 0.78f else 0.90f)
        _state.update {
            it.copy(
                aiNoiseCancellation = aiNoiseCancellation,
                rnnoiseProcessorActive = aiNoiseCancellation && rnnoiseProcessor.isEnabled(),
                autoGainControl = autoGainControl
            )
        }
        val activeRoom = room ?: return
        activeRoom.audioProcessingController.setBypassForCapturePostProcessing(!aiNoiseCancellation)
        if (!hasMicPermission) return
        scope.launch {
            runCatching {
                val lp = activeRoom.localParticipant
                val existingTrack = lp.getTrackPublication(Track.Source.MICROPHONE)?.track
                if (existingTrack != null) {
                    lp.unpublishTrack(existingTrack)
                }
                val newAudioTrack = lp.createAudioTrack(
                    options = LocalAudioTrackOptions(
                        noiseSuppression = aiNoiseCancellation,
                        echoCancellation = true,
                        autoGainControl = autoGainControl,
                        highPassFilter = true,
                        typingNoiseDetection = true
                    )
                )
                newAudioTrack.enabled = !currentlyMuted
                lp.publishAudioTrack(newAudioTrack)
                syncTracksFromRoom(activeRoom)
            }.onFailure { err ->
                Log.w(TAG, "Audio processing update skipped: ${err.javaClass.simpleName}")
            }
        }
    }

    fun disconnect() {
        micPublishJob?.cancel()
        micPublishJob = null
        eventsJob?.cancel()
        eventsJob = null
        activeRoomCode = null
        val activeRoom = room
        room = null
        if (activeRoom != null) {
            runCatching { activeRoom.disconnect() }
            runCatching { activeRoom.release() }
        }
        hadRemoteParticipant = false
        soundNotifiedRemoteUids.clear()
        stopAudioSwitchCleanly()
        rnnoiseProcessor.release()
        val opusProfile = resolveOpusProfile(currentOpusEnabled, currentLowData)
        _state.update {
            LiveKitCallingState(
                configStatus = LiveKitConfig.fromBuildConfig(),
                aiNoiseCancellation = rnnoiseProcessor.isEnabled(),
                rnnoiseProcessorActive = false,
                autoGainControl = currentAgcEnabled,
                localMicTrackPublished = false,
                opusCodecEnabled = opusProfile.enabled,
                opusBitrateBps = opusProfile.bitrateBps,
                opusDtxEnabled = opusProfile.dtx,
                rnnoiseTelemetry = rnnoiseProcessor.telemetry.value,
                callStatusText = "Call Ended",
                participantNames = listOf("You")
            )
        }
    }

    fun release() {
        telemetryJob?.cancel()
        telemetryJob = null
        disconnect()
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        startTelemetryCollection()
    }

    private fun handleRoomEvent(event: RoomEvent) {
        val activeRoom = room ?: return
        when (event) {
            is RoomEvent.Connected -> {
                val remoteCount = activeRoom.remoteParticipants.size.coerceAtMost(3)
                var playedInitialJoin = false
                activeRoom.remoteParticipants.values.forEach { participant ->
                    val uid = participant.identity?.value ?: participant.sid.value
                    if (soundNotifiedRemoteUids.add(uid)) {
                        playedInitialJoin = true
                    }
                }
                if (remoteCount > 0) {
                    hadRemoteParticipant = true
                    if (playedInitialJoin && joinLeaveSoundsEnabled) {
                        CallEventSoundPlayer.playJoinTuk()
                    }
                }
                _state.update {
                    it.copy(
                        isConnecting = false,
                        isConnected = true,
                        callStatusText = if (remoteCount == 0) "Ringing..." else "Connected (${remoteCount + 1}/4)"
                    )
                }
                scheduleMicPublishAfterConnected(activeRoom)
            }
            is RoomEvent.ParticipantConnected -> {
                val uid = event.participant.identity?.value ?: event.participant.sid.value
                val isNewJoin = soundNotifiedRemoteUids.add(uid)
                if (activeRoom.remoteParticipants.size <= 3) {
                    hadRemoteParticipant = true
                    val remoteCount = activeRoom.remoteParticipants.size
                    _state.update {
                        it.copy(callStatusText = "Connected (${remoteCount + 1}/4)")
                    }
                    if (isNewJoin && joinLeaveSoundsEnabled) {
                        CallEventSoundPlayer.playJoinTuk()
                    }
                    syncTracksFromRoom(activeRoom)
                }
            }
            is RoomEvent.ParticipantDisconnected -> {
                val uid = event.participant.identity?.value ?: event.participant.sid.value
                val wasTracked = soundNotifiedRemoteUids.remove(uid)
                if (wasTracked && joinLeaveSoundsEnabled) {
                    CallEventSoundPlayer.playLeaveKhat()
                }
                syncTracksFromRoom(activeRoom)
                val remaining = activeRoom.remoteParticipants.size.coerceAtMost(3)
                _state.update {
                    it.copy(
                        callStatusText = when {
                            remaining > 0 -> "Connected (${remaining + 1}/4)"
                            hadRemoteParticipant -> "Call Ended"
                            else -> "Ringing..."
                        }
                    )
                }
            }
            is RoomEvent.TrackSubscribed,
            is RoomEvent.TrackUnsubscribed,
            is RoomEvent.TrackPublished,
            is RoomEvent.TrackUnpublished -> {
                syncTracksFromRoom(activeRoom)
            }
            is RoomEvent.ConnectionQualityChanged -> {
                if (event.participant == activeRoom.localParticipant) {
                    val mapped = when (event.quality) {
                        ConnectionQuality.EXCELLENT -> NetworkQuality.EXCELLENT
                        ConnectionQuality.GOOD -> NetworkQuality.GOOD
                        ConnectionQuality.POOR,
                        ConnectionQuality.LOST,
                        ConnectionQuality.UNKNOWN -> NetworkQuality.LOW_DATA
                    }
                    _state.update { it.copy(currentNetworkQuality = mapped) }
                }
            }
            is RoomEvent.ActiveSpeakersChanged -> {
                val speakerIds = event.speakers.mapNotNull { it.identity?.value }.toSet()
                _state.update { it.copy(speakingParticipantUids = speakerIds) }
            }
            is RoomEvent.Disconnected -> {
                _state.update {
                    it.copy(
                        isConnecting = false,
                        isConnected = false,
                        localVideoTrack = null,
                        localMicTrackPublished = false,
                        remoteVideoTracks = emptyMap(),
                        connectedPeerUids = emptySet(),
                        speakingParticipantUids = emptySet(),
                        callStatusText = "Call Ended",
                        participantNames = listOf("You")
                    )
                }
            }
            else -> Unit
        }
    }

    private fun syncTracksFromRoom(activeRoom: Room) {
        val localTrack = activeRoom.localParticipant
            .getTrackPublication(Track.Source.CAMERA)
            ?.track as? VideoTrack
        val localAudioPublished = activeRoom.localParticipant
            .getTrackPublication(Track.Source.MICROPHONE)
            ?.track != null

        val remotes = mutableMapOf<String, VideoTrack>()
        val peerIds = mutableSetOf<String>()
        val names = mutableListOf("You")

        activeRoom.remoteParticipants.values.take(3).forEach { participant ->
            val uid = participant.identity?.value
            val display = participant.name?.takeIf { it.isNotBlank() } ?: uid ?: "Caller"
            names.add(display)
            if (!uid.isNullOrBlank()) {
                peerIds.add(uid)
                val remoteTrack = participant
                    .getTrackPublication(Track.Source.CAMERA)
                    ?.track as? VideoTrack
                if (remoteTrack != null) {
                    remotes[uid] = remoteTrack
                }
            }
        }

        _state.update {
            it.copy(
                localVideoTrack = localTrack,
                localMicTrackPublished = localAudioPublished,
                rnnoiseProcessorActive = currentNoiseCancel && rnnoiseProcessor.isEnabled(),
                remoteVideoTracks = remotes,
                connectedPeerUids = peerIds,
                participantNames = names
            )
        }
    }

    private companion object {
        const val TAG = "LiveKitCallingService"
    }
}
