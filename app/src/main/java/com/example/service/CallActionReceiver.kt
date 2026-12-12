package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MainActivity
import com.example.data.firestore.QuadCallRepository
import com.example.data.model.InviteStatus
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

sealed interface CallNotificationAction {
    data class Answer(val inviteId: String, val roomCode: String, val callMode: String) : CallNotificationAction
    data class Decline(val inviteId: String) : CallNotificationAction
    data object Hangup : CallNotificationAction
}

object CallNotificationBus {
    private val _actions = MutableSharedFlow<CallNotificationAction>(extraBufferCapacity = 8)
    val actions = _actions.asSharedFlow()

    fun emit(action: CallNotificationAction) {
        _actions.tryEmit(action)
    }
}

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val inviteId = intent.getStringExtra(CallNotificationService.EXTRA_INVITE_ID).orEmpty()
        val roomCode = intent.getStringExtra(CallNotificationService.EXTRA_ROOM_CODE).orEmpty()
        val callMode = intent.getStringExtra(CallNotificationService.EXTRA_CALL_MODE) ?: "VIDEO"
        val livekitWsUrl = intent.getStringExtra(CallNotificationService.EXTRA_LIVEKIT_WS_URL).orEmpty()
        val livekitToken = intent.getStringExtra(CallNotificationService.EXTRA_LIVEKIT_TOKEN).orEmpty()

        when (intent.action) {
            CallNotificationService.ACTION_ANSWER_CALL -> {
                CallNotificationService.stopRingtoneAndDismiss(context)
                CallNotificationBus.emit(CallNotificationAction.Answer(inviteId, roomCode, callMode))
                val launchIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    action = CallNotificationService.ACTION_ANSWER_CALL
                    putExtra(CallNotificationService.EXTRA_INVITE_ID, inviteId)
                    putExtra(CallNotificationService.EXTRA_ROOM_CODE, roomCode)
                    putExtra(CallNotificationService.EXTRA_CALL_MODE, callMode)
                    if (livekitWsUrl.isNotBlank()) {
                        putExtra(CallNotificationService.EXTRA_LIVEKIT_WS_URL, livekitWsUrl)
                    }
                    if (livekitToken.isNotBlank()) {
                        putExtra(CallNotificationService.EXTRA_LIVEKIT_TOKEN, livekitToken)
                    }
                }
                context.startActivity(launchIntent)
            }
            CallNotificationService.ACTION_DECLINE_CALL -> {
                CallNotificationService.stopRingtoneAndDismiss(context)
                CallNotificationBus.emit(CallNotificationAction.Decline(inviteId))
                if (inviteId.isNotBlank() && !inviteId.startsWith("test_")) {
                    val pendingResult = goAsync()
                    val appContext = context.applicationContext
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        try {
                            if (FirebaseApp.getApps(appContext).isNotEmpty() && Firebase.auth.currentUser != null) {
                                QuadCallRepository(appContext).respondToInvite(inviteId, InviteStatus.DECLINED)
                            }
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }
            }
            CallNotificationService.ACTION_HANGUP_CALL -> {
                CallNotificationService.stopService(context)
                CallNotificationBus.emit(CallNotificationAction.Hangup)
            }
        }
    }
}
