package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.NoPhotography
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.AppPreferences
import com.example.data.model.CallMode
import com.example.data.model.ContactEntry
import com.example.data.model.RoomParticipant
import com.example.data.model.SyncedContactItem
import com.example.data.model.UiState
import com.example.rtc.LiveKitCallingState
import com.example.rtc.RtcEngineState
import com.example.ui.components.QrInviteCard
import com.example.ui.components.SpatialAudioStage
import com.example.ui.theme.CallDeclineRed
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.ActiveCallUiState
import io.livekit.android.renderer.SurfaceViewRenderer as LiveKitSurfaceViewRenderer
import io.livekit.android.room.track.VideoTrack as LiveKitVideoTrack
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActiveCallScreen(
    roomCode: String,
    currentUserId: String,
    callState: ActiveCallUiState,
    rtcState: RtcEngineState,
    liveKitState: LiveKitCallingState,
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
        onLeaveCall()
    }

    var showQrSheet by remember { mutableStateOf(false) }
    var showInviteFriendSheet by remember { mutableStateOf(false) }
    var showSpatialPanel by remember { mutableStateOf(false) }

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
    val callStatusLabel = when {
        occupiedCount > 1 -> "$occupiedCount active in call"
        liveKitState.isConnected -> "Connected • Invite up to 3"
        liveKitState.isConnecting -> "Connecting..."
        else -> "Waiting for peers..."
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B141A))
            .safeDrawingPadding()
            .padding(12.dp)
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
            },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Top E2EE & Adaptive Bitrate Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = room?.roomName ?: "Room #$roomCode",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "End-to-end encrypted",
                        tint = Color(0xFF00E5C3),
                        modifier = Modifier.size(14.dp)
                    )
                    val transportTag = when {
                        liveKitState.isConnected -> "LIVEKIT TLS"
                        liveKitState.isConnecting -> "LIVEKIT CONNECTING"
                        else -> "E2EE ${room?.e2eeFingerprint ?: "VERIFIED"}"
                    }
                    Text(
                        text = "$transportTag • #${roomCode}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = Color(0xFF94A3B8)
                    )
                }
                Text(
                    text = callStatusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF00E5C3),
                    modifier = Modifier.testTag("call_status_text")
                )
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xFF132238)
            ) {
                Text(
                    text = "$occupiedCount/4 MAX",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF00E5C3),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // Telemetry & Privacy Lock Strip (Screen Sharing Disabled!)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(
                onClick = onToggleLowData,
                label = {
                    Text(
                        if (preferences.lowDataMode) "Low-Data • 240p" else effectiveNetworkQuality.label,
                        color = Color.White
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.DataSaverOn,
                        contentDescription = null,
                        tint = if (preferences.lowDataMode) Color(0xFFF59E0B) else Color(0xFF38BDF8),
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
            AssistChip(
                onClick = onToggleAiNoise,
                label = {
                    val noiseLabel = when {
                        !preferences.aiNoiseCancellation -> stringResource(R.string.rnnoise_chip_off)
                        callState.noiseSuppressionDb < 0 -> stringResource(
                            R.string.rnnoise_chip_active_fmt,
                            callState.noiseSuppressionDb
                        )
                        else -> stringResource(R.string.rnnoise_chip_active_default)
                    }
                    Text(noiseLabel, color = Color.White)
                },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = if (preferences.aiNoiseCancellation) Color(0xFF00E5C3) else Color(0xFF94A3B8),
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("call_ai_noise_chip")
            )
            AssistChip(
                onClick = onToggleAutoGainControl,
                label = {
                    Text(
                        if (preferences.autoGainControl) "Auto Gain On" else "Auto Gain Off",
                        color = Color.White
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = if (preferences.autoGainControl) Color(0xFF00E5C3) else Color(0xFF94A3B8),
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("call_agc_chip")
            )
            AssistChip(
                onClick = onToggleOpusCodec,
                label = {
                    val opusLabel = when {
                        !preferences.opusCodecEnabled -> stringResource(R.string.opus_chip_off)
                        preferences.lowDataMode || (liveKitState.isActive && liveKitState.opusBitrateBps <= 32_000) ->
                            stringResource(R.string.opus_chip_32k)
                        else -> stringResource(R.string.opus_chip_64k)
                    }
                    Text(opusLabel, color = Color.White)
                },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Audiotrack,
                        contentDescription = null,
                        tint = if (preferences.opusCodecEnabled) Color(0xFF00E5C3) else Color(0xFF94A3B8),
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("call_opus_chip")
            )
            AssistChip(
                onClick = { showSpatialPanel = !showSpatialPanel },
                label = {
                    Text(
                        if (preferences.spatialAudio) "3D Spatial" else "Balanced Audio",
                        color = Color.White
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.SpatialAudio,
                        contentDescription = null,
                        tint = Color(0xFFA78BFA),
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFF1E293B)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Rounded.NoPhotography,
                        contentDescription = null,
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.screen_sharing_disabled_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE2E8F0)
                    )
                }
            }
        }

        if (showSpatialPanel) {
            SpatialAudioStage(
                participants = participants,
                spatialEnabled = preferences.spatialAudio,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 4-Participant Quadrant Grid (Strict 4-slot layout)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val slots = buildList {
                // Local user always first
                add(
                    ParticipantTileModel(
                        uid = currentUserId,
                        name = (localDoc?.displayName ?: "You") + " (You)",
                        isMuted = callState.localMuted,
                        videoTrack = if (!liveKitState.isActive && (callState.localVideoEnabled || rtcState.localVideoTrack != null)) rtcState.localVideoTrack else null,
                        liveKitVideoTrack = if (liveKitState.isActive && (callState.localVideoEnabled || liveKitState.localVideoTrack != null)) liveKitState.localVideoTrack else null,
                        seatLabel = "SEAT 1 • -45° L",
                        isConnected = true
                    )
                )
                // Remote participants up to 3 (Firestore + LiveKit fallback)
                val seatLabels = listOf("SEAT 2 • -15° CL", "SEAT 3 • +15° CR", "SEAT 4 • +45° R")
                firestoreRemotes.forEachIndexed { idx, p ->
                    val hasRemoteVideo = p.videoEnabled ||
                        (if (liveKitState.isActive) liveKitState.remoteVideoTracks[p.uid] != null else rtcState.remoteVideoTracks[p.uid] != null)
                    add(
                        ParticipantTileModel(
                            uid = p.uid,
                            name = p.displayName,
                            isMuted = p.audioMuted,
                            videoTrack = if (!liveKitState.isActive && hasRemoteVideo) rtcState.remoteVideoTracks[p.uid] else null,
                            liveKitVideoTrack = if (liveKitState.isActive && hasRemoteVideo) liveKitState.remoteVideoTracks[p.uid] else null,
                            seatLabel = seatLabels.getOrElse(idx) { "SEAT" },
                            isConnected = p.uid in effectiveConnectedPeers || liveKitState.remoteVideoTracks.containsKey(p.uid)
                        )
                    )
                }
                extraLiveKitPeerUids.forEachIndexed { idx, peerUid ->
                    add(
                        ParticipantTileModel(
                            uid = peerUid,
                            name = "Peer ${peerUid.takeLast(4)}",
                            isMuted = false,
                            videoTrack = null,
                            liveKitVideoTrack = if (liveKitState.isActive) liveKitState.remoteVideoTracks[peerUid] else null,
                            seatLabel = seatLabels.getOrElse(firestoreRemotes.size + idx) { "SEAT" },
                            isConnected = true
                        )
                    )
                }
            }

            val hasAnyVideo = slots.any { it.videoTrack != null || it.liveKitVideoTrack != null }
            if (slots.size <= 1 && !hasAnyVideo) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        onClick = { showInviteFriendSheet = true },
                        shape = CircleShape,
                        color = Color(0xFF202C33),
                        modifier = Modifier
                            .size(110.dp)
                            .testTag("call_solo_invite_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PersonAdd,
                                contentDescription = "Invite friends",
                                tint = Color(0xFF00E5C3),
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = callStatusLabel,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ParticipantSlotCard(
                            model = slots.getOrNull(0),
                            eglBase = eglBase,
                            onInitLiveKitRenderer = onInitLiveKitRenderer,
                            isLocal = true,
                            onEmptyInvite = { showQrSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        )
                        ParticipantSlotCard(
                            model = slots.getOrNull(1),
                            eglBase = eglBase,
                            onInitLiveKitRenderer = onInitLiveKitRenderer,
                            isLocal = false,
                            onEmptyInvite = { showQrSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ParticipantSlotCard(
                            model = slots.getOrNull(2),
                            eglBase = eglBase,
                            onInitLiveKitRenderer = onInitLiveKitRenderer,
                            isLocal = false,
                            onEmptyInvite = { showQrSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        )
                        ParticipantSlotCard(
                            model = slots.getOrNull(3),
                            eglBase = eglBase,
                            onInitLiveKitRenderer = onInitLiveKitRenderer,
                            isLocal = false,
                            onEmptyInvite = { showQrSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        )
                    }
                }
            }
        }

        // Bottom Call Controls Bar
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF1F2C34),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onToggleMute,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (callState.localMuted) Color(0xFFDC2626) else Color(0xFF1E293B),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(50.dp)
                        .testTag("call_mute_button")
                ) {
                    Icon(
                        imageVector = if (callState.localMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = if (callState.localMuted) "Unmute microphone" else "Mute microphone"
                    )
                }

                FilledTonalIconButton(
                    onClick = { onToggleVideo(hasCam) },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (callState.localVideoEnabled) Color(0xFF0284C7) else Color(0xFF1E293B),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(50.dp)
                        .testTag("call_video_button")
                ) {
                    Icon(
                        imageVector = if (callState.localVideoEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        contentDescription = "Toggle camera video"
                    )
                }

                FilledTonalIconButton(
                    onClick = onSwitchCamera,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("call_switch_camera_button")
                ) {
                    Icon(Icons.Rounded.Cameraswitch, contentDescription = "Flip camera")
                }

                FilledTonalIconButton(
                    onClick = onToggleSpeaker,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (effectiveSpeakerphoneOn) Color(0xFF0D9488) else Color(0xFF1E293B),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("call_speaker_button")
                ) {
                    Icon(
                        imageVector = if (effectiveSpeakerphoneOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.Hearing,
                        contentDescription = "Toggle speakerphone"
                    )
                }

                FilledTonalIconButton(
                    onClick = { showQrSheet = true },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("call_qr_invite_button")
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = "QR Invite")
                }

                FilledTonalIconButton(
                    onClick = { showInviteFriendSheet = true },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("call_ring_friend_button")
                ) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = "Ring friend")
                }

                FilledIconButton(
                    onClick = onLeaveCall,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = CallDeclineRed,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("call_hangup_button")
                ) {
                    Icon(Icons.Rounded.CallEnd, contentDescription = "Leave call")
                }
            }
        }
    }

    if (showQrSheet) {
        ModalBottomSheet(onDismissRequest = { showQrSheet = false }) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                QrInviteCard(
                    roomCode = roomCode,
                    roomName = room?.roomName ?: "QuadCall Room",
                    callMode = room?.parsedCallMode ?: CallMode.VIDEO,
                    onCopied = { onCopiedToast("Copied room code $roomCode") }
                )
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showInviteFriendSheet) {
        ModalBottomSheet(onDismissRequest = { showInviteFriendSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Ring Friend into Room (Max 4)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (contacts.isEmpty()) {
                    Text(
                        text = "Add friends on the Home tab using their 6-digit Dial Code, or share the QR invite code.",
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
                                    Column {
                                        Text(friend.displayName, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Dial Code ${friend.dialCode}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            onRingContact(friend)
                                            showInviteFriendSheet = false
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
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
}

private data class ParticipantTileModel(
    val uid: String,
    val name: String,
    val isMuted: Boolean,
    val videoTrack: VideoTrack?,
    val liveKitVideoTrack: LiveKitVideoTrack? = null,
    val seatLabel: String,
    val isConnected: Boolean
)

@Composable
private fun ParticipantSlotCard(
    model: ParticipantTileModel?,
    eglBase: EglBase,
    onInitLiveKitRenderer: (LiveKitSurfaceViewRenderer) -> Unit,
    isLocal: Boolean,
    onEmptyInvite: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (model == null) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF0D1628),
            modifier = modifier.border(1.dp, Color(0xFF1E2D4A), RoundedCornerShape(20.dp)),
            onClick = onEmptyInvite
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = "Open slot to invite caller",
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Open Seat",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color(0xFFCBD5E1)
                )
                Text(
                    text = "Tap for QR Invite",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF64748B)
                )
            }
        }
        return
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF101C33))
            .border(
                width = 1.5.dp,
                color = if (model.isConnected) Color(0xFF00E5C3).copy(alpha = 0.55f) else Color(0xFF334155),
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        if (model.liveKitVideoTrack != null) {
            LiveKitVideoView(
                videoTrack = model.liveKitVideoTrack,
                onInitRenderer = onInitLiveKitRenderer,
                mirror = isLocal,
                modifier = Modifier.fillMaxSize()
            )
        } else if (model.videoTrack != null) {
            WebRtcVideoView(
                videoTrack = model.videoTrack,
                eglBase = eglBase,
                mirror = isLocal,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Expressive Voice / Avatar Tile
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0E3A4D),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = model.name.take(1).uppercase(),
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color(0xFF00E5C3),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Spatial Seat Badge Top-Left
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color.Black.copy(alpha = 0.55f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            Text(
                text = model.seatLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF38BDF8),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }

        // Name & Mute Badge Bottom
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color.Black.copy(alpha = 0.65f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (model.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = if (model.isMuted) Color(0xFFF87171) else Color(0xFF00E5C3),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = model.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WebRtcVideoView(
    videoTrack: VideoTrack,
    eglBase: EglBase,
    mirror: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val renderer = remember(eglBase) {
        SurfaceViewRenderer(context).apply {
            init(eglBase.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val renderer = remember {
        LiveKitSurfaceViewRenderer(context).apply {
            onInitRenderer(this)
            setScalingType(livekit.org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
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
