package com.example.rtc

import android.content.Context
import android.media.AudioManager
import android.util.Log
import com.example.data.model.NetworkQuality
import com.twilio.audioswitch.AudioDevice
import io.livekit.android.AudioOptions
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
import io.livekit.android.room.track.LocalAudioTrackOptions
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
    val autoGainControl: Boolean = true,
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
    private val audioRouter = CallAudioRouter(appContext)

    private var room: Room? = null
    private var audioHandler: AudioSwitchHandler? = null
    private var audioDeviceChangeListener: ((List<AudioDevice>, AudioDevice?) -> Unit)? = null
    private var eventsJob: Job? = null
    private var telemetryJob: Job? = null
    private var activeRoomCode: String? = null
    private var hadRemoteParticipant: Boolean = false
    private var currentOpusEnabled: Boolean = true
    private var currentLowData: Boolean = false

    private val _state = MutableStateFlow(LiveKitCallingState())
    val state: StateFlow<LiveKitCallingState> = _state.asStateFlow()

    init {
        startTelemetryCollection()
    }

    private fun startTelemetryCollection() {
        telemetryJob?.cancel()
        telemetryJob = scope.launch {
            rnnoiseProcessor.telemetry.collectLatest { telemetry ->
                _state.update {
                    it.copy(
                        aiNoiseCancellation = telemetry.enabled,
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
        lowData: Boolean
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

        if (activeRoomCode == roomCode && room != null && _state.value.isConnected) {
            return Result.success(Unit)
        }

        disconnect()
        activeRoomCode = roomCode

        return try {
            rnnoiseProcessor.setEnabled(aiNoiseCancellation)
            currentOpusEnabled = opusCodec
            currentLowData = lowData
            hadRemoteParticipant = false
            val opusProfile = resolveOpusProfile(opusCodec, lowData)
            audioRouter.start { routeState, _ ->
                _state.update {
                    it.copy(
                        speakerphoneOn = routeState.speakerphoneOn,
                        earbudsConnected = routeState.earbudsConnected,
                        activeAudioRouteLabel = routeState.activeLabel
                    )
                }
                syncAudioSwitchSelection(routeState)
            }
            val initialRoute = audioRouter.routeState.value
            _state.update {
                it.copy(
                    configStatus = status,
                    isActive = true,
                    isConnecting = true,
                    isConnected = false,
                    currentNetworkQuality = if (lowData) NetworkQuality.LOW_DATA else NetworkQuality.GOOD,
                    speakerphoneOn = initialRoute.speakerphoneOn,
                    earbudsConnected = initialRoute.earbudsConnected,
                    activeAudioRouteLabel = initialRoute.activeLabel,
                    aiNoiseCancellation = aiNoiseCancellation,
                    autoGainControl = autoGainControl,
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
            val switchHandler = AudioSwitchHandler(appContext).apply {
                audioMode = AudioManager.MODE_IN_COMMUNICATION
                preferredDeviceList = listOf(
                    AudioDevice.BluetoothHeadset::class.java,
                    AudioDevice.WiredHeadset::class.java,
                    AudioDevice.Speakerphone::class.java,
                    AudioDevice.Earpiece::class.java
                )
            }
            val listener: (List<AudioDevice>, AudioDevice?) -> Unit = { devices, selected ->
                val handlerHasEarbuds = devices.any {
                    it is AudioDevice.BluetoothHeadset || it is AudioDevice.WiredHeadset
                }
                if (handlerHasEarbuds != audioRouter.routeState.value.earbudsConnected) {
                    audioRouter.refreshFromHardware()
                }
                syncAudioSwitchSelection(audioRouter.routeState.value, selected)
            }
            audioDeviceChangeListener = listener
            switchHandler.registerAudioDeviceChangeListener(listener)
            audioHandler = switchHandler
            val overrides = LiveKitOverrides(
                audioOptions = AudioOptions(
                    audioHandler = switchHandler,
                    audioProcessorOptions = AudioProcessorOptions(
                        capturePostProcessor = rnnoiseProcessor,
                        capturePostBypass = false
                    )
                )
            )
            val lkRoom = LiveKit.create(appContext, roomOptions, overrides = overrides)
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

            val shouldEnableVideo = enableVideo && hasCameraPermission
            val connectOptions = ConnectOptions(
                autoSubscribe = true,
                audio = hasMicPermission,
                video = shouldEnableVideo
            )

            lkRoom.connect(
                url = config.url,
                token = token,
                options = connectOptions
            )

            if (hasMicPermission) {
                runCatching { lkRoom.localParticipant.setMicrophoneEnabled(true) }
            }
            if (shouldEnableVideo) {
                runCatching { lkRoom.localParticipant.setCameraEnabled(true) }
            }

            syncTracksFromRoom(lkRoom)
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

    fun initVideoRenderer(renderer: SurfaceViewRenderer) {
        val activeRoom = room ?: return
        runCatching { activeRoom.initVideoRenderer(renderer) }
    }

    fun setMicrophoneMuted(muted: Boolean) {
        val activeRoom = room ?: return
        scope.launch {
            runCatching { activeRoom.localParticipant.setMicrophoneEnabled(!muted) }
        }
    }

    fun setVideoEnabled(enabled: Boolean) {
        val activeRoom = room ?: return
        scope.launch {
            runCatching {
                activeRoom.localParticipant.setCameraEnabled(enabled)
                syncTracksFromRoom(activeRoom)
            }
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
        audioRouter.setSpeakerphone(enabled)
        syncAudioSwitchSelection(audioRouter.routeState.value)
    }

    fun toggleAudioRoute() {
        val next = audioRouter.toggleSpeakerphone()
        syncAudioSwitchSelection(next)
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
        rnnoiseProcessor.setEnabled(aiNoiseCancellation)
        _state.update {
            it.copy(
                aiNoiseCancellation = aiNoiseCancellation,
                autoGainControl = autoGainControl
            )
        }
        val activeRoom = room ?: return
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
            }.onFailure { err ->
                Log.w(TAG, "Audio processing update skipped: ${err.javaClass.simpleName}")
            }
        }
    }

    fun disconnect() {
        eventsJob?.cancel()
        eventsJob = null
        activeRoomCode = null
        val activeRoom = room
        room = null
        if (activeRoom != null) {
            runCatching { activeRoom.disconnect() }
            runCatching { activeRoom.release() }
        }
        audioDeviceChangeListener?.let { listener ->
            runCatching { audioHandler?.unregisterAudioDeviceChangeListener(listener) }
        }
        audioDeviceChangeListener = null
        runCatching { audioHandler?.stop() }
        audioHandler = null
        hadRemoteParticipant = false
        audioRouter.stop()
        rnnoiseProcessor.release()
        val opusProfile = resolveOpusProfile(currentOpusEnabled, currentLowData)
        _state.update {
            LiveKitCallingState(
                configStatus = LiveKitConfig.fromBuildConfig(),
                aiNoiseCancellation = rnnoiseProcessor.isEnabled(),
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
                syncTracksFromRoom(activeRoom)
                val remoteCount = activeRoom.remoteParticipants.size.coerceAtMost(3)
                if (remoteCount > 0) hadRemoteParticipant = true
                _state.update {
                    it.copy(
                        isConnecting = false,
                        isConnected = true,
                        callStatusText = if (remoteCount == 0) "Ringing..." else "Connected (${remoteCount + 1}/4)"
                    )
                }
            }
            is RoomEvent.ParticipantConnected -> {
                if (activeRoom.remoteParticipants.size <= 3) {
                    hadRemoteParticipant = true
                    val remoteCount = activeRoom.remoteParticipants.size
                    _state.update {
                        it.copy(callStatusText = "Connected (${remoteCount + 1}/4)")
                    }
                    syncTracksFromRoom(activeRoom)
                }
            }
            is RoomEvent.ParticipantDisconnected -> {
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
                remoteVideoTracks = remotes,
                connectedPeerUids = peerIds,
                participantNames = names
            )
        }
    }

    private fun syncAudioSwitchSelection(
        target: CallAudioRouteState,
        currentSelected: AudioDevice? = audioHandler?.selectedAudioDevice
    ) {
        val handler = audioHandler ?: return
        val available = handler.availableAudioDevices
        if (available.isEmpty()) return

        val desired = when (target.route) {
            CallAudioRoute.EARBUDS -> available.firstOrNull { it is AudioDevice.BluetoothHeadset }
                ?: available.firstOrNull { it is AudioDevice.WiredHeadset }
            CallAudioRoute.SPEAKER -> available.firstOrNull { it is AudioDevice.Speakerphone }
            CallAudioRoute.EARPIECE -> available.firstOrNull { it is AudioDevice.Earpiece }
        }

        if (desired != null && desired != currentSelected) {
            runCatching { handler.selectDevice(desired) }
        }
    }

    private companion object {
        const val TAG = "LiveKitCallingService"
    }
}
