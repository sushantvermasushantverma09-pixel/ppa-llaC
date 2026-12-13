package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.NoPhotography
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R
import com.example.data.model.AppPreferences
import com.example.data.model.ContactEntry
import com.example.data.model.SyncedContactItem
import com.example.data.model.UiState
import com.example.rtc.AudioAppliedDiagnostics
import com.example.rtc.LiveKitCallingState
import com.example.rtc.RtcEngineState
import com.example.ui.components.AudioAppliedSettingsCard
import com.example.ui.components.SpatialAudioStage
import com.example.ui.viewmodel.ActiveCallUiState
import io.livekit.android.renderer.SurfaceViewRenderer as LiveKitSurfaceViewRenderer
import io.livekit.android.room.track.VideoTrack as LiveKitVideoTrack
import java.util.Locale
import kotlinx.coroutines.delay
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

private val WhatsAppBg = Color(0xFF0B141A)
private val WhatsAppCardBg = Color(0xFF111B21)
private val WhatsAppControlPillBg = Color(0xFF1F2C34)
private val WhatsAppAvatarBg = Color(0xFF202C33)
private val WhatsAppButtonInactive = Color(0xFF2A3942)
private val WhatsAppEmerald = Color(0xFF00A884)
private val WhatsAppSubtleText = Color(0xFF8696A0)
private val WhatsAppIdleBorder = Color(0xFF222D34)
private val WhatsAppEndRed = Color(0xFFEF4444)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveCallScreen(
    roomCode: String,
    currentUserId: String,
    callState: ActiveCallUiState,
    rtcState: RtcEngineState,
    liveKitState: LiveKitCallingState,
    audioDiagnostics: AudioAppliedDiagnostics = AudioAppliedDiagnostics(),
    onRefreshAudioDiagnostics: () -> Unit = {},
    eglBase: EglBase,
    onInitLiveKitRenderer: (LiveKitSurfaceViewRenderer) -> Unit,
    preferences: AppPreferences,
    contactsState: UiState<List<ContactEntry>>,
    syncedContactsState: UiState<List<SyncedContactItem>>,
    onAttachRoom: (hasMic: Boolean, hasCam: Boolean) -> Unit,
    onToggleMute: () -> Unit,
    onToggleVideo: (hasCam: Boolean) -> Unit,
    onSwitchCamera: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleLowData: () -> Unit,
    onToggleAiNoise: () -> Unit,
    onToggleAutoGainControl: () -> Unit,
    onToggleOpusCodec: () -> Unit,
    onToggleSpatialAudio: () -> Unit,
    onRingContact: (ContactEntry) -> Unit,
    onMinimize: () -> Unit = {},
    onLeaveCall: () -> Unit,
    onCopiedToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    fun checkMic() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    fun checkCam() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    var hasMic by remember { mutableStateOf(checkMic()) }
    var hasCam by remember { mutableStateOf(checkCam()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasMic = results[Manifest.permission.RECORD_AUDIO] ?: checkMic()
        hasCam = results[Manifest.permission.CAMERA] ?: checkCam()
        onAttachRoom(hasMic, hasCam)
    }

    LaunchedEffect(roomCode) {
        val needed = buildList {
            if (!checkMic()) add(Manifest.permission.RECORD_AUDIO)
            if (!checkCam()) add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            onAttachRoom(true, true)
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    BackHandler {
        onMinimize()
    }

    var showInviteFriendSheet by remember { mutableStateOf(false) }
    var showSpatialPanel by remember { mutableStateOf(false) }
    var showAudioInfoDialog by remember { mutableStateOf(false) }

    val room = callState.room
    val participants = callState.participants.take(4)
    val savedContacts = (contactsState as? UiState.Success)?.data.orEmpty()
    val syncedOnQuadCall = (syncedContactsState as? UiState.Success)?.data.orEmpty()
        .mapNotNull { item ->
            val matched = item.matchedUser ?: return@mapNotNull null
            ContactEntry(
                id = matched.ownerUid,
                ownerId = currentUserId,
                contactUid = matched.ownerUid,
                displayName = item.phonebook.displayName,
                dialCode = matched.dialCode
            )
        }
    val contacts = (savedContacts + syncedOnQuadCall).distinctBy { it.contactUid }

    val effectiveNetworkQuality = if (liveKitState.isActive) {
        liveKitState.currentNetworkQuality
    } else {
        rtcState.currentNetworkQuality
    }
    val effectiveSpeakerphoneOn = if (liveKitState.isActive) {
        liveKitState.speakerphoneOn
    } else {
        rtcState.speakerphoneOn
    }
    val effectiveEarbudsConnected = if (liveKitState.isActive) {
        liveKitState.earbudsConnected
    } else {
        rtcState.earbudsConnected
    }
    val effectiveAudioRouteLabel = if (liveKitState.isActive) {
        liveKitState.activeAudioRouteLabel
    } else {
        rtcState.activeAudioRouteLabel
    }
    val audioRouteIcon = when {
        !effectiveSpeakerphoneOn && effectiveEarbudsConnected -> Icons.Rounded.Headphones
        effectiveSpeakerphoneOn -> Icons.AutoMirrored.Rounded.VolumeUp
        else -> Icons.Rounded.Hearing
    }
    val effectiveConnectedPeers = if (liveKitState.isActive) {
        liveKitState.connectedPeerUids
    } else {
        rtcState.connectedPeerUids
    }

    val localDoc = participants.firstOrNull { it.uid == currentUserId }
    val firestoreRemotes = participants.filter { it.uid != currentUserId }.take(3)
    val firestoreRemoteUids = firestoreRemotes.map { it.uid }.toSet()
    val extraLiveKitPeerUids = (liveKitState.connectedPeerUids + liveKitState.remoteVideoTracks.keys)
        .filter { it.isNotBlank() && it != currentUserId && it !in firestoreRemoteUids }
        .distinct()
        .take((3 - firestoreRemotes.size).coerceAtLeast(0))
    val occupiedCount = (1 + firestoreRemotes.size + extraLiveKitPeerUids.size).coerceIn(1, 4)

    var elapsedSeconds by remember(roomCode) { mutableIntStateOf(0) }
    val hasActivePeers = occupiedCount > 1
    LaunchedEffect(hasActivePeers) {
        if (!hasActivePeers) {
            elapsedSeconds = 0
            return@LaunchedEffect
        }
        while (true) {
            delay(1000L)
            elapsedSeconds += 1
        }
    }
    val formattedTimer = remember(elapsedSeconds) {
        val mins = elapsedSeconds / 60
        val secs = elapsedSeconds % 60
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    val callStatusLabel = when {
        hasActivePeers -> formattedTimer
        liveKitState.isActive -> liveKitState.callStatusText
        else -> "Calling..."
    }

    val localDisplayName = localDoc?.displayName?.takeIf { it.isNotBlank() } ?: "You"

    val slots = remember(
        currentUserId,
        localDisplayName,
        callState.localMuted,
        callState.localVideoEnabled,
        liveKitState.isActive,
        liveKitState.localVideoTrack,
        liveKitState.remoteVideoTracks,
        liveKitState.speakingParticipantUids,
        rtcState.localVideoTrack,
        rtcState.remoteVideoTracks,
        firestoreRemotes,
        extraLiveKitPeerUids,
        effectiveConnectedPeers
    ) {
        buildList {
            add(
                CallParticipantUiModel(
                    id = currentUserId,
                    name = "$localDisplayName (You)",
                    isMuted = callState.localMuted,
                    isSpeaking = currentUserId in liveKitState.speakingParticipantUids,
                    videoTrack = if (!liveKitState.isActive && (callState.localVideoEnabled || rtcState.localVideoTrack != null)) rtcState.localVideoTrack else null,
                    liveKitVideoTrack = if (liveKitState.isActive && (callState.localVideoEnabled || liveKitState.localVideoTrack != null)) liveKitState.localVideoTrack else null,
                    isLocal = true,
                    isConnected = true
                )
            )
            firestoreRemotes.forEach { p ->
                val hasRemoteVideo = p.videoEnabled ||
                    (if (liveKitState.isActive) liveKitState.remoteVideoTracks[p.uid] != null else rtcState.remoteVideoTracks[p.uid] != null)
                add(
                    CallParticipantUiModel(
                        id = p.uid,
                        name = p.displayName,
                        isMuted = p.audioMuted,
                        isSpeaking = p.uid in liveKitState.speakingParticipantUids,
                        videoTrack = if (!liveKitState.isActive && hasRemoteVideo) rtcState.remoteVideoTracks[p.uid] else null,
                        liveKitVideoTrack = if (liveKitState.isActive && hasRemoteVideo) liveKitState.remoteVideoTracks[p.uid] else null,
                        isLocal = false,
                        isConnected = p.uid in effectiveConnectedPeers || liveKitState.remoteVideoTracks.containsKey(p.uid)
                    )
                )
            }
            extraLiveKitPeerUids.forEach { peerUid ->
                add(
                    CallParticipantUiModel(
                        id = peerUid,
                        name = "Caller ${peerUid.takeLast(4)}",
                        isMuted = false,
                        isSpeaking = peerUid in liveKitState.speakingParticipantUids,
                        videoTrack = null,
                        liveKitVideoTrack = if (liveKitState.isActive) liveKitState.remoteVideoTracks[peerUid] else null,
                        isLocal = false,
                        isConnected = true
                    )
                )
            }
        }.take(4)
    }

    val hasAnyVideo = slots.any { it.videoTrack != null || it.liveKitVideoTrack != null }
    var controlsVisible by remember(roomCode) { mutableStateOf(!hasAnyVideo) }

    LaunchedEffect(hasAnyVideo) {
        controlsVisible = !hasAnyVideo
    }

    val showOverlayControls = !hasAnyVideo || controlsVisible

    val hostView = LocalView.current
    DisposableEffect(hasAnyVideo, showOverlayControls) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, hostView) }
        if (controller != null) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hasAnyVideo && !showOverlayControls) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { }
    }

    DisposableEffect(Unit) {
        onDispose {
            val window = context.findActivity()?.window
            val controller = window?.let { WindowCompat.getInsetsController(it, hostView) }
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val tapInteractionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WhatsAppBg)
            .clickable(
                interactionSource = tapInteractionSource,
                indication = null,
                enabled = hasAnyVideo
            ) {
                controlsVisible = !controlsVisible
            }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.M, Key.NumPadMultiply, Key(android.view.KeyEvent.KEYCODE_STAR) -> { onToggleMute(); true }
                    Key.V -> { onToggleVideo(hasCam); true }
                    Key.L -> { onToggleLowData(); true }
                    Key.Escape -> { onLeaveCall(); true }
                    else -> false
                }
            }
            .testTag("call_video_tap_surface")
    ) {
        // 1. Full-Screen Video Stage (or Centered Voice Avatar when no video is active)
        if (!hasAnyVideo) {
            val solo = slots.firstOrNull()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    ParticipantCircleTile(
                        name = solo?.name ?: localDisplayName,
                        isSpeaking = solo?.isSpeaking == true
                    )
                    Text(
                        text = room?.roomName?.takeIf { it.isNotBlank() } ?: "QuadCall",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedButton(
                        onClick = { showInviteFriendSheet = true },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("call_solo_invite_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = null,
                            tint = WhatsAppEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Add up to 3 callers",
                            color = Color.White
                        )
                    }
                }
            }
        } else if (slots.size == 1) {
            ParticipantGridCard(
                participant = slots.first(),
                eglBase = eglBase,
                onInitLiveKitRenderer = onInitLiveKitRenderer,
                onSwitchCamera = onSwitchCamera,
                fullBleed = true,
                showOverlays = showOverlayControls,
                modifier = Modifier.fillMaxSize()
            )
        } else if (slots.size == 2) {
            val remotePerson = slots.firstOrNull { !it.isLocal } ?: slots.last()
            val localPerson = slots.firstOrNull { it.isLocal } ?: slots.first()
            val pipTopOffset by animateDpAsState(
                targetValue = if (showOverlayControls) 136.dp else 18.dp,
                animationSpec = tween(durationMillis = 200),
                label = "pip_top_offset"
            )

            ParticipantGridCard(
                participant = remotePerson,
                eglBase = eglBase,
                onInitLiveKitRenderer = onInitLiveKitRenderer,
                onSwitchCamera = onSwitchCamera,
                fullBleed = true,
                showOverlays = showOverlayControls,
                modifier = Modifier.fillMaxSize()
            )

            val localHasVideo = localPerson.liveKitVideoTrack != null || localPerson.videoTrack != null
            if (localHasVideo || showOverlayControls) {
                ParticipantGridCard(
                    participant = localPerson,
                    eglBase = eglBase,
                    onInitLiveKitRenderer = onInitLiveKitRenderer,
                    onSwitchCamera = onSwitchCamera,
                    fullBleed = false,
                    showOverlays = showOverlayControls,
                    zOrderMediaOverlay = true,
                    compactPip = true,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(top = pipTopOffset, end = 14.dp)
                        .size(width = 112.dp, height = 164.dp)
                )
            }
        } else {
            val gridGap = if (showOverlayControls) 6.dp else 2.dp
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(gridGap)
            ) {
                slots.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(gridGap)
                    ) {
                        rowItems.forEach { person ->
                            ParticipantGridCard(
                                participant = person,
                                eglBase = eglBase,
                                onInitLiveKitRenderer = onInitLiveKitRenderer,
                                onSwitchCamera = onSwitchCamera,
                                fullBleed = !showOverlayControls,
                                showOverlays = showOverlayControls,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 2. Top Overlay Controls (Shown always in voice calls, or on single-tap in video calls)
        AnimatedVisibility(
            visible = showOverlayControls,
            enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { -it / 3 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 3 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xD90B141A),
                                Color(0x880B141A),
                                Color.Transparent
                            )
                        )
                    )
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onMinimize,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("call_minimize_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = "Minimize",
                            tint = Color.White
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "End-to-end encrypted",
                                tint = WhatsAppSubtleText,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "End-to-end encrypted",
                                color = WhatsAppSubtleText,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${room?.roomName?.takeIf { it.isNotBlank() } ?: "QuadCall"} ($occupiedCount/4)",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("call_header_title")
                        )
                        Text(
                            text = callStatusLabel,
                            color = if (hasActivePeers) WhatsAppEmerald else WhatsAppSubtleText,
                            fontSize = 13.sp,
                            modifier = Modifier.testTag("call_status_text")
                        )
                    }

                    IconButton(
                        onClick = { showInviteFriendSheet = true },
                        enabled = occupiedCount < 4,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("call_ring_friend_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = "Add Participant",
                            tint = if (occupiedCount < 4) Color.White else Color(0xFF475569)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Compact Audio DSP & Privacy Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AudioTelemetryChip(
                        selected = effectiveSpeakerphoneOn || effectiveEarbudsConnected,
                        label = effectiveAudioRouteLabel,
                        icon = audioRouteIcon,
                        onClick = onToggleSpeaker,
                        modifier = Modifier.testTag("call_audio_route_chip")
                    )
                    AudioTelemetryChip(
                        selected = preferences.aiNoiseCancellation,
                        label = when {
                            !preferences.aiNoiseCancellation -> stringResource(R.string.rnnoise_chip_off)
                            callState.noiseSuppressionDb < 0 -> stringResource(
                                R.string.rnnoise_chip_active_fmt,
                                callState.noiseSuppressionDb
                            )
                            else -> stringResource(R.string.rnnoise_chip_active_default)
                        },
                        icon = Icons.Rounded.GraphicEq,
                        onClick = onToggleAiNoise,
                        modifier = Modifier.testTag("call_ai_noise_chip")
                    )
                    AudioTelemetryChip(
                        selected = preferences.autoGainControl,
                        label = if (preferences.autoGainControl) "AGC On" else "AGC Off",
                        icon = Icons.Rounded.Tune,
                        onClick = onToggleAutoGainControl,
                        modifier = Modifier.testTag("call_agc_chip")
                    )
                    AudioTelemetryChip(
                        selected = preferences.opusCodecEnabled,
                        label = when {
                            !preferences.opusCodecEnabled -> stringResource(R.string.opus_chip_off)
                            preferences.lowDataMode || (liveKitState.isActive && liveKitState.opusBitrateBps <= 32_000) ->
                                stringResource(R.string.opus_chip_32k)
                            else -> stringResource(R.string.opus_chip_64k)
                        },
                        icon = Icons.Rounded.Audiotrack,
                        onClick = onToggleOpusCodec,
                        modifier = Modifier.testTag("call_opus_chip")
                    )
                    AudioTelemetryChip(
                        selected = preferences.lowDataMode,
                        label = if (preferences.lowDataMode) "Low-Data 240p" else effectiveNetworkQuality.label,
                        icon = Icons.Rounded.DataSaverOn,
                        onClick = onToggleLowData
                    )
                    AudioTelemetryChip(
                        selected = showSpatialPanel || preferences.spatialAudio,
                        label = if (preferences.spatialAudio) "3D Spatial" else "Balanced",
                        icon = Icons.Rounded.SpatialAudio,
                        onClick = { showSpatialPanel = !showSpatialPanel }
                    )
                    AudioTelemetryChip(
                        selected = showAudioInfoDialog,
                        label = stringResource(R.string.action_audio_info),
                        icon = Icons.Rounded.Info,
                        onClick = {
                            onRefreshAudioDiagnostics()
                            showAudioInfoDialog = true
                        },
                        modifier = Modifier.testTag("call_audio_info_chip")
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = WhatsAppCardBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NoPhotography,
                                contentDescription = null,
                                tint = Color(0xFFF87171),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "No Screen Share",
                                color = WhatsAppSubtleText,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                if (showSpatialPanel) {
                    Spacer(modifier = Modifier.height(8.dp))
                    SpatialAudioStage(
                        participants = participants,
                        spatialEnabled = preferences.spatialAudio,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 3. Bottom Floating WhatsApp Control Pill (Shown always in voice calls, or on single-tap in video calls)
        AnimatedVisibility(
            visible = showOverlayControls,
            enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 3 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 3 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xCC0B141A)
                            )
                        )
                    )
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(WhatsAppControlPillBg)
                        .padding(vertical = 12.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallControlButton(
                        icon = audioRouteIcon,
                        label = when {
                            !effectiveSpeakerphoneOn && effectiveEarbudsConnected -> stringResource(R.string.audio_route_earbuds)
                            effectiveSpeakerphoneOn -> stringResource(R.string.audio_route_speaker)
                            else -> stringResource(R.string.audio_route_phone)
                        },
                        isActive = effectiveSpeakerphoneOn || effectiveEarbudsConnected,
                        onClick = onToggleSpeaker,
                        modifier = Modifier.testTag("call_speaker_button")
                    )
                    CallControlButton(
                        icon = if (callState.localVideoEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        label = "Video",
                        isActive = callState.localVideoEnabled,
                        onClick = { onToggleVideo(hasCam) },
                        modifier = Modifier.testTag("call_video_button")
                    )
                    CallControlButton(
                        icon = if (callState.localMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        label = "Mute",
                        isActive = callState.localMuted,
                        onClick = onToggleMute,
                        modifier = Modifier.testTag("call_mute_button")
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(
                            onClick = onLeaveCall,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(WhatsAppEndRed)
                                .testTag("call_hangup_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = "End Call",
                                tint = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("End", color = Color(0xFFE9EDEF), fontSize = 11.sp)
                    }
                }
            }
        }
    }

    if (showInviteFriendSheet) {
        val remainingSlots = (4 - occupiedCount).coerceAtLeast(0)
        ModalBottomSheet(onDismissRequest = { showInviteFriendSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Add Participant (Max 4)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$remainingSlots left",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (contacts.isEmpty()) {
                    Text(
                        text = "Sync your phonebook contacts in the Chats tab to ring QuadCall friends into this call.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(contacts, key = { it.contactUid }) { friend ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(friend.displayName, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "QuadCall • Tap to ring",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            onRingContact(friend)
                                            showInviteFriendSheet = false
                                        },
                                        enabled = occupiedCount < 4,
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.NotificationsActive,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Ring")
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showAudioInfoDialog) {
        AlertDialog(
            onDismissRequest = { showAudioInfoDialog = false },
            confirmButton = {
                TextButton(
                    onClick = { showAudioInfoDialog = false },
                    modifier = Modifier.testTag("call_audio_info_close_button")
                ) {
                    Text("Close")
                }
            },
            text = {
                AudioAppliedSettingsCard(
                    diagnostics = audioDiagnostics,
                    onRefresh = onRefreshAudioDiagnostics
                )
            }
        )
    }
}

private data class CallParticipantUiModel(
    val id: String,
    val name: String,
    val isMuted: Boolean = false,
    val isSpeaking: Boolean = false,
    val videoTrack: VideoTrack? = null,
    val liveKitVideoTrack: LiveKitVideoTrack? = null,
    val isLocal: Boolean = false,
    val isConnected: Boolean = true
)

@Composable
private fun AudioTelemetryChip(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                fontSize = 11.sp,
                maxLines = 1
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp)
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = WhatsAppCardBg,
            labelColor = WhatsAppSubtleText,
            iconColor = WhatsAppSubtleText,
            selectedContainerColor = WhatsAppControlPillBg,
            selectedLabelColor = Color.White,
            selectedLeadingIconColor = WhatsAppEmerald
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = WhatsAppIdleBorder,
            selectedBorderColor = WhatsAppEmerald.copy(alpha = 0.6f)
        ),
        modifier = modifier
    )
}

@Composable
private fun ParticipantGridCard(
    participant: CallParticipantUiModel,
    eglBase: EglBase,
    onInitLiveKitRenderer: (LiveKitSurfaceViewRenderer) -> Unit,
    onSwitchCamera: () -> Unit,
    fullBleed: Boolean = false,
    showOverlays: Boolean = true,
    zOrderMediaOverlay: Boolean = false,
    compactPip: Boolean = false,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        participant.isSpeaking -> WhatsAppEmerald
        participant.isConnected -> WhatsAppIdleBorder
        else -> Color(0xFF1A242B)
    }

    val cardModifier = if (fullBleed) {
        modifier.background(WhatsAppBg)
    } else {
        val corner = if (compactPip) 16.dp else 18.dp
        val borderWidth = if (compactPip) 1.5.dp else 2.dp
        modifier
            .clip(RoundedCornerShape(corner))
            .background(WhatsAppCardBg)
            .border(width = borderWidth, color = borderColor, shape = RoundedCornerShape(corner))
    }

    Box(modifier = cardModifier) {
        val hasVideo = participant.liveKitVideoTrack != null || participant.videoTrack != null
        if (participant.liveKitVideoTrack != null) {
            LiveKitVideoView(
                videoTrack = participant.liveKitVideoTrack,
                onInitRenderer = onInitLiveKitRenderer,
                mirror = participant.isLocal,
                zOrderMediaOverlay = zOrderMediaOverlay,
                modifier = Modifier.fillMaxSize()
            )
        } else if (participant.videoTrack != null) {
            WebRtcVideoView(
                videoTrack = participant.videoTrack,
                eglBase = eglBase,
                mirror = participant.isLocal,
                zOrderMediaOverlay = zOrderMediaOverlay,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(if (compactPip) 44.dp else 64.dp)
                        .clip(CircleShape)
                        .background(WhatsAppAvatarBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = participant.name.firstOrNull()?.uppercase() ?: "?",
                        color = Color.White,
                        fontSize = if (compactPip) 18.sp else 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(if (compactPip) 6.dp else 10.dp))
                Text(
                    text = participant.name,
                    color = Color.White,
                    fontSize = if (compactPip) 11.sp else 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (hasVideo && showOverlays) {
            if (!compactPip) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0x99000000),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = participant.name,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            if (participant.isLocal) {
                IconButton(
                    onClick = onSwitchCamera,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0x88000000))
                        .testTag("call_switch_camera_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cameraswitch,
                        contentDescription = "Flip camera",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (participant.isMuted && (showOverlays || !hasVideo)) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0x99000000)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MicOff,
                    contentDescription = "Muted",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun ParticipantCircleTile(name: String, isSpeaking: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(WhatsAppAvatarBg)
                .border(
                    width = if (isSpeaking) 3.dp else 1.dp,
                    color = if (isSpeaking) WhatsAppEmerald else WhatsAppButtonInactive,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = name.firstOrNull()?.uppercase() ?: "Q",
                color = Color.White,
                fontSize = 42.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun CallControlButton(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(if (isActive) Color.White else WhatsAppButtonInactive)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) WhatsAppBg else Color.White
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, color = Color(0xFFE9EDEF), fontSize = 11.sp)
    }
}

@Composable
private fun WebRtcVideoView(
    videoTrack: VideoTrack,
    eglBase: EglBase,
    mirror: Boolean,
    zOrderMediaOverlay: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val renderer = remember(eglBase, zOrderMediaOverlay) {
        SurfaceViewRenderer(context).apply {
            init(eglBase.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
            setZOrderMediaOverlay(zOrderMediaOverlay)
        }
    }

    LaunchedEffect(renderer, mirror) {
        renderer.setMirror(mirror)
    }

    DisposableEffect(renderer) {
        onDispose {
            runCatching { renderer.release() }
        }
    }

    DisposableEffect(renderer, videoTrack) {
        runCatching { videoTrack.addSink(renderer) }
        onDispose {
            runCatching { videoTrack.removeSink(renderer) }
        }
    }

    AndroidView(
        factory = { renderer },
        modifier = modifier
    )
}

@Composable
private fun LiveKitVideoView(
    videoTrack: LiveKitVideoTrack,
    onInitRenderer: (LiveKitSurfaceViewRenderer) -> Unit,
    mirror: Boolean,
    zOrderMediaOverlay: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val renderer = remember(zOrderMediaOverlay) {
        LiveKitSurfaceViewRenderer(context).apply {
            onInitRenderer(this)
            setScalingType(livekit.org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
            setZOrderMediaOverlay(zOrderMediaOverlay)
        }
    }

    LaunchedEffect(renderer, mirror) {
        renderer.setMirror(mirror)
    }

    DisposableEffect(renderer) {
        onDispose {
            runCatching { renderer.release() }
        }
    }

    DisposableEffect(renderer, videoTrack) {
        runCatching { videoTrack.addRenderer(renderer) }
        onDispose {
            runCatching { videoTrack.removeRenderer(renderer) }
        }
    }

    AndroidView(
        factory = { renderer },
        modifier = modifier
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
