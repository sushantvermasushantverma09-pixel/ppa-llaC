package com.example.ui.auth

import com.example.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class SendGridRuntimeConfig(
    val apiKey: String,
    val fromEmail: String,
    val fromName: String = EmailOtpConfig.SENDGRID_FROM_NAME
) {
    override fun toString(): String =
        "SendGridRuntimeConfig(fromEmail=$fromEmail, fromName=$fromName, apiKey=***)"
}

sealed interface SendGridConfigStatus {
    data class Ready(val config: SendGridRuntimeConfig) : SendGridConfigStatus
    data class MissingOrPlaceholder(val reason: String) : SendGridConfigStatus
}

object EmailOtpConfig {

    const val SENDGRID_ENDPOINT = "https://api.sendgrid.com/v3/mail/send"
    const val SENDGRID_FROM_NAME = "QuadCall"
    const val OTP_SUBJECT = "Your QuadCall Verification Code"

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val PLACEHOLDER_VALUES = setOf(
        "MY_SENDGRID_API_KEY",
        "MY_EMAIL_OTP_API_KEY",
        "MY_OTP_FROM_EMAIL",
        "SENDGRID_API_KEY_HERE"
    )

    fun fromBuildConfig(): SendGridConfigStatus {
        return validate(
            rawApiKey = BuildConfig.SENDGRID_API_KEY,
            rawFromAddress = BuildConfig.SENDGRID_FROM_EMAIL
        )
    }

    fun validate(rawApiKey: String?, rawFromAddress: String?): SendGridConfigStatus {
        val apiKey = rawApiKey?.trim().orEmpty()
        val fromAddress = rawFromAddress?.trim().orEmpty()

        if (apiKey.isBlank() || isPlaceholder(apiKey)) {
            return SendGridConfigStatus.MissingOrPlaceholder(
                "Add SENDGRID_API_KEY in the AI Studio Secrets panel and rebuild to send OTP emails."
            )
        }
        if (!apiKey.startsWith("SG.") || apiKey.length < 20) {
            return SendGridConfigStatus.MissingOrPlaceholder(
                "SENDGRID_API_KEY must be a valid SendGrid API key (starts with SG.)."
            )
        }
        if (fromAddress.isBlank() || isPlaceholder(fromAddress) || !EMAIL_REGEX.matches(fromAddress)) {
            return SendGridConfigStatus.MissingOrPlaceholder(
                "SENDGRID_FROM_EMAIL must be a valid verified sender email."
            )
        }

        return SendGridConfigStatus.Ready(
            SendGridRuntimeConfig(
                apiKey = apiKey,
                fromEmail = fromAddress,
                fromName = SENDGRID_FROM_NAME
            )
        )
    }

    fun buildSendGridPayloadJson(
        toEmail: String,
        otpCode: String,
        fromEmail: String = BuildConfig.SENDGRID_FROM_EMAIL,
        fromName: String = SENDGRID_FROM_NAME
    ): String {
        val cleanTo = toEmail.trim()
        val cleanOtp = otpCode.filter { it.isDigit() }.take(6)
        val cleanFromEmail = fromEmail.trim()
        val bodyText = "Your QuadCall OTP is: $cleanOtp. Valid for 5 minutes."

        return buildString {
            append("{\"personalizations\":[{\"to\":[{\"email\":")
            append(escapeJsonString(cleanTo))
            append("}]}],\"from\":{\"email\":")
            append(escapeJsonString(cleanFromEmail))
            append(",\"name\":")
            append(escapeJsonString(fromName))
            append("},\"subject\":")
            append(escapeJsonString(OTP_SUBJECT))
            append(",\"content\":[{\"type\":\"text/plain\",\"value\":")
            append(escapeJsonString(bodyText))
            append("}]}")
        }
    }

    private fun escapeJsonString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    suspend fun sendOtpEmail(
        config: SendGridRuntimeConfig,
        toEmail: String,
        otpCode: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanTo = toEmail.trim()
            if (!EMAIL_REGEX.matches(cleanTo)) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid email address."))
            }
            val payloadJson = buildSendGridPayloadJson(
                toEmail = cleanTo,
                otpCode = otpCode,
                fromEmail = config.fromEmail,
                fromName = config.fromName
            )
            val request = Request.Builder()
                .url(SENDGRID_ENDPOINT)
                .header("Authorization", "Bearer ${config.apiKey}")
                .header("Content-Type", "application/json")
                .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    val rawError = response.body?.string().orEmpty().take(240)
                    Result.failure(
                        IOException("SendGrid delivery failed (HTTP ${response.code}): ${rawError.ifBlank { response.message }}")
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun isPlaceholder(value: String): Boolean {
        val upper = value.uppercase()
        return upper in PLACEHOLDER_VALUES ||
            upper.startsWith("MY_SENDGRID") ||
            upper.startsWith("MY_EMAIL_") ||
            upper.startsWith("MY_OTP_") ||
            upper.startsWith("TODO")
    }
}
