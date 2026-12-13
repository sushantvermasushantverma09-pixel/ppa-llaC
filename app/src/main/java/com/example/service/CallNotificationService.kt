package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.rtc.LiveKitConfig
import com.example.rtc.RingtoneController

class CallNotificationService : Service() {

    private lateinit var ringtoneController: RingtoneController

    override fun onCreate() {
        super.onCreate()
        ringtoneController = RingtoneController(this)
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_INCOMING -> {
                val inviteId = intent.getStringExtra(EXTRA_INVITE_ID).orEmpty()
                val callerName = intent.getStringExtra(EXTRA_CALLER_NAME) ?: "Friend"
                val roomCode = intent.getStringExtra(EXTRA_ROOM_CODE).orEmpty()
                val roomName = intent.getStringExtra(EXTRA_ROOM_NAME) ?: "4-Person Room"
                val callMode = intent.getStringExtra(EXTRA_CALL_MODE) ?: "VIDEO"
                val livekitWsUrl = intent.getStringExtra(EXTRA_LIVEKIT_WS_URL).orEmpty()
                val livekitToken = intent.getStringExtra(EXTRA_LIVEKIT_TOKEN).orEmpty()
                val highVolume = intent.getBooleanExtra(EXTRA_HIGH_VOLUME, true)
                val vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true)

                val notification = buildIncomingCallNotification(
                    inviteId = inviteId,
                    callerName = callerName,
                    roomCode = roomCode,
                    roomName = roomName,
                    callMode = callMode,
                    livekitWsUrl = livekitWsUrl,
                    livekitToken = livekitToken
                )
                startForegroundSafe(notification, includeCaptureTypes = false)
                ringtoneController.startRinging(highVolumeOverride = highVolume, vibrate = vibrate)
            }
            ACTION_START_ONGOING -> {
                RingtoneController.stopAllActiveRinging()
                ringtoneController.stopRinging()
                val roomCode = intent.getStringExtra(EXTRA_ROOM_CODE).orEmpty()
                val roomName = intent.getStringExtra(EXTRA_ROOM_NAME) ?: "4-Person Room"
                val requestedTransport = intent.getStringExtra(EXTRA_TRANSPORT_LABEL)
                val transportLabel = requestedTransport ?: if (LiveKitConfig.fromBuildConfig().isReady) {
                    "LiveKit Cloud TLS"
                } else {
                    "E2EE 4-Person Mesh"
                }
                val notification = buildOngoingCallNotification(roomCode, roomName, transportLabel)
                startForegroundSafe(notification, includeCaptureTypes = true)
            }
            ACTION_STOP_RINGTONE,
            ACTION_STOP_SERVICE,
            ACTION_DECLINE_CALL -> {
                RingtoneController.stopAllActiveRinging()
                ringtoneController.stopRinging()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> {
                RingtoneController.stopAllActiveRinging()
                ringtoneController.stopRinging()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundSafe(notification: Notification, includeCaptureTypes: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            if (includeCaptureTypes && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val hasMic = ContextCompat.checkSelfPermission(
                    this, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                val hasCam = ContextCompat.checkSelfPermission(
                    this, Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    serviceType = serviceType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                if (hasCam) {
                    serviceType = serviceType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                }
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildIncomingCallNotification(
        inviteId: String,
        callerName: String,
        roomCode: String,
        roomName: String,
        callMode: String,
        livekitWsUrl: String = "",
        livekitToken: String = ""
    ): Notification = createIncomingCallNotification(
        context = this,
        inviteId = inviteId,
        callerName = callerName,
        roomCode = roomCode,
        roomName = roomName,
        callMode = callMode,
        livekitWsUrl = livekitWsUrl,
        livekitToken = livekitToken
    )

    private fun buildOngoingCallNotification(
        roomCode: String,
        roomName: String,
        transportLabel: String
    ): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            200,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_ROOM_CODE, roomCode)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hangupIntent = PendingIntent.getBroadcast(
            this,
            201,
            Intent(this, CallActionReceiver::class.java).apply {
                action = ACTION_HANGUP_CALL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val roomPerson = Person.Builder()
            .setName("$roomName (#$roomCode)")
            .setImportant(true)
            .build()

        return NotificationCompat.Builder(this, CHANNEL_ONGOING_ID)
            .setSmallIcon(R.drawable.ic_call_notification)
            .setContentTitle("QuadCall Encrypted Session")
            .setContentText("$transportLabel • Room #$roomCode • Screen Share Locked")
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setColorized(true)
            .setColor(0xFF00796B.toInt())
            .setStyle(NotificationCompat.CallStyle.forOngoingCall(roomPerson, hangupIntent))
            .addPerson(roomPerson)
            .build()
    }

    override fun onDestroy() {
        ringtoneController.stopRinging()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_INCOMING_ID = "quadcall_incoming_calls"
        const val CHANNEL_ONGOING_ID = "quadcall_ongoing_calls"
        const val NOTIFICATION_ID = 4091

        const val ACTION_START_INCOMING = "com.example.action.START_INCOMING"
        const val ACTION_START_ONGOING = "com.example.action.START_ONGOING"
        const val ACTION_STOP_RINGTONE = "com.example.action.STOP_RINGTONE"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_SERVICE"

        const val ACTION_ANSWER_CALL = "com.example.action.ANSWER_CALL"
        const val ACTION_DECLINE_CALL = "com.example.action.DECLINE_CALL"
        const val ACTION_HANGUP_CALL = "com.example.action.HANGUP_CALL"
        const val ACTION_SHOW_INCOMING_UI = "com.example.action.SHOW_INCOMING_UI"

        const val EXTRA_INVITE_ID = "extra_invite_id"
        const val EXTRA_CALLER_NAME = "extra_caller_name"
        const val EXTRA_ROOM_CODE = "extra_room_code"
        const val EXTRA_ROOM_NAME = "extra_room_name"
        const val EXTRA_CALL_MODE = "extra_call_mode"
        const val EXTRA_HIGH_VOLUME = "extra_high_volume"
        const val EXTRA_VIBRATE = "extra_vibrate"
        const val EXTRA_TRANSPORT_LABEL = "extra_transport_label"
        const val EXTRA_LIVEKIT_WS_URL = "extra_livekit_ws_url"
        const val EXTRA_LIVEKIT_TOKEN = "extra_livekit_token"

        private fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                val incomingChannel = NotificationChannel(
                    CHANNEL_INCOMING_ID,
                    context.getString(R.string.notif_channel_incoming_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.notif_channel_incoming_desc)
                    setSound(null, null) // Custom RingtoneController manages high-volume override audio
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                val ongoingChannel = NotificationChannel(
                    CHANNEL_ONGOING_ID,
                    context.getString(R.string.notif_channel_ongoing_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_ongoing_desc)
                }
                nm.createNotificationChannel(incomingChannel)
                nm.createNotificationChannel(ongoingChannel)
            }
        }

        private fun createIncomingCallNotification(
            context: Context,
            inviteId: String,
            callerName: String,
            roomCode: String,
            roomName: String,
            callMode: String,
            livekitWsUrl: String = "",
            livekitToken: String = ""
        ): Notification {
            ensureChannels(context)
            val contentIntent = PendingIntent.getActivity(
                context,
                100,
                Intent(context, MainActivity::class.java).apply {
                    action = ACTION_SHOW_INCOMING_UI
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_INVITE_ID, inviteId)
                    putExtra(EXTRA_CALLER_NAME, callerName)
                    putExtra(EXTRA_ROOM_CODE, roomCode)
                    putExtra(EXTRA_ROOM_NAME, roomName)
                    putExtra(EXTRA_CALL_MODE, callMode)
                    if (livekitWsUrl.isNotBlank()) putExtra(EXTRA_LIVEKIT_WS_URL, livekitWsUrl)
                    if (livekitToken.isNotBlank()) putExtra(EXTRA_LIVEKIT_TOKEN, livekitToken)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val fullScreenPendingIntent = PendingIntent.getActivity(
                context,
                103,
                Intent(context, MainActivity::class.java).apply {
                    action = ACTION_SHOW_INCOMING_UI
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_INVITE_ID, inviteId)
                    putExtra(EXTRA_CALLER_NAME, callerName)
                    putExtra(EXTRA_ROOM_CODE, roomCode)
                    putExtra(EXTRA_ROOM_NAME, roomName)
                    putExtra(EXTRA_CALL_MODE, callMode)
                    if (livekitWsUrl.isNotBlank()) putExtra(EXTRA_LIVEKIT_WS_URL, livekitWsUrl)
                    if (livekitToken.isNotBlank()) putExtra(EXTRA_LIVEKIT_TOKEN, livekitToken)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val answerIntent = PendingIntent.getBroadcast(
                context,
                101,
                Intent(context, CallActionReceiver::class.java).apply {
                    action = ACTION_ANSWER_CALL
                    putExtra(EXTRA_INVITE_ID, inviteId)
                    putExtra(EXTRA_ROOM_CODE, roomCode)
                    putExtra(EXTRA_CALL_MODE, callMode)
                    if (livekitWsUrl.isNotBlank()) putExtra(EXTRA_LIVEKIT_WS_URL, livekitWsUrl)
                    if (livekitToken.isNotBlank()) putExtra(EXTRA_LIVEKIT_TOKEN, livekitToken)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val declineIntent = PendingIntent.getBroadcast(
                context,
                102,
                Intent(context, CallActionReceiver::class.java).apply {
                    action = ACTION_DECLINE_CALL
                    putExtra(EXTRA_INVITE_ID, inviteId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val callerPerson = Person.Builder()
                .setName("$callerName • $roomName (4-Person E2EE)")
                .setImportant(true)
                .build()

            return NotificationCompat.Builder(context, CHANNEL_INCOMING_ID)
                .setSmallIcon(R.drawable.ic_call_notification)
                .setContentTitle(context.getString(R.string.incoming_call_banner_title))
                .setContentText("$callerName • $callMode Call (E2EE)")
                .setContentIntent(contentIntent)
                .setFullScreenIntent(fullScreenPendingIntent, true)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setAutoCancel(true)
                .setOngoing(true)
                .setColorized(true)
                .setColor(0xFF0C5460.toInt())
                .setStyle(
                    NotificationCompat.CallStyle.forIncomingCall(
                        callerPerson,
                        declineIntent,
                        answerIntent
                    )
                )
                .addPerson(callerPerson)
                .build()
        }

        fun startIncomingCallAlert(
            context: Context,
            inviteId: String,
            callerName: String,
            roomCode: String,
            roomName: String,
            callMode: String,
            highVolumeOverride: Boolean,
            vibrate: Boolean,
            livekitWsUrl: String = "",
            livekitToken: String = ""
        ) {
            ensureChannels(context)
            val intent = Intent(context, CallNotificationService::class.java).apply {
                action = ACTION_START_INCOMING
                putExtra(EXTRA_INVITE_ID, inviteId)
                putExtra(EXTRA_CALLER_NAME, callerName)
                putExtra(EXTRA_ROOM_CODE, roomCode)
                putExtra(EXTRA_ROOM_NAME, roomName)
                putExtra(EXTRA_CALL_MODE, callMode)
                putExtra(EXTRA_HIGH_VOLUME, highVolumeOverride)
                putExtra(EXTRA_VIBRATE, vibrate)
                if (livekitWsUrl.isNotBlank()) putExtra(EXTRA_LIVEKIT_WS_URL, livekitWsUrl)
                if (livekitToken.isNotBlank()) putExtra(EXTRA_LIVEKIT_TOKEN, livekitToken)
            }
            val started = runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.isSuccess
            if (!started) {
                val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                if (canNotify) {
                    runCatching {
                        val nm = context.getSystemService(NotificationManager::class.java)
                        val fallbackNotification = createIncomingCallNotification(
                            context = context,
                            inviteId = inviteId,
                            callerName = callerName,
                            roomCode = roomCode,
                            roomName = roomName,
                            callMode = callMode,
                            livekitWsUrl = livekitWsUrl,
                            livekitToken = livekitToken
                        )
                        nm?.notify(NOTIFICATION_ID, fallbackNotification)
                    }
                }
            }
        }

        fun startOngoingCall(
            context: Context,
            roomCode: String,
            roomName: String,
            transportLabel: String? = null
        ) {
            val intent = Intent(context, CallNotificationService::class.java).apply {
                action = ACTION_START_ONGOING
                putExtra(EXTRA_ROOM_CODE, roomCode)
                putExtra(EXTRA_ROOM_NAME, roomName)
                if (!transportLabel.isNullOrBlank()) {
                    putExtra(EXTRA_TRANSPORT_LABEL, transportLabel)
                }
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stopRingtoneAndDismiss(context: Context) {
            RingtoneController.stopAllActiveRinging()
            val intent = Intent(context, CallNotificationService::class.java)
            runCatching {
                context.stopService(intent)
            }
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIFICATION_ID)
            }
        }

        fun stopService(context: Context) {
            stopRingtoneAndDismiss(context)
        }
    }
}
