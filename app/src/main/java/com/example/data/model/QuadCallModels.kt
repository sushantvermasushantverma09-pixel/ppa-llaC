package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT;

    companion object {
        fun fromString(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class CallMode {
    VOICE,
    VIDEO;

    companion object {
        fun fromString(raw: String?): CallMode =
            entries.firstOrNull { it.name == raw } ?: VIDEO
    }
}

enum class RoomStatus {
    ACTIVE,
    ENDED;

    companion object {
        fun fromString(raw: String?): RoomStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class NetworkQuality(val label: String, val targetBitrateBps: Int, val maxFps: Int) {
    EXCELLENT("HD • 720p", 1_400_000, 30),
    GOOD("Adaptive • 480p", 650_000, 24),
    LOW_DATA("Low-Data • 240p", 180_000, 15);

    companion object {
        fun fromString(raw: String?): NetworkQuality =
            entries.firstOrNull { it.name == raw } ?: GOOD
    }
}

enum class SignalType {
    OFFER,
    ANSWER,
    ICE;

    companion object {
        fun fromString(raw: String?): SignalType =
            entries.firstOrNull { it.name == raw } ?: ICE
    }
}

enum class InviteStatus {
    RINGING,
    ACCEPTED,
    DECLINED,
    CANCELLED,
    ENDED;

    companion object {
        fun fromString(raw: String?): InviteStatus =
            entries.firstOrNull { it.name == raw } ?: RINGING
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val aiNoiseCancellation: Boolean = true,
    val autoGainControl: Boolean = true,
    val opusCodecEnabled: Boolean = true,
    val spatialAudio: Boolean = true,
    val lowDataMode: Boolean = false,
    val highVolumeRingtoneOverride: Boolean = true,
    val vibrateOnIncoming: Boolean = true,
    val messageNotificationsEnabled: Boolean = true,
    val callJoinLeaveSoundsEnabled: Boolean = true,
    val settingsLocked: Boolean = false,
    val chatWallpaperUri: String? = null,
    val chatMusicUri: String? = null,
    val backgroundSetupPromptShown: Boolean = false,
    val verifiedGoogleOtpSessionKey: String? = null
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val uid: String = "",
    val displayName: String = "",
    val name: String = "",
    val email: String? = null,
    val dialCode: String = "",
    val photoUrl: String? = null,
    val phoneNumber: String? = null,
    val phoneHash: String? = null,
    val fcmToken: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ContactEntry(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val contactUid: String = "",
    val displayName: String = "",
    val dialCode: String = "",
    val speedDialSlot: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DialCodeMapping(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val displayName: String = "",
    val dialCode: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PhoneHashMapping(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val displayName: String = "",
    val dialCode: String = "",
    val phoneHash: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class PhonebookContact(
    val contactId: String,
    val displayName: String,
    val displayPhone: String,
    val normalizedE164: String,
    val phoneHash: String,
    val hasWhatsApp: Boolean
)

data class SyncedContactItem(
    val phonebook: PhonebookContact,
    val matchedUser: PhoneHashMapping? = null
) {
    val isOnQuadCall: Boolean get() = matchedUser != null
}

enum class ContactsFilter {
    ALL,
    ON_QUADCALL,
    WHATSAPP,
    INVITE
}

data class PendingWhatsAppInvite(
    val contact: PhonebookContact,
    val roomCode: String,
    val roomName: String,
    val callMode: CallMode = CallMode.VIDEO,
    val isRoomReady: Boolean = false,
    val isBusy: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class CallRoom(
    @DocumentId val id: String = "",
    val hostUid: String = "",
    val roomName: String = "",
    val roomCode: String = "",
    val callMode: String = CallMode.VIDEO.name,
    val status: String = RoomStatus.ACTIVE.name,
    val participantUids: List<String> = emptyList(),
    val maxParticipants: Long = 4L,
    val lowDataMode: Boolean = false,
    val noiseCancellationEnabled: Boolean = true,
    val spatialAudioEnabled: Boolean = true,
    val e2eeFingerprint: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val parsedCallMode: CallMode get() = CallMode.fromString(callMode)
    val parsedStatus: RoomStatus get() = RoomStatus.fromString(status)
}

@Keep
@IgnoreExtraProperties
data class RoomParticipant(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val audioMuted: Boolean = false,
    val videoEnabled: Boolean = true,
    val spatialSlot: Long = 0L,
    val noiseCancellationActive: Boolean = true,
    val networkQuality: String = NetworkQuality.GOOD.name,
    val joinedAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val parsedNetworkQuality: NetworkQuality get() = NetworkQuality.fromString(networkQuality)
}

@Keep
@IgnoreExtraProperties
data class WebRtcSignal(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val toUid: String = "",
    val signalType: String = SignalType.ICE.name,
    val payload: String = "",
    val sdpMid: String? = null,
    val sdpMLineIndex: Long? = null,
    val createdAt: Timestamp? = null
) {
    val parsedType: SignalType get() = SignalType.fromString(signalType)
}

@Keep
@IgnoreExtraProperties
data class CallInvite(
    @DocumentId val id: String = "",
    val callerUid: String = "",
    val callerName: String = "",
    val calleeUid: String = "",
    val calleeName: String? = null,
    val roomId: String = "",
    val roomName: String = "",
    val callMode: String = CallMode.VIDEO.name,
    val status: String = InviteStatus.RINGING.name,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val parsedCallMode: CallMode get() = CallMode.fromString(callMode)
    val parsedStatus: InviteStatus get() = InviteStatus.fromString(status)
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderUid: String = "",
    val recipientUid: String = "",
    val participantUids: List<String> = emptyList(),
    val text: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MessageAlert(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val messageId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val recipientUid: String = "",
    val text: String = "",
    val createdAt: Timestamp? = null
)

enum class CallHistoryDirection {
    INCOMING,
    OUTGOING,
    MISSED
}

data class CallHistoryItem(
    val id: String,
    val peerUid: String,
    val peerName: String,
    val direction: CallHistoryDirection,
    val callMode: CallMode,
    val timestampMillis: Long,
    val roomId: String,
    val inviteStatus: InviteStatus
)

@Keep
@IgnoreExtraProperties
data class EmailOtpChallenge(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val deliveryMode: String = "CLOUD_FUNCTION",
    val status: String = "PENDING",
    val otpHash: String = "",
    val otpSalt: String = "",
    val attempts: Long = 0L,
    val maxAttempts: Long = 5L,
    val expiresAtMillis: Long = 0L,
    val errorMessage: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserSettings(
    val userId: String = "",
    val themeMode: String = ThemeMode.DARK.name,
    val aiNoiseCancellation: Boolean = true,
    val autoGainControl: Boolean = true,
    val opusCodecEnabled: Boolean = true,
    val spatialAudio: Boolean = true,
    val lowDataMode: Boolean = false,
    val highVolumeRingtoneOverride: Boolean = true,
    val vibrateOnIncoming: Boolean = true,
    val messageNotificationsEnabled: Boolean = true,
    val callJoinLeaveSoundsEnabled: Boolean = true,
    val settingsLocked: Boolean = false,
    val chatWallpaperUri: String? = null,
    val chatMusicUri: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toAppPreferences(
        backgroundSetupPromptShown: Boolean = false,
        verifiedGoogleOtpSessionKey: String? = null
    ): AppPreferences = AppPreferences(
        themeMode = ThemeMode.fromString(themeMode),
        aiNoiseCancellation = aiNoiseCancellation,
        autoGainControl = autoGainControl,
        opusCodecEnabled = opusCodecEnabled,
        spatialAudio = spatialAudio,
        lowDataMode = lowDataMode,
        highVolumeRingtoneOverride = highVolumeRingtoneOverride,
        vibrateOnIncoming = vibrateOnIncoming,
        messageNotificationsEnabled = messageNotificationsEnabled,
        callJoinLeaveSoundsEnabled = callJoinLeaveSoundsEnabled,
        settingsLocked = settingsLocked,
        chatWallpaperUri = chatWallpaperUri?.takeIf { it.isNotBlank() },
        chatMusicUri = chatMusicUri?.takeIf { it.isNotBlank() },
        backgroundSetupPromptShown = backgroundSetupPromptShown,
        verifiedGoogleOtpSessionKey = verifiedGoogleOtpSessionKey
    )
}



