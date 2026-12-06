package com.example.rtc

import com.example.BuildConfig
import java.net.URI

data class LiveKitRuntimeConfig(
    val url: String,
    val apiKey: String,
    val apiSecret: String
) {
    val hostLabel: String
        get() = runCatching { URI(url).host.orEmpty() }.getOrDefault("").ifBlank { "livekit.cloud" }

    val maskedKeyHint: String
        get() = if (apiKey.length <= 6) "******" else "${apiKey.take(3)}...${apiKey.takeLast(3)}"

    override fun toString(): String {
        return "LiveKitRuntimeConfig(host=$hostLabel, key=$maskedKeyHint, secret=REDACTED)"
    }
}

sealed interface LiveKitConfigStatus {
    data class Ready(val config: LiveKitRuntimeConfig) : LiveKitConfigStatus
    data class MissingOrPlaceholder(val reason: String) : LiveKitConfigStatus
    data class InvalidUrl(val reason: String) : LiveKitConfigStatus

    val isReady: Boolean
        get() = this is Ready
}

object LiveKitConfig {

    private val PLACEHOLDER_MARKERS = setOf(
        "MY_LIVEKIT_API_KEY",
        "MY_LIVEKIT_API_SECRET",
        "YOUR-PROJECT.LIVEKIT.CLOUD",
        "WSS://YOUR-PROJECT.LIVEKIT.CLOUD"
    )

    fun fromBuildConfig(): LiveKitConfigStatus {
        return validate(
            rawUrl = BuildConfig.LIVEKIT_URL,
            rawApiKey = BuildConfig.LIVEKIT_API_KEY,
            rawApiSecret = BuildConfig.LIVEKIT_API_SECRET
        )
    }

    fun validate(
        rawUrl: String?,
        rawApiKey: String?,
        rawApiSecret: String?
    ): LiveKitConfigStatus {
        val url = rawUrl?.trim().orEmpty()
        val apiKey = rawApiKey?.trim().orEmpty()
        val apiSecret = rawApiSecret?.trim().orEmpty()

        if (url.isBlank() || apiKey.isBlank() || apiSecret.isBlank()) {
            return LiveKitConfigStatus.MissingOrPlaceholder(
                "Configure LIVEKIT_URL, LIVEKIT_API_KEY, and LIVEKIT_API_SECRET in the Secrets panel."
            )
        }

        if (isPlaceholder(url) || isPlaceholder(apiKey) || isPlaceholder(apiSecret)) {
            return LiveKitConfigStatus.MissingOrPlaceholder(
                "LiveKit placeholder credentials detected. Set real credentials in AI Studio Secrets."
            )
        }

        if (apiKey.length < 6 || apiSecret.length < 8 ||
            apiKey.any { it.isWhitespace() } || apiSecret.any { it.isWhitespace() }
        ) {
            return LiveKitConfigStatus.MissingOrPlaceholder(
                "LiveKit API key or secret format is incomplete."
            )
        }

        val parsedUri = runCatching { URI(url) }.getOrNull()
        val scheme = parsedUri?.scheme?.lowercase()
        val host = parsedUri?.host?.trim().orEmpty()
        if (parsedUri == null || scheme != "wss" || host.isBlank() || !host.contains('.')) {
            return LiveKitConfigStatus.InvalidUrl(
                "LIVEKIT_URL must be a valid secure WebSocket URL starting with wss://"
            )
        }

        return LiveKitConfigStatus.Ready(
            LiveKitRuntimeConfig(
                url = url,
                apiKey = apiKey,
                apiSecret = apiSecret
            )
        )
    }

    private fun isPlaceholder(value: String): Boolean {
        val upper = value.uppercase()
        if (upper in PLACEHOLDER_MARKERS) return true
        return upper.contains("YOUR-PROJECT") ||
            upper.contains("INSERT_") ||
            upper.startsWith("MY_LIVEKIT_") ||
            upper.startsWith("TODO")
    }
}
