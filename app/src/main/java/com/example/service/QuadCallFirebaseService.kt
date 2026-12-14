package com.example.service

import android.content.Context
import android.os.PowerManager
import android.util.Log
import com.example.data.firestore.QuadCallRepository
import com.example.data.preferences.UserPreferencesRepository
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

sealed interface FcmCallEvent {
    data class IncomingCall(
        val inviteId: String,
        val callerName: String,
        val roomCode: String,
        val roomName: String,
        val callMode: String,
        val livekitWsUrl: String,
        val livekitToken: String
    ) : FcmCallEvent

    data class CancelCall(
        val inviteId: String,
        val roomCode: String
    ) : FcmCallEvent

    data class ChatMessage(
        val chatId: String,
        val messageId: String,
        val senderUid: String,
        val senderName: String,
        val messageText: String
    ) : FcmCallEvent
}

object FcmCallPayloadParser {

    fun parse(data: Map<String, String>): FcmCallEvent? {
        if (data.isEmpty()) return null
        return when (data["type"]?.trim()?.lowercase()) {
            "incoming_call" -> {
                val callerName = data["caller_name"]?.trim()?.takeIf { it.isNotEmpty() } ?: "Group Call"
                val roomCode = sequenceOf(data["room_code"], data["room_id"])
                    .mapNotNull { it?.trim() }
                    .firstOrNull { it.length == 6 && it.all(Char::isDigit) }
                    .orEmpty()
                val inviteId = data["invite_id"]?.trim().orEmpty()
                val roomName = data["room_name"]?.trim()?.takeIf { it.isNotEmpty() } ?: callerName
                val callMode = when {
                    data["is_video"]?.equals("true", ignoreCase = true) == true -> "VIDEO"
                    data["call_mode"]?.equals("VIDEO", ignoreCase = true) == true -> "VIDEO"
                    else -> "VOICE"
                }
                val livekitWsUrl = data["livekit_ws_url"]?.trim().orEmpty()
                val livekitToken = data["livekit_token"]?.trim().orEmpty()

                FcmCallEvent.IncomingCall(
                    inviteId = inviteId,
                    callerName = callerName,
                    roomCode = roomCode,
                    roomName = roomName,
                    callMode = callMode,
                    livekitWsUrl = livekitWsUrl,
                    livekitToken = livekitToken
                )
            }

            "cancel_call" -> {
                FcmCallEvent.CancelCall(
                    inviteId = data["invite_id"]?.trim().orEmpty(),
                    roomCode = data["room_code"]?.trim().orEmpty()
                )
            }

            "chat_message" -> {
                val senderUid = data["sender_uid"]?.trim().orEmpty()
                val messageText = data["message_text"]?.trim().orEmpty()
                if (senderUid.isEmpty() || messageText.isEmpty()) return null
                FcmCallEvent.ChatMessage(
                    chatId = data["chat_id"]?.trim().orEmpty(),
                    messageId = data["message_id"]?.trim().orEmpty(),
                    senderUid = senderUid,
                    senderName = data["sender_name"]?.trim()?.takeIf { it.isNotEmpty() } ?: "QuadCall Message",
                    messageText = messageText
                )
            }

            else -> null
        }
    }
}

class QuadCallFirebaseService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Suppress("DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "FCM registration token refreshed (length=${token.length})")
        if (token.isBlank()) return
        serviceScope.launch {
            runCatching {
                val context = applicationContext
                if (FirebaseApp.getApps(context).isEmpty()) {
                    FirebaseApp.initializeApp(context)
                }
                if (FirebaseApp.getApps(context).isNotEmpty() && Firebase.auth.currentUser != null) {
                    QuadCallRepository(context).updateFcmToken(token)
                }
            }.onFailure { err ->
                Log.w(TAG, "Deferred FCM token sync until next sign-in: ${err.localizedMessage}")
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        if (FirebaseApp.getApps(applicationContext).isEmpty()) {
            runCatching { FirebaseApp.initializeApp(applicationContext) }
        }
        when (val event = FcmCallPayloadParser.parse(remoteMessage.data)) {
            is FcmCallEvent.IncomingCall -> {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                val wakeLock = runCatching {
                    pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "QuadCall:IncomingFcmWakeLock")
                }.getOrNull()
                runCatching { wakeLock?.acquire(10_000L) }

                try {
                    val prefs = runCatching {
                        val activeUid = Firebase.auth.currentUser?.uid
                        runBlocking(Dispatchers.IO) {
                            UserPreferencesRepository(applicationContext)
                                .preferencesFlowForUser(activeUid)
                                .firstOrNull()
                        }
                    }.getOrNull()

                    CallNotificationService.startIncomingCallAlert(
                        context = this,
                        inviteId = event.inviteId,
                        callerName = event.callerName,
                        roomCode = event.roomCode,
                        roomName = event.roomName,
                        callMode = event.callMode,
                        highVolumeOverride = prefs?.highVolumeRingtoneOverride ?: true,
                        vibrate = prefs?.vibrateOnIncoming ?: true,
                        livekitWsUrl = event.livekitWsUrl,
                        livekitToken = event.livekitToken
                    )
                } finally {
                    runCatching {
                        if (wakeLock?.isHeld == true) wakeLock.release()
                    }
                }
            }

            is FcmCallEvent.CancelCall -> {
                CallNotificationService.stopRingtoneAndDismiss(this)
            }

            is FcmCallEvent.ChatMessage -> {
                val prefs = runCatching {
                    val activeUid = Firebase.auth.currentUser?.uid
                    runBlocking(Dispatchers.IO) {
                        UserPreferencesRepository(applicationContext)
                            .preferencesFlowForUser(activeUid)
                            .firstOrNull()
                    }
                }.getOrNull()

                ChatNotificationHelper.showIncomingMessageNotification(
                    context = this,
                    messageId = event.messageId,
                    senderUid = event.senderUid,
                    senderName = event.senderName,
                    messageText = event.messageText,
                    notificationsEnabled = prefs?.messageNotificationsEnabled ?: true
                )
            }

            null -> Unit
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "QuadCallFCM"
    }
}
