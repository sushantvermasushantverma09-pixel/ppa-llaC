package com.example.rtc

/**
 * Opus audio codec profile and WebRTC SDP prioritization helper.
 */
data class OpusAudioProfile(
    val enabled: Boolean,
    val bitrateBps: Int,
    val dtx: Boolean,
    val red: Boolean,
    val useInBandFec: Boolean,
    val minptimeMs: Int
)

fun resolveOpusProfile(
    opusEnabled: Boolean,
    lowData: Boolean
): OpusAudioProfile {
    val targetBitrate = if (lowData) 32_000 else 64_000
    return if (opusEnabled) {
        OpusAudioProfile(
            enabled = true,
            bitrateBps = targetBitrate,
            dtx = true,
            red = true,
            useInBandFec = true,
            minptimeMs = 10
        )
    } else {
        OpusAudioProfile(
            enabled = false,
            bitrateBps = targetBitrate,
            dtx = false,
            red = false,
            useInBandFec = false,
            minptimeMs = 20
        )
    }
}

/**
 * Reorders the audio m-line payload types in [sdp] so Opus (48 kHz) is preferred first
 * and updates/injects `a=fmtp:<pt>` parameters for FEC, DTX, packet time, and average bitrate.
 * When [opusEnabled] is false or no Opus rtpmap exists, returns [sdp] unchanged.
 */
fun prioritizeOpusInSdp(
    sdp: String,
    opusEnabled: Boolean,
    lowData: Boolean
): String {
    if (!opusEnabled || sdp.isBlank()) return sdp

    val lineSeparator = if (sdp.contains("\r\n")) "\r\n" else "\n"
    val hadTrailingNewline = sdp.endsWith("\n")
    val lines = sdp.replace("\r\n", "\n").split("\n").toMutableList()
    if (hadTrailingNewline && lines.isNotEmpty() && lines.last().isEmpty()) {
        lines.removeAt(lines.lastIndex)
    }

    val opusRtpmapRegex = Regex("""^a=rtpmap:(\d+)\s+opus/48000(?:/\d+)?$""", RegexOption.IGNORE_CASE)
    val opusPayloadTypes = lines.mapNotNull { line ->
        opusRtpmapRegex.matchEntire(line.trim())?.groupValues?.getOrNull(1)
    }
    if (opusPayloadTypes.isEmpty()) return sdp

    val profile = resolveOpusProfile(opusEnabled = true, lowData = lowData)
    val opusSet = opusPayloadTypes.toSet()

    // Locate audio m-line and place Opus payload types first while preserving remaining order.
    var audioStartIndex = -1
    var audioEndIndex = lines.size
    for (i in lines.indices) {
        val trimmed = lines[i].trim()
        if (audioStartIndex == -1 && trimmed.startsWith("m=audio ")) {
            audioStartIndex = i
            val parts = trimmed.split(Regex("""\s+""")).filter { it.isNotEmpty() }
            if (parts.size > 3) {
                val header = parts.take(3)
                val formats = parts.drop(3)
                val opusFormats = formats.filter { it in opusSet }
                val otherFormats = formats.filterNot { it in opusSet }
                if (opusFormats.isNotEmpty()) {
                    lines[i] = (header + opusFormats + otherFormats).joinToString(" ")
                }
            }
        } else if (audioStartIndex != -1 && trimmed.startsWith("m=")) {
            audioEndIndex = i
            break
        }
    }

    if (audioStartIndex == -1) return sdp

    val desiredFmtpParams = linkedMapOf(
        "minptime" to profile.minptimeMs.toString(),
        "useinbandfec" to if (profile.useInBandFec) "1" else "0",
        "usedtx" to if (profile.dtx) "1" else "0",
        "maxaveragebitrate" to profile.bitrateBps.toString(),
        "stereo" to "0",
        "sprop-stereo" to "0"
    )

    for (pt in opusPayloadTypes) {
        val fmtpPrefix = "a=fmtp:$pt "
        var existingIndex = -1
        for (i in audioStartIndex until audioEndIndex) {
            if (lines[i].trim().startsWith(fmtpPrefix)) {
                existingIndex = i
                break
            }
        }

        if (existingIndex != -1) {
            val rawParams = lines[existingIndex].trim().removePrefix(fmtpPrefix).trim()
            val merged = linkedMapOf<String, String>()
            rawParams.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
                val eqIdx = token.indexOf('=')
                if (eqIdx > 0) {
                    val key = token.substring(0, eqIdx).trim()
                    val value = token.substring(eqIdx + 1).trim()
                    merged[key] = value
                } else {
                    merged[token] = ""
                }
            }
            desiredFmtpParams.forEach { (k, v) -> merged[k] = v }
            val serialized = merged.entries.joinToString(";") { (k, v) ->
                if (v.isEmpty()) k else "$k=$v"
            }
            lines[existingIndex] = "$fmtpPrefix$serialized"
        } else {
            val serialized = desiredFmtpParams.entries.joinToString(";") { (k, v) -> "$k=$v" }
            val rtpmapPrefix = "a=rtpmap:$pt "
            val rtpmapIndex = (audioStartIndex until audioEndIndex).firstOrNull {
                lines[it].trim().startsWith(rtpmapPrefix)
            }
            val insertAt = if (rtpmapIndex != null) rtpmapIndex + 1 else audioEndIndex
            lines.add(insertAt, "$fmtpPrefix$serialized")
            audioEndIndex++
        }
    }

    return buildString {
        append(lines.joinToString(lineSeparator))
        if (hadTrailingNewline) append(lineSeparator)
    }
}
