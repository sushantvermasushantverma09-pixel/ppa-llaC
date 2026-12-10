package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.example.data.model.CallMode
import java.io.File
import java.io.FileOutputStream

object WhatsAppInviteHelper {

    private const val WHATSAPP_PACKAGE = "com.whatsapp"
    private const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

    fun buildAppInviteMessage(inviterName: String): String {
        val cleanInviter = inviterName.trim().ifBlank { "Your friend" }
        return "$cleanInviter invited you to QuadCall — end-to-end encrypted HD voice & video calls with AI noise cancellation! Join here: https://quadcall.app/invite"
    }

    fun inviteContactToAppOnWhatsApp(
        context: Context,
        phoneE164: String,
        inviterName: String
    ): Boolean {
        val message = buildAppInviteMessage(inviterName)
        return openWhatsAppDirectChat(context, phoneE164, message)
    }

    fun buildInviteMessage(
        inviterName: String,
        inviterDialCode: String,
        roomCode: String,
        callMode: CallMode
    ): String {
        val webLink = QrCodeHelper.buildWebInviteLink(roomCode, callMode)
        val deepLink = QrCodeHelper.buildInviteUri(roomCode, callMode)
        val modeLabel = if (callMode == CallMode.VIDEO) "Video" else "Voice"
        return buildString {
            append("$inviterName invited you to an encrypted 4-person $modeLabel call on QuadCall!\n\n")
            append("Join Room Code: $roomCode\n")
            append("Tap to Join: $webLink\n")
            append("App Direct Link: $deepLink\n")
            if (inviterDialCode.length == 6) {
                append("My QuadCall Dial Code: $inviterDialCode")
            }
        }
    }

    fun openWhatsAppDirectChat(
        context: Context,
        phoneE164: String,
        message: String
    ): Boolean {
        val digits = phoneE164.filter { it.isDigit() }
        if (digits.length < 7) return openWhatsAppTextShare(context, message)

        val apiUri = (
            "https://api.whatsapp.com/send?phone=${Uri.encode(digits)}&text=${Uri.encode(message)}"
        ).toUri()
        val installedPkg = resolveInstalledWhatsAppPackage(context)
        if (installedPkg != null) {
            val targeted = Intent(Intent.ACTION_VIEW, apiUri).apply {
                setPackage(installedPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(targeted) }.isSuccess) {
                return true
            }
        }

        val browserFallback = Intent(Intent.ACTION_VIEW, apiUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(browserFallback) }.isSuccess ||
            openWhatsAppTextShare(context, message)
    }

    fun openWhatsAppTextShare(context: Context, message: String): Boolean {
        val installedPkg = resolveInstalledWhatsAppPackage(context)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
            if (installedPkg != null) setPackage(installedPkg)
        }
        return if (installedPkg != null) {
            runCatching { context.startActivity(sendIntent) }.isSuccess
        } else {
            runCatching {
                context.startActivity(Intent.createChooser(sendIntent, "Send QuadCall Invite"))
            }.isSuccess
        }
    }

    fun shareQrInviteToWhatsApp(
        context: Context,
        roomCode: String,
        callMode: CallMode,
        message: String
    ): Boolean {
        val qrContent = QrCodeHelper.buildWebInviteLink(roomCode, callMode)
        val bitmap = QrCodeHelper.generateQrBitmap(qrContent, 640)
            ?: return openWhatsAppTextShare(context, message)

        val uri = saveQrBitmapToCache(context, bitmap, roomCode)
            ?: return openWhatsAppTextShare(context, message)

        val installedPkg = resolveInstalledWhatsAppPackage(context)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, message)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (installedPkg != null) setPackage(installedPkg)
        }

        return if (installedPkg != null) {
            runCatching { context.startActivity(shareIntent) }.isSuccess
        } else {
            runCatching {
                context.startActivity(Intent.createChooser(shareIntent, "Share QuadCall QR Invite"))
            }.isSuccess
        }
    }

    private fun saveQrBitmapToCache(context: Context, bitmap: Bitmap, roomCode: String): Uri? {
        return runCatching {
            val dir = File(context.cacheDir, "qr_invites").apply { mkdirs() }
            val file = File(dir, "quadcall_invite_$roomCode.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }.getOrNull()
    }

    fun resolveInstalledWhatsAppPackage(context: Context): String? {
        val pm = context.packageManager
        return listOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE).firstOrNull { pkg ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
            }.isSuccess
        }
    }
}
