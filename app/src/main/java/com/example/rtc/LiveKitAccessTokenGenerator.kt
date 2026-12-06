package com.example.rtc

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

object LiveKitAccessTokenGenerator {

    private const val HMAC_SHA256_ALGORITHM = "HmacSHA256"
    private const val DEFAULT_TTL_SECONDS = 7200L

    fun createRoomToken(
        config: LiveKitRuntimeConfig,
        roomCode: String,
        participantUid: String,
        participantName: String,
        ttlSeconds: Long = DEFAULT_TTL_SECONDS,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): String {
        val cleanRoom = roomCode.trim()
        val cleanUid = participantUid.trim()
        require(cleanRoom.isNotBlank()) { "Room identifier cannot be blank" }
        require(cleanUid.isNotBlank()) { "Participant UID cannot be blank" }
        require(ttlSeconds in 60L..86400L) { "Token TTL must be between 60s and 24h" }

        val liveKitRoomName = if (cleanRoom.startsWith("quadcall-")) cleanRoom else "quadcall-$cleanRoom"
        val cleanName = participantName.trim().ifBlank { "QuadCall User" }.take(64)

        val headerJson = buildJsonObject {
            put("alg", "HS256")
            put("typ", "JWT")
        }.toString()

        val payloadJson = buildJsonObject {
            put("iss", config.apiKey)
            put("sub", cleanUid)
            put("name", cleanName)
            put("nbf", nowEpochSeconds)
            put("exp", nowEpochSeconds + ttlSeconds)
            putJsonObject("video") {
                put("room", liveKitRoomName)
                put("roomJoin", true)
                put("canPublish", true)
                put("canSubscribe", true)
                put("canPublishData", true)
                putJsonArray("canPublishSources") {
                    add(JsonPrimitive("camera"))
                    add(JsonPrimitive("microphone"))
                }
            }
        }.toString()

        val encodedHeader = base64UrlEncode(headerJson.toByteArray(Charsets.UTF_8))
        val encodedPayload = base64UrlEncode(payloadJson.toByteArray(Charsets.UTF_8))
        val signingInput = "$encodedHeader.$encodedPayload"

        val mac = Mac.getInstance(HMAC_SHA256_ALGORITHM)
        mac.init(SecretKeySpec(config.apiSecret.toByteArray(Charsets.UTF_8), HMAC_SHA256_ALGORITHM))
        val signature = mac.doFinal(signingInput.toByteArray(Charsets.UTF_8))
        val encodedSignature = base64UrlEncode(signature)

        return "$signingInput.$encodedSignature"
    }

    internal fun base64UrlEncode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val out = StringBuilder((bytes.size * 4 + 2) / 3)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(alphabet[(triple ushr 18) and 0x3F])
            out.append(alphabet[(triple ushr 12) and 0x3F])
            if (hasB1) out.append(alphabet[(triple ushr 6) and 0x3F])
            if (hasB2) out.append(alphabet[triple and 0x3F])
            i += 3
        }
        return out.toString()
    }
}
