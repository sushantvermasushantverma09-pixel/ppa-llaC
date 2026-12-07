package com.example.rtc

import android.content.Context
import android.media.AudioManager
import android.util.Log
import com.example.data.model.NetworkQuality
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
    val aiNoiseCancellation: Boolean = true,
    val autoGainControl: Boolean = true,
    val opusBitrateBps: Int = 64_000,
    val opusDtxEnabled: Boolean = true,
    val rnnoiseTelemetry: RnnoiseTelemetry = RnnoiseTelemetry(),
    val lastError: String? = null
)

class LiveKitCallingService(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val rnnoiseProcessor = RnnoiseAudioProcessor()

    private var room: Room? = null
    private var eventsJob: Job? = null
    private var telemetryJob: Job? = null
    private var activeRoomCode: String? = null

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
            val targetOpusBitrate = if (lowData) 32_000 else 64_000
            _state.update {
                it.copy(
                    configStatus = status,
                    isActive = true,
                    isConnecting = true,
                    isConnected = false,
                    currentNetworkQuality = if (lowData) NetworkQuality.LOW_DATA else NetworkQuality.GOOD,
                    speakerphoneOn = true,
                    aiNoiseCancellation = aiNoiseCancellation,
                    autoGainControl = autoGainControl,
                    opusBitrateBps = targetOpusBitrate,
                    opusDtxEnabled = true,
                    lastError = null
                )
            }

            configureAudioRouting(speakerOn = true)

            val audioHandler = AudioSwitchHandler(appContext).apply {
                audioMode = AudioManager.MODE_IN_COMMUNICATION
            }

            // WebRTC + SFU + Opus (32-64 kbps) + DTX + AGC + Echo/Noise Suppression
            val audioCaptureDefaults = LocalAudioTrackOptions(
                noiseSuppression = aiNoiseCancellation,
                echoCancellation = true,
                autoGainControl = autoGainControl,
                highPassFilter = true,
                typingNoiseDetection = aiNoiseCancellation
            )
            val audioPublishDefaults = AudioTrackPublishDefaults(
                audioBitrate = targetOpusBitrate,
                dtx = true
            )
            val roomOptions = RoomOptions(
                adaptiveStream = true,
                dynacast = true,
                audioTrackCaptureDefaults = audioCaptureDefaults,
                audioTrackPublishDefaults = audioPublishDefaults
            )
            val overrides = LiveKitOverrides(
                audioOptions = AudioOptions(
                    audioHandler = audioHandler,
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
            _state.update {
                it.copy(
                    isConnecting = false,
                    isConnected = true,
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
        configureAudioRouting(enabled)
        _state.update { it.copy(speakerphoneOn = enabled) }
    }

    fun updateLowData(lowData: Boolean) {
        _state.update {
            it.copy(
                currentNetworkQuality = if (lowData) NetworkQuality.LOW_DATA else NetworkQuality.GOOD,
                opusBitrateBps = if (lowData) 32_000 else 64_000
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
                        typingNoiseDetection = aiNoiseCancellation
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
        runCatching {
            audioManager.mode = AudioManager.MODE_NORMAL
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
        }
        rnnoiseProcessor.release()
        _state.update {
            LiveKitCallingState(
                configStatus = LiveKitConfig.fromBuildConfig(),
                aiNoiseCancellation = rnnoiseProcessor.isEnabled(),
                rnnoiseTelemetry = rnnoiseProcessor.telemetry.value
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
            is RoomEvent.TrackSubscribed,
            is RoomEvent.TrackUnsubscribed,
            is RoomEvent.TrackPublished,
            is RoomEvent.TrackUnpublished,
            is RoomEvent.ParticipantConnected,
            is RoomEvent.ParticipantDisconnected -> {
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
            is RoomEvent.Disconnected -> {
                _state.update {
                    it.copy(
                        isConnecting = false,
                        isConnected = false,
                        localVideoTrack = null,
                        remoteVideoTracks = emptyMap(),
                        connectedPeerUids = emptySet()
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

        activeRoom.remoteParticipants.values.forEach { participant ->
            val uid = participant.identity?.value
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
                connectedPeerUids = peerIds
            )
        }
    }

    private fun configureAudioRouting(speakerOn: Boolean) {
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = speakerOn
        }
    }

    private companion object {
        const val TAG = "LiveKitCallingService"
    }
}
