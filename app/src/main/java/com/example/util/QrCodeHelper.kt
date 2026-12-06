package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import com.example.data.model.CallMode
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

data class ParsedQrInvite(
    val roomCode: String,
    val callMode: CallMode? = null
)

object QrCodeHelper {
    fun buildInviteUri(roomCode: String, callMode: CallMode): String {
        return "quadcall://room/$roomCode?mode=${callMode.name}"
    }

    fun buildWebInviteLink(roomCode: String, callMode: CallMode): String {
        return "https://quadcall.app/room/$roomCode?mode=${callMode.name}"
    }

    fun parseInvitePayload(raw: String): ParsedQrInvite? {
        val trimmed = raw.trim()
        if (trimmed.matches(Regex("^[0-9]{6}$"))) {
            return ParsedQrInvite(roomCode = trimmed)
        }
        return try {
            val uri = trimmed.toUri()
            val isQuadDeepLink = uri.scheme == "quadcall" && uri.host == "room"
            val isWebInviteLink = (uri.scheme == "https" || uri.scheme == "http") &&
                uri.host == "quadcall.app" &&
                uri.path?.startsWith("/room") == true
            if (isQuadDeepLink || isWebInviteLink) {
                val code = uri.lastPathSegment?.filter { it.isDigit() } ?: return null
                if (code.length != 6) return null
                val mode = uri.getQueryParameter("mode")?.let { CallMode.fromString(it) }
                ParsedQrInvite(roomCode = code, callMode = mode)
            } else {
                val fallback = Regex("([0-9]{6})").find(trimmed)?.groupValues?.getOrNull(1)
                fallback?.let { ParsedQrInvite(roomCode = it) }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bitmap = createBitmap(sizePx, sizePx)
            val darkColor = "#071324".toColorInt()
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bitmap[x, y] = if (matrix[x, y]) darkColor else Color.WHITE
                }
            }
            bitmap
        } catch (_: Exception) {
            null
        }
    }
}
