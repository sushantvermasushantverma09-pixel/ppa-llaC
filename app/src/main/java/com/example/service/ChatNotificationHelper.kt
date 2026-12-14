package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object ActiveChatTracker {
    @Volatile
    var isAppForeground: Boolean = false

    @Volatile
    var activeChatPeerUid: String? = null

    fun shouldPostSystemNotification(senderUid: String): Boolean {
        if (!isAppForeground) return true
        return activeChatPeerUid != senderUid
    }
}

object ChatNotificationHelper {
    const val CHANNEL_MESSAGES_ID = "quadcall_chat_messages"
    const val ACTION_OPEN_CHAT = "com.example.action.OPEN_CHAT"
    const val EXTRA_CHAT_PEER_UID = "extra_chat_peer_uid"
    const val EXTRA_CHAT_PEER_NAME = "extra_chat_peer_name"
    const val EXTRA_CHAT_MESSAGE_ID = "extra_chat_message_id"

    private const val MAX_SEEN_IDS = 128
    private val seenMessageIds = LinkedHashSet<String>()
    private val activeHistoryByPeer = HashMap<String, ArrayDeque<Pair<String, Long>>>()

    fun ensureMessageChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_MESSAGES_ID) != null) return
            val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val soundAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val channel = NotificationChannel(
                CHANNEL_MESSAGES_ID,
                context.getString(R.string.notif_channel_messages_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_channel_messages_desc)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                enableLights(true)
                lightColor = 0xFF4CD7F6.toInt()
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 180, 100, 180)
                setShowBadge(true)
                setSound(defaultSound, soundAttrs)
            }
            nm.createNotificationChannel(channel)
        }
    }

    @Synchronized
    fun markMessageSeen(messageId: String): Boolean {
        if (messageId.isBlank()) return true
        if (seenMessageIds.contains(messageId)) return false
        seenMessageIds.add(messageId)
        if (seenMessageIds.size > MAX_SEEN_IDS) {
            val first = seenMessageIds.firstOrNull()
            if (first != null) seenMessageIds.remove(first)
        }
        return true
    }

    @Synchronized
    fun dismissForPeer(context: Context, peerUid: String) {
        activeHistoryByPeer.remove(peerUid)
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.cancel(notificationIdForPeer(peerUid))
        }
    }

    fun showIncomingMessageNotification(
        context: Context,
        messageId: String,
        senderUid: String,
        senderName: String,
        messageText: String,
        notificationsEnabled: Boolean = true,
        timestampMillis: Long = System.currentTimeMillis()
    ) {
        if (!notificationsEnabled) return
        if (senderUid.isBlank() || messageText.isBlank()) return
        if (!ActiveChatTracker.shouldPostSystemNotification(senderUid)) return
        if (!markMessageSeen(messageId)) return

        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        if (!canNotify) return

        ensureMessageChannel(context)
        val cleanName = senderName.trim().ifBlank { "QuadCall User" }.take(60)
        val cleanText = messageText.trim().take(500)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_CHAT
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_CHAT_PEER_UID, senderUid)
            putExtra(EXTRA_CHAT_PEER_NAME, cleanName)
            putExtra(EXTRA_CHAT_MESSAGE_ID, messageId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationIdForPeer(senderUid),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val senderPerson = Person.Builder()
            .setKey(senderUid)
            .setName(cleanName)
            .setImportant(true)
            .build()

        val style = NotificationCompat.MessagingStyle(senderPerson)
        synchronized(this) {
            val queue = activeHistoryByPeer.getOrPut(senderUid) { ArrayDeque() }
            queue.addLast(cleanText to timestampMillis)
            while (queue.size > 5) {
                queue.removeFirst()
            }
            queue.forEach { (body, ts) ->
                style.addMessage(body, ts, senderPerson)
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES_ID)
            .setSmallIcon(R.drawable.ic_call_notification)
            .setContentTitle(cleanName)
            .setContentText(cleanText)
            .setStyle(style)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setColor(0xFF00796B.toInt())
            .addPerson(senderPerson)
            .build()

        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(notificationIdForPeer(senderUid), notification)
        }
    }

    private fun notificationIdForPeer(peerUid: String): Int {
        return 7000 + (peerUid.hashCode() and 0x0FFF)
    }
}
