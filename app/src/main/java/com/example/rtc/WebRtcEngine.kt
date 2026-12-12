package com.example.rtc

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.model.NetworkQuality
import com.example.data.model.SignalType
import com.example.data.model.WebRtcSignal
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule

data class RtcEngineState(
    val isInitialized: Boolean = false,
    val localVideoTrack: VideoTrack? = null,
    val remoteVideoTracks: Map<String, VideoTrack> = emptyMap(),
    val connectedPeerUids: Set<String> = emptySet(),
    val currentNetworkQuality: NetworkQuality = NetworkQuality.GOOD,
    val estimatedBitrateKbps: Int = 650,
    val speakerphoneOn: Boolean = true,
    val earbudsConnected: Boolean = false,
    val activeAudioRouteLabel: String = "Speaker",
    val isFrontCamera: Boolean = true,
    val aiNoiseCancellationActive: Boolean = true,
    val autoGainControlActive: Boolean = true,
    val opusCodecActive: Boolean = true,
    val spatialAudioActive: Boolean = true
)

class WebRtcEngine(
    context: Context,
    private val onSignalToSend: (toUid: String, type: SignalType, payload: String, sdpMid: String?, sdpMLineIndex: Int?) -> Unit
) {
    private val appContext = context.applicationContext
    private val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val audioRouter = CallAudioRouter(appContext)

    val eglBase: EglBase = EglBase.create()

    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var localVideoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private val peerConnections = ConcurrentHashMap<String, PeerConnection>()
    private val remoteAudioTracks = ConcurrentHashMap<String, AudioTrack>()
    private val pendingRemoteIce = ConcurrentHashMap<String, MutableList<IceCandidate>>()
    private val processedSignalIds = ConcurrentHashMap.newKeySet<String>()

    private var localUid: String = ""
    private var isAudioMuted: Boolean = false
    private var isVideoEnabled: Boolean = false
    private var lowDataMode: Boolean = false
    private var opusCodecEnabled: Boolean = true

    private val _state = MutableStateFlow(RtcEngineState())
    val state: StateFlow<RtcEngineState> = _state.asStateFlow()

    @Synchronized
    fun startSession(
        localUserId: String,
        enableVideo: Boolean,
        hasMicPermission: Boolean,
        hasCameraPermission: Boolean,
        aiNoiseCancellation: Boolean,
        autoGainControl: Boolean = true,
        opusCodec: Boolean = true,
        spatialAudio: Boolean,
        lowData: Boolean
    ) {
        val existingFactory = peerConnectionFactory
        if (existingFactory != null) {
            opusCodecEnabled = opusCodec
            lowDataMode = lowData
            val updatedQuality = evaluateAdaptiveNetworkQuality(lowData)
            if (hasMicPermission && localAudioTrack == null) {
                setupLocalAudio(existingFactory, aiNoiseCancellation, autoGainControl)
                localAudioTrack?.let { track ->
                    peerConnections.values.forEach { pc ->
                        runCatching { pc.addTrack(track, listOf("quadcall_media")) }
                    }
                }
            }
            if (hasCameraPermission && localVideoTrack == null) {
                setupCameraCapture(existingFactory, enableVideo)
                localVideoTrack?.let { track ->
                    peerConnections.values.forEach { pc ->
                        runCatching { pc.addTrack(track, listOf("quadcall_media")) }
                    }
                }
            }
            peerConnections.values.forEach { applyBitrateToPeer(it, updatedQuality) }
            _state.update {
                it.copy(
                    opusCodecActive = opusCodec,
                    currentNetworkQuality = updatedQuality,
                    estimatedBitrateKbps = updatedQuality.targetBitrateBps / 1000
                )
            }
            updateAudioMuted(isAudioMuted)
            updateVideoEnabled(enableVideo && hasCameraPermission)
            return
        }
        localUid = localUserId
        lowDataMode = lowData
        opusCodecEnabled = opusCodec
        isVideoEnabled = enableVideo && hasCameraPermission

        audioRouter.start { routeState, _ ->
            _state.update {
                it.copy(
                    speakerphoneOn = routeState.speakerphoneOn,
                    earbudsConnected = routeState.earbudsConnected,
                    activeAudioRouteLabel = routeState.activeLabel
                )
            }
        }
        val initialRoute = audioRouter.routeState.value

        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )

        val adm = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(aiNoiseCancellation)
            .createAudioDeviceModule()
        audioDeviceModule = adm

        val encoderFactory = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
        val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)

        val factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .setVideoEncoderFactory(encoderFactory)
            .setVideoDecoderFactory(decoderFactory)
            .createPeerConnectionFactory()
        peerConnectionFactory = factory

        if (hasMicPermission) {
            setupLocalAudio(factory, aiNoiseCancellation, autoGainControl)
        }

        if (hasCameraPermission) {
            setupCameraCapture(factory, enableVideo)
        }

        val initialQuality = evaluateAdaptiveNetworkQuality(lowData)
        _state.update {
            it.copy(
                isInitialized = true,
                localVideoTrack = if (isVideoEnabled) localVideoTrack else null,
                currentNetworkQuality = initialQuality,
                estimatedBitrateKbps = initialQuality.targetBitrateBps / 1000,
                speakerphoneOn = initialRoute.speakerphoneOn,
                earbudsConnected = initialRoute.earbudsConnected,
                activeAudioRouteLabel = initialRoute.activeLabel,
                aiNoiseCancellationActive = aiNoiseCancellation,
                autoGainControlActive = autoGainControl,
                opusCodecActive = opusCodec,
                spatialAudioActive = spatialAudio
            )
        }
    }

    private fun setupLocalAudio(
        factory: PeerConnectionFactory,
        aiNoiseCancellation: Boolean,
        autoGainControl: Boolean
    ) {
        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(
                MediaConstraints.KeyValuePair(
                    "googAutoGainControl",
                    if (autoGainControl) "true" else "false"
                )
            )
            mandatory.add(
                MediaConstraints.KeyValuePair(
                    "googNoiseSuppression",
                    if (aiNoiseCancellation) "true" else "false"
                )
            )
            mandatory.add(
                MediaConstraints.KeyValuePair(
                    "googNoiseSuppression2",
                    if (aiNoiseCancellation) "true" else "false"
                )
            )
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        val aSource = factory.createAudioSource(audioConstraints)
        val aTrack = factory.createAudioTrack("quadcall_audio_$localUid", aSource).apply {
            setEnabled(!isAudioMuted)
        }
        localAudioSource = aSource
        localAudioTrack = aTrack
    }

    private fun setupCameraCapture(factory: PeerConnectionFactory, startCapture: Boolean) {
        val enumerator = Camera2Enumerator(appContext)
        val deviceNames = enumerator.deviceNames
        val frontName = deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
            ?: deviceNames.firstOrNull()
        if (frontName == null) {
            Log.w(TAG, "No camera device found")
            return
        }
        val capturer = enumerator.createCapturer(frontName, null) ?: return
        val textureHelper = SurfaceTextureHelper.create("QuadCallCaptureThread", eglBase.eglBaseContext)
        val vSource = factory.createVideoSource(capturer.isScreencast)
        capturer.initialize(textureHelper, appContext, vSource.capturerObserver)

        val (w, h, fps) = captureProfileFor(evaluateAdaptiveNetworkQuality(lowDataMode))
        if (startCapture) {
            runCatching { capturer.startCapture(w, h, fps) }
        }
        val vTrack = factory.createVideoTrack("quadcall_video_$localUid", vSource).apply {
            setEnabled(startCapture)
        }
        videoCapturer = capturer
        surfaceTextureHelper = textureHelper
        localVideoSource = vSource
        localVideoTrack = vTrack
    }

    fun syncMeshPeers(otherParticipantUids: List<String>) {
        val factory = peerConnectionFactory ?: return
        val cappedPeers = otherParticipantUids.filter { it != localUid }.take(3) // Max 4 total participants

        // Close departed peers
        val currentPeers = peerConnections.keys.toList()
        for (peerId in currentPeers) {
            if (peerId !in cappedPeers) {
                closePeerConnection(peerId)
            }
        }

        // Connect new peers using deterministic offerer tie-breaker (smaller UID sends offer)
        for ((index, peerId) in cappedPeers.withIndex()) {
            if (!peerConnections.containsKey(peerId)) {
                val pc = createPeerConnection(factory, peerId, index + 1)
                if (pc != null && localUid < peerId) {
                    createAndSendOffer(peerId, pc)
                }
            } else {
                remoteAudioTracks[peerId]?.let { track ->
                    applySpatialGain(peerId, track, index + 1)
                }
            }
        }
    }

    private fun createPeerConnection(
        factory: PeerConnectionFactory,
        remoteUid: String,
        spatialSlot: Int
    ): PeerConnection? {
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
        )
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        val pc = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                if (newState == PeerConnection.IceConnectionState.CONNECTED ||
                    newState == PeerConnection.IceConnectionState.COMPLETED
                ) {
                    _state.update { it.copy(connectedPeerUids = it.connectedPeerUids + remoteUid) }
                } else if (newState == PeerConnection.IceConnectionState.DISCONNECTED ||
                    newState == PeerConnection.IceConnectionState.FAILED ||
                    newState == PeerConnection.IceConnectionState.CLOSED
                ) {
                    _state.update { it.copy(connectedPeerUids = it.connectedPeerUids - remoteUid) }
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate != null) {
                    onSignalToSend(
                        remoteUid,
                        SignalType.ICE,
                        candidate.sdp,
                        candidate.sdpMid,
                        candidate.sdpMLineIndex
                    )
                }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {}
            override fun onRenegotiationNeeded() {}

            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
                // Unified Plan track handling is centralized in onTrack() to avoid duplicate callbacks.
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                when (track) {
                    is VideoTrack -> {
                        _state.update {
                            it.copy(remoteVideoTracks = it.remoteVideoTracks + (remoteUid to track))
                        }
                    }
                    is AudioTrack -> {
                        remoteAudioTracks[remoteUid] = track
                        applySpatialGain(remoteUid, track, spatialSlot)
                    }
                }
            }
        }) ?: return null

        val streamIds = listOf("quadcall_media")
        localAudioTrack?.let { pc.addTrack(it, streamIds) }
        localVideoTrack?.let { pc.addTrack(it, streamIds) }
        applyBitrateToPeer(pc, _state.value.currentNetworkQuality)
        peerConnections[remoteUid] = pc
        return pc
    }

    private fun createAndSendOffer(remoteUid: String, pc: PeerConnection) {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null) return
                val rewrittenSdp = prioritizeOpusInSdp(desc.description, opusCodecEnabled, lowDataMode)
                val updatedDesc = SessionDescription(desc.type, rewrittenSdp)
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        onSignalToSend(remoteUid, SignalType.OFFER, updatedDesc.description, null, null)
                    }
                }, updatedDesc)
            }
        }, constraints)
    }

    fun handleIncomingSignal(signal: WebRtcSignal, onConsumed: (String) -> Unit) {
        if (!processedSignalIds.add(signal.id)) return
        val factory = peerConnectionFactory ?: return
        val fromUid = signal.fromUid
        val pc = peerConnections[fromUid] ?: createPeerConnection(factory, fromUid, 1) ?: return

        when (signal.parsedType) {
            SignalType.OFFER -> {
                if (pc.signalingState() == PeerConnection.SignalingState.CLOSED) return
                val sdp = SessionDescription(SessionDescription.Type.OFFER, signal.payload)
                pc.setRemoteDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        drainPendingIce(fromUid, pc)
                        val constraints = MediaConstraints().apply {
                            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                        }
                        pc.createAnswer(object : SimpleSdpObserver() {
                            override fun onCreateSuccess(desc: SessionDescription?) {
                                if (desc == null) return
                                val rewrittenSdp = prioritizeOpusInSdp(desc.description, opusCodecEnabled, lowDataMode)
                                val updatedDesc = SessionDescription(desc.type, rewrittenSdp)
                                pc.setLocalDescription(object : SimpleSdpObserver() {
                                    override fun onSetSuccess() {
                                        onSignalToSend(fromUid, SignalType.ANSWER, updatedDesc.description, null, null)
                                    }
                                }, updatedDesc)
                            }
                        }, constraints)
                    }
                }, sdp)
            }
            SignalType.ANSWER -> {
                val sdp = SessionDescription(SessionDescription.Type.ANSWER, signal.payload)
                pc.setRemoteDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        drainPendingIce(fromUid, pc)
                    }
                }, sdp)
            }
            SignalType.ICE -> {
                val candidate = IceCandidate(
                    signal.sdpMid ?: "0",
                    (signal.sdpMLineIndex ?: 0L).toInt(),
                    signal.payload
                )
                if (pc.remoteDescription != null) {
                    pc.addIceCandidate(candidate)
                } else {
                    pendingRemoteIce.getOrPut(fromUid) { mutableListOf() }.add(candidate)
                }
            }
        }
        onConsumed(signal.id)
    }

    private fun drainPendingIce(peerUid: String, pc: PeerConnection) {
        val queued = pendingRemoteIce.remove(peerUid) ?: return
        queued.forEach { pc.addIceCandidate(it) }
    }

    fun updateAudioMuted(muted: Boolean) {
        isAudioMuted = muted
        localAudioTrack?.setEnabled(!muted)
    }

    fun updateVideoEnabled(enabled: Boolean) {
        isVideoEnabled = enabled
        localVideoTrack?.setEnabled(enabled)
        if (enabled) {
            val (w, h, fps) = captureProfileFor(_state.value.currentNetworkQuality)
            runCatching { videoCapturer?.startCapture(w, h, fps) }
            _state.update { it.copy(localVideoTrack = localVideoTrack) }
        } else {
            runCatching { videoCapturer?.stopCapture() }
            _state.update { it.copy(localVideoTrack = null) }
        }
    }

    fun switchCamera() {
        videoCapturer?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFront: Boolean) {
                _state.update { it.copy(isFrontCamera = isFront) }
            }

            override fun onCameraSwitchError(errorDescription: String?) {
                Log.w(TAG, "Camera switch error: $errorDescription")
            }
        })
    }

    fun setSpeakerphone(enabled: Boolean) {
        audioRouter.setSpeakerphone(enabled)
    }

    fun toggleAudioRoute() {
        audioRouter.toggleSpeakerphone()
    }

    fun updateAdaptiveAndLowData(lowData: Boolean) {
        lowDataMode = lowData
        val quality = evaluateAdaptiveNetworkQuality(lowData)
        val (w, h, fps) = captureProfileFor(quality)
        if (isVideoEnabled) {
            runCatching { videoCapturer?.changeCaptureFormat(w, h, fps) }
        }
        peerConnections.values.forEach { applyBitrateToPeer(it, quality) }
        _state.update {
            it.copy(
                currentNetworkQuality = quality,
                estimatedBitrateKbps = quality.targetBitrateBps / 1000
            )
        }
    }

    fun updateSpatialAudio(enabled: Boolean, orderedPeerUids: List<String>) {
        _state.update { it.copy(spatialAudioActive = enabled) }
        orderedPeerUids.forEachIndexed { idx, uid ->
            remoteAudioTracks[uid]?.let { track ->
                applySpatialGain(uid, track, idx + 1)
            }
        }
    }

    @Synchronized
    fun updateNoiseCancellation(enabled: Boolean) {
        _state.update { it.copy(aiNoiseCancellationActive = enabled) }
        recreateLocalAudioTrack(enabled, _state.value.autoGainControlActive)
    }

    @Synchronized
    fun updateAutoGainControl(enabled: Boolean) {
        _state.update { it.copy(autoGainControlActive = enabled) }
        recreateLocalAudioTrack(_state.value.aiNoiseCancellationActive, enabled)
    }

    @Synchronized
    fun updateOpusCodec(enabled: Boolean) {
        opusCodecEnabled = enabled
        _state.update { it.copy(opusCodecActive = enabled) }
        val quality = _state.value.currentNetworkQuality
        peerConnections.forEach { (peerId, pc) ->
            applyBitrateToPeer(pc, quality)
            if (localUid < peerId && pc.signalingState() == PeerConnection.SignalingState.STABLE) {
                createAndSendOffer(peerId, pc)
            }
        }
    }

    private fun recreateLocalAudioTrack(aiNoiseCancellation: Boolean, autoGainControl: Boolean) {
        val factory = peerConnectionFactory ?: return
        if (localAudioTrack == null) return
        val oldTrack = localAudioTrack
        val oldSource = localAudioSource
        setupLocalAudio(factory, aiNoiseCancellation, autoGainControl)
        val newTrack = localAudioTrack ?: return
        peerConnections.values.forEach { pc ->
            val audioSender = pc.senders.firstOrNull { it.track()?.kind() == "audio" }
            if (audioSender != null) {
                runCatching { audioSender.setTrack(newTrack, false) }
            }
        }
        runCatching { oldTrack?.dispose() }
        runCatching { oldSource?.dispose() }
    }

    private fun applySpatialGain(peerUid: String, track: AudioTrack, slot: Int) {
        val spatialOn = _state.value.spatialAudioActive
        // Distinguish spatial seats by subtle directional perceptual balance (1.0..1.45)
        val gain = if (!spatialOn) 1.0 else when (slot % 4) {
            1 -> 1.15
            2 -> 1.0
            3 -> 1.25
            else -> 1.1
        }
        runCatching { track.setVolume(gain) }
    }

    private fun applyBitrateToPeer(pc: PeerConnection, quality: NetworkQuality) {
        runCatching {
            pc.senders.forEach { sender ->
                if (sender.track()?.kind() == "video") {
                    val params = sender.parameters
                    params.encodings.forEach { enc ->
                        enc.maxBitrateBps = quality.targetBitrateBps
                        enc.maxFramerate = quality.maxFps
                    }
                    sender.parameters = params
                } else if (sender.track()?.kind() == "audio") {
                    val opusProfile = resolveOpusProfile(opusCodecEnabled, lowDataMode)
                    val params = sender.parameters
                    params.encodings.forEach { enc ->
                        enc.maxBitrateBps = if (opusProfile.enabled) opusProfile.bitrateBps else null
                    }
                    sender.parameters = params
                }
            }
        }
    }

    private fun evaluateAdaptiveNetworkQuality(lowData: Boolean): NetworkQuality {
        if (lowData) return NetworkQuality.LOW_DATA
        val network = connectivityManager.activeNetwork
        val caps = connectivityManager.getNetworkCapabilities(network)
        val downstreamKbps = caps?.linkDownstreamBandwidthKbps ?: 2500
        return when {
            caps == null -> NetworkQuality.LOW_DATA
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && downstreamKbps >= 4000 ->
                NetworkQuality.EXCELLENT
            downstreamKbps >= 1500 -> NetworkQuality.GOOD
            else -> NetworkQuality.LOW_DATA
        }
    }

    private fun captureProfileFor(quality: NetworkQuality): Triple<Int, Int, Int> = when (quality) {
        NetworkQuality.EXCELLENT -> Triple(1280, 720, 30)
        NetworkQuality.GOOD -> Triple(640, 480, 24)
        NetworkQuality.LOW_DATA -> Triple(320, 240, 15)
    }

    private fun closePeerConnection(peerUid: String) {
        peerConnections.remove(peerUid)?.close()
        remoteAudioTracks.remove(peerUid)
        pendingRemoteIce.remove(peerUid)
        _state.update {
            it.copy(
                remoteVideoTracks = it.remoteVideoTracks - peerUid,
                connectedPeerUids = it.connectedPeerUids - peerUid
            )
        }
    }

    @Synchronized
    fun release() {
        peerConnections.keys.toList().forEach { closePeerConnection(it) }
        processedSignalIds.clear()
        runCatching { videoCapturer?.stopCapture() }
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null
        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { localVideoSource?.dispose() }
        localVideoSource = null
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { localAudioSource?.dispose() }
        localAudioSource = null
        runCatching { audioDeviceModule?.release() }
        audioDeviceModule = null
        runCatching { peerConnectionFactory?.dispose() }
        peerConnectionFactory = null
        audioRouter.stop()
        _state.value = RtcEngineState()
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "SDP create failure: $error")
        }

        override fun onSetFailure(error: String?) {
            Log.w(TAG, "SDP set failure: $error")
        }
    }

    private companion object {
        const val TAG = "WebRtcEngine"
    }
}
