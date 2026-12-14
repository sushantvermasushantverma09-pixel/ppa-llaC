package com.example.ui.auth

import android.util.Patterns
import com.example.BuildConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class EmailOtpProvider {
    BREVO,
    RESEND
}

data class EmailOtpRuntimeConfig(
    val apiKey: String,
    val fromAddress: String,
    val provider: EmailOtpProvider
)

sealed interface EmailOtpConfigStatus {
    data class Ready(val config: EmailOtpRuntimeConfig) : EmailOtpConfigStatus
    data class MissingOrPlaceholder(val reason: String) : EmailOtpConfigStatus
}

object EmailOtpConfig {

    private val PLACEHOLDER_VALUES = setOf(
        "MY_EMAIL_OTP_API_KEY",
        "MY_OTP_FROM_EMAIL"
    )

    fun fromBuildConfig(): EmailOtpConfigStatus {
        return validate(
            rawApiKey = BuildConfig.EMAIL_OTP_PROVIDER_API_KEY,
            rawFromAddress = BuildConfig.EMAIL_OTP_FROM_ADDRESS
        )
    }

    fun validate(rawApiKey: String?, rawFromAddress: String?): EmailOtpConfigStatus {
        val apiKey = rawApiKey?.trim().orEmpty()
        val fromAddress = rawFromAddress?.trim().orEmpty()

        if (apiKey.isBlank() || fromAddress.isBlank()) {
            return EmailOtpConfigStatus.MissingOrPlaceholder(
                "Configure EMAIL_OTP_PROVIDER_API_KEY and EMAIL_OTP_FROM_ADDRESS in AI Studio Secrets or deploy Cloud Function sendGoogleLoginOtp."
            )
        }
        if (isPlaceholder(apiKey) || isPlaceholder(fromAddress)) {
            return EmailOtpConfigStatus.MissingOrPlaceholder(
                "Email OTP provider secrets still use placeholder values."
            )
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(fromAddress).matches()) {
            return EmailOtpConfigStatus.MissingOrPlaceholder(
                "EMAIL_OTP_FROM_ADDRESS must be a valid verified sender email."
            )
        }

        val provider = if (apiKey.startsWith("re_")) {
            EmailOtpProvider.RESEND
        } else {
            EmailOtpProvider.BREVO
        }
        return EmailOtpConfigStatus.Ready(
            EmailOtpRuntimeConfig(
                apiKey = apiKey,
                fromAddress = fromAddress,
                provider = provider
            )
        )
    }

    suspend fun sendOtpEmail(
        config: EmailOtpRuntimeConfig,
        toEmail: String,
        otpCode: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val subject = "$otpCode is your QuadCall login verification code"
            val textBody = "Your QuadCall Google login OTP is $otpCode. It expires in 10 minutes. " +
                "If you did not request this, you can safely ignore this email."
            val htmlBody = """
                <div style="font-family:Arial,sans-serif;max-width:480px;margin:0 auto;padding:24px;background:#0d1228;color:#dde1ff;border-radius:16px;">
                  <h2 style="margin:0 0 12px;color:#4cd7f6;">QuadCall Verification</h2>
                  <p style="margin:0 0 16px;color:#c3c6d7;">Enter this 6-digit OTP to finish signing in with Google:</p>
                  <div style="font-size:32px;font-weight:700;letter-spacing:8px;padding:14px 20px;background:#191e35;border:1px solid #4cd7f6;border-radius:12px;text-align:center;color:#ffffff;">
                    $otpCode
                  </div>
                  <p style="margin:16px 0 0;font-size:12px;color:#8d90a0;">This code expires in 10 minutes.</p>
                </div>
            """.trimIndent()

            val (endpoint, payloadJson) = when (config.provider) {
                EmailOtpProvider.BREVO -> {
                    val body = JSONObject().apply {
                        put("sender", JSONObject().apply {
                            put("name", "QuadCall")
                            put("email", config.fromAddress)
                        })
                        put("to", JSONArray().put(JSONObject().apply {
                            put("email", toEmail)
                        }))
                        put("subject", subject)
                        put("htmlContent", htmlBody)
                        put("textContent", textBody)
                    }.toString()
                    "https://api.brevo.com/v3/smtp/email" to body
                }
                EmailOtpProvider.RESEND -> {
                    val body = JSONObject().apply {
                        put("from", "QuadCall <${config.fromAddress}>")
                        put("to", JSONArray().put(toEmail))
                        put("subject", subject)
                        put("html", htmlBody)
                        put("text", textBody)
                    }.toString()
                    "https://api.resend.com/emails" to body
                }
            }

            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                when (config.provider) {
                    EmailOtpProvider.BREVO -> setRequestProperty("api-key", config.apiKey)
                    EmailOtpProvider.RESEND -> setRequestProperty("Authorization", "Bearer ${config.apiKey}")
                }
            }

            try {
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payloadJson)
                    writer.flush()
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val errStream = connection.errorStream ?: connection.inputStream
                    val responseText = errStream?.use { stream ->
                        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                    }.orEmpty()
                    error("Email delivery failed ($code): ${responseText.take(200)}")
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun isPlaceholder(value: String): Boolean {
        val upper = value.uppercase()
        return upper in PLACEHOLDER_VALUES ||
            upper.startsWith("MY_EMAIL_") ||
            upper.startsWith("MY_OTP_") ||
            upper.startsWith("TODO")
    }
}
