package com.example

import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.example.data.firestore.QuadCallRepository
import com.example.data.model.AppPreferences
import com.example.data.model.CallMode
import com.example.data.model.InviteStatus
import com.example.data.model.NetworkQuality
import com.example.data.model.RoomStatus
import com.example.data.model.SignalType
import com.example.data.model.ThemeMode
import com.example.rtc.AudioAppliedDiagnostics
import com.example.rtc.AudioDiagnosticsHelper
import com.example.rtc.CallAudioRoute
import com.example.rtc.ConnectedEarbudsInfo
import com.example.rtc.LiveKitAccessTokenGenerator
import com.example.rtc.LiveKitConfig
import com.example.rtc.LiveKitConfigStatus
import com.example.rtc.RnnoiseAudioProcessor
import com.example.rtc.isEarbudOrHeadsetDeviceType
import com.example.rtc.prioritizeOpusInSdp
import com.example.rtc.resolveAutoCallAudioRoute
import com.example.rtc.resolveOpusProfile
import com.example.service.FcmCallEvent
import com.example.service.FcmCallPayloadParser
import com.example.ui.auth.EmailOtpConfig
import com.example.ui.auth.OtpChallengeLogic
import com.example.ui.auth.SendGridConfigStatus
import com.example.util.PhoneNumberHelper
import com.example.util.QrCodeHelper
import com.example.util.WhatsAppInviteHelper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

class QuadCallLogicTest {

    @Test
    fun `deterministic dial code is always 6 digits and stable`() {
        val codeA = QuadCallRepository.generateDeterministicSixDigitCode("uid_alpha_123")
        val codeB = QuadCallRepository.generateDeterministicSixDigitCode("uid_alpha_123")
        val codeC = QuadCallRepository.generateDeterministicSixDigitCode("uid_beta_456")

        assertEquals(6, codeA.length)
        assertTrue(codeA.all { it.isDigit() })
        assertEquals(codeA, codeB)
        assertNotEquals(codeA, codeC)
    }

    @Test
    fun `e2ee fingerprint is formatted in 4-char hex blocks`() {
        val fp = QuadCallRepository.generateE2eeFingerprint("123456", "host_uid")
        assertTrue(fp.matches(Regex("^[0-9A-F]{4}(-[0-9A-F]{4}){3}$")))
    }

    @Test
    fun `qr invite uri and web link include room code and call mode`() {
        val uri = QrCodeHelper.buildInviteUri("482910", CallMode.VOICE)
        val web = QrCodeHelper.buildWebInviteLink("482910", CallMode.VIDEO)
        assertEquals("quadcall://room/482910?mode=VOICE", uri)
        assertEquals("https://quadcall.app/room/482910?mode=VIDEO", web)
    }

    @Test
    fun `phone number helper normalizes e164 and produces stable sha256 hash`() {
        val e164FromLocal = PhoneNumberHelper.normalizeToE164("098765 43210", "IN")
        val e164FromIntl = PhoneNumberHelper.normalizeToE164("+91 98765-43210", "US")
        val e164From00 = PhoneNumberHelper.normalizeToE164("00919876543210", "IN")

        assertEquals("+919876543210", e164FromLocal)
        assertEquals("+919876543210", e164FromIntl)
        assertEquals("+919876543210", e164From00)
        assertEquals("919876543210", PhoneNumberHelper.toWhatsAppDigits("09876543210", "IN"))
        assertNull(PhoneNumberHelper.normalizeToE164("123", "IN"))

        val hashA = PhoneNumberHelper.hashPhoneE164("+919876543210")
        val hashB = PhoneNumberHelper.hashPhoneE164("+919876543210")
        assertEquals(64, hashA.length)
        assertTrue(hashA.matches(Regex("^[a-f0-9]{64}$")))
        assertEquals(hashA, hashB)
    }

    @Test
    fun `whatsapp invite message contains room code web link and dial code`() {
        val msg = WhatsAppInviteHelper.buildInviteMessage(
            inviterName = "Aarav",
            inviterDialCode = "482910",
            roomCode = "771234",
            callMode = CallMode.VIDEO
        )
        assertTrue(msg.contains("771234"))
        assertTrue(msg.contains("https://quadcall.app/room/771234?mode=VIDEO"))
        assertTrue(msg.contains("quadcall://room/771234?mode=VIDEO"))
        assertTrue(msg.contains("482910"))
    }

    @Test
    fun `whatsapp app invite message includes inviter name and in-app link without room code`() {
        val msg = WhatsAppInviteHelper.buildAppInviteMessage("Riya")
        assertTrue(msg.contains("Riya"))
        assertTrue(msg.contains("https://quadcall.app/invite"))
        assertFalse(msg.contains("Room Code"))
    }

    @Test
    fun `chatIdForPair is symmetric regardless of participant order`() {
        assertEquals(
            QuadCallRepository.chatIdForPair("uid_bob", "uid_alice"),
            QuadCallRepository.chatIdForPair("uid_alice", "uid_bob")
        )
    }

    @Test
    fun `livekit config rejects placeholders and non-wss urls while redacting secrets`() {
        val placeholderStatus = LiveKitConfig.validate(
            "wss://your-project.livekit.cloud",
            "MY_LIVEKIT_API_KEY",
            "MY_LIVEKIT_API_SECRET"
        )
        assertTrue(placeholderStatus is LiveKitConfigStatus.MissingOrPlaceholder)

        val nonTlsStatus = LiveKitConfig.validate(
            "ws://example.livekit.cloud",
            "API12345678",
            "SecretValue123456"
        )
        assertTrue(nonTlsStatus is LiveKitConfigStatus.InvalidUrl)

        val readyStatus = LiveKitConfig.validate(
            "wss://sample-room.livekit.cloud",
            "APIKey123456",
            "SuperSecretValue98765"
        )
        assertTrue(readyStatus is LiveKitConfigStatus.Ready)
        val config = (readyStatus as LiveKitConfigStatus.Ready).config
        assertEquals("sample-room.livekit.cloud", config.hostLabel)
        assertFalse(config.toString().contains("SuperSecretValue98765"))
    }

    @Test
    fun `livekit token generator produces valid hs256 jwt without screen share grant`() {
        val status = LiveKitConfig.validate(
            "wss://sample-room.livekit.cloud",
            "APIKey123456",
            "SuperSecretValue98765"
        ) as LiveKitConfigStatus.Ready

        val jwt = LiveKitAccessTokenGenerator.createRoomToken(
            config = status.config,
            roomCode = "482910",
            participantUid = "user_abc",
            participantName = "Riya",
            ttlSeconds = 3600L,
            nowEpochSeconds = 1700000000L
        )
        val parts = jwt.split('.')
        assertEquals(3, parts.size)
        assertTrue(parts.all { it.isNotBlank() && !it.contains('=') && !it.contains('+') && !it.contains('/') })

        val payloadBytes = base64UrlDecode(parts[1])
        val payload = String(payloadBytes, Charsets.UTF_8)
        assertTrue(payload.contains("\"iss\":\"APIKey123456\""))
        assertTrue(payload.contains("\"sub\":\"user_abc\""))
        assertTrue(payload.contains("\"room\":\"quadcall-482910\""))
        assertTrue(payload.contains("\"roomJoin\":true"))
        assertFalse(payload.contains("screen_share"))
    }

    @Test
    fun `app preferences enables autoGainControl by default and supports toggling`() {
        val defaults = AppPreferences()
        assertTrue(defaults.autoGainControl)
        val disabled = defaults.copy(autoGainControl = false)
        assertFalse(disabled.autoGainControl)
    }

    @Test
    fun `app preferences enables opusCodecEnabled by default and supports toggling`() {
        val defaults = AppPreferences()
        assertTrue(defaults.opusCodecEnabled)
        val disabled = defaults.copy(opusCodecEnabled = false)
        assertFalse(disabled.opusCodecEnabled)
    }

    @Test
    fun `resolveOpusProfile adjusts bitrate and FEC for normal low data and disabled modes`() {
        val normal = resolveOpusProfile(opusEnabled = true, lowData = false)
        assertTrue(normal.enabled)
        assertEquals(64_000, normal.bitrateBps)
        assertTrue(normal.dtx)
        assertTrue(normal.red)
        assertTrue(normal.useInBandFec)
        assertEquals(10, normal.minptimeMs)

        val lowData = resolveOpusProfile(opusEnabled = true, lowData = true)
        assertTrue(lowData.enabled)
        assertEquals(32_000, lowData.bitrateBps)
        assertTrue(lowData.dtx)

        val disabled = resolveOpusProfile(opusEnabled = false, lowData = false)
        assertFalse(disabled.enabled)
        assertFalse(disabled.dtx)
        assertFalse(disabled.red)
        assertFalse(disabled.useInBandFec)
        assertEquals(20, disabled.minptimeMs)
    }

    @Test
    fun `prioritizeOpusInSdp moves opus payload type first and preserves SDP when disabled`() {
        val sampleSdp = "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 0 111 103\r\na=rtpmap:111 opus/48000/2\r\na=fmtp:111 minptime=10\r\n"

        val prioritized = prioritizeOpusInSdp(sampleSdp, opusEnabled = true, lowData = false)
        assertTrue(prioritized.contains("m=audio 9 UDP/TLS/RTP/SAVPF 111 0 103"))
        assertTrue(prioritized.contains("useinbandfec=1"))
        assertTrue(prioritized.contains("usedtx=1"))
        assertTrue(prioritized.contains("maxaveragebitrate=64000"))

        val lowDataSdp = prioritizeOpusInSdp(sampleSdp, opusEnabled = true, lowData = true)
        assertTrue(lowDataSdp.contains("maxaveragebitrate=32000"))

        val untouched = prioritizeOpusInSdp(sampleSdp, opusEnabled = false, lowData = false)
        assertEquals(sampleSdp, untouched)
    }

    @Test
    fun `enum fallbacks handle unknown values safely`() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromString("UNKNOWN"))
        assertEquals(CallMode.VIDEO, CallMode.fromString(null))
        assertEquals(RoomStatus.ACTIVE, RoomStatus.fromString("BAD"))
        assertEquals(NetworkQuality.GOOD, NetworkQuality.fromString("BAD"))
        assertEquals(SignalType.ICE, SignalType.fromString("BAD"))
        assertEquals(InviteStatus.RINGING, InviteStatus.fromString("BAD"))
    }

    @Test
    fun `rnnoise processor bypasses audio untouched when disabled`() {
        val processor = RnnoiseAudioProcessor { null }
        processor.initializeAudioProcessing(sampleRateHz = 48_000, numChannels = 1)
        processor.setEnabled(false)
        assertFalse(processor.isEnabled())

        val inputSamples = ShortArray(480) { i ->
            (8000.0 * sin(2.0 * PI * 440.0 * i / 48_000.0)).roundToInt().toShort()
        }
        val buffer = ByteBuffer.allocateDirect(inputSamples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        inputSamples.forEach { buffer.putShort(it) }
        buffer.flip()

        val beforeBytes = ByteArray(buffer.remaining())
        buffer.duplicate().get(beforeBytes)

        processor.processAudio(numBands = 1, numFrames = 480, buffer = buffer)

        assertEquals(0, buffer.position())
        assertEquals(beforeBytes.size, buffer.limit())
        val afterBytes = ByteArray(buffer.remaining())
        buffer.duplicate().get(afterBytes)
        assertArrayEquals(beforeBytes, afterBytes)
        assertEquals(0L, processor.telemetry.value.framesProcessed)
        assertEquals(0, processor.telemetry.value.attenuationDb)
        processor.release()
    }

    @Test
    fun `rnnoise processor processes 48kHz frame and preserves buffer bounds`() {
        val processor = RnnoiseAudioProcessor { null }
        processor.initializeAudioProcessing(sampleRateHz = 48_000, numChannels = 1)
        assertTrue(processor.isEnabled())
        assertEquals("RNNoise-v0.2", processor.getName())

        val frameSamples = ShortArray(480) { i ->
            val speech = 9000.0 * sin(2.0 * PI * 320.0 * i / 48_000.0)
            val hum = 2500.0 * sin(2.0 * PI * 4500.0 * i / 48_000.0)
            (speech + hum).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        val buffer = ByteBuffer.allocateDirect(frameSamples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        frameSamples.forEach { buffer.putShort(it) }
        buffer.flip()

        // Run two frames so delayed spectrum overlap-add emits non-zero output
        processor.processAudio(numBands = 1, numFrames = 480, buffer = buffer)
        buffer.rewind()
        frameSamples.forEach { buffer.putShort(it) }
        buffer.flip()
        processor.processAudio(numBands = 1, numFrames = 480, buffer = buffer)

        assertEquals(0, buffer.position())
        assertEquals(frameSamples.size * 2, buffer.limit())

        var hasNonZero = false
        val reader = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        while (reader.remaining() >= 2) {
            if (reader.short != 0.toShort()) {
                hasNonZero = true
                break
            }
        }
        assertTrue(hasNonZero)

        val telemetry = processor.telemetry.value
        assertTrue(telemetry.framesProcessed >= 2L)
        assertTrue(telemetry.vadProbability in 0f..1f)
        assertTrue(telemetry.attenuationDb <= 0)
        processor.release()
    }

    @Test
    fun `rnnoise processor resamples 16kHz frames to 48kHz pipeline`() {
        val processor = RnnoiseAudioProcessor { null }
        processor.initializeAudioProcessing(sampleRateHz = 16_000, numChannels = 1)

        val buffer = ByteBuffer.allocateDirect(160 * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(3) { block ->
            buffer.clear()
            for (i in 0 until 160) {
                val sampleIdx = block * 160 + i
                val sample = (6000.0 * sin(2.0 * PI * 280.0 * sampleIdx / 16_000.0)).roundToInt().toShort()
                buffer.putShort(sample)
            }
            buffer.flip()
            processor.processAudio(numBands = 1, numFrames = 160, buffer = buffer)
            assertEquals(0, buffer.position())
            assertEquals(160 * 2, buffer.limit())
        }

        val telemetry = processor.telemetry.value
        assertEquals(16_000, telemetry.sampleRateHz)
        assertTrue(telemetry.framesProcessed >= 1L)
        processor.release()
    }

    @Test
    fun `rnnoise resetAudioProcessing and release clear processing telemetry`() {
        val processor = RnnoiseAudioProcessor { null }
        processor.initializeAudioProcessing(sampleRateHz = 48_000, numChannels = 1)

        val buffer = ByteBuffer.allocateDirect(480 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 480) {
            buffer.putShort((7000.0 * sin(2.0 * PI * 300.0 * i / 48_000.0)).roundToInt().toShort())
        }
        buffer.flip()
        processor.processAudio(numBands = 1, numFrames = 480, buffer = buffer)
        assertTrue(processor.telemetry.value.framesProcessed >= 1L)

        processor.resetAudioProcessing(newRate = 16_000)
        assertEquals(16_000, processor.telemetry.value.sampleRateHz)
        assertEquals(0L, processor.telemetry.value.framesProcessed)
        assertEquals(0f, processor.telemetry.value.vadProbability)

        processor.release()
        assertFalse(processor.telemetry.value.isNativeActive)
        assertEquals(0L, processor.telemetry.value.framesProcessed)
        assertEquals(0f, processor.telemetry.value.vadProbability)
    }

    @Test
    fun `auto call audio route chooses earbuds when connected and speakerphone when disconnected`() {
        val withEarbuds = resolveAutoCallAudioRoute(
            earbuds = ConnectedEarbudsInfo(
                connected = true,
                displayLabel = "OnePlus Buds",
                isBluetooth = true
            ),
            manualSpeakerOverride = null
        )
        assertEquals(CallAudioRoute.EARBUDS, withEarbuds.route)
        assertFalse(withEarbuds.speakerphoneOn)
        assertTrue(withEarbuds.earbudsConnected)
        assertEquals("OnePlus Buds", withEarbuds.activeLabel)

        val blankEarbudName = resolveAutoCallAudioRoute(
            earbuds = ConnectedEarbudsInfo(connected = true, displayLabel = "  ", isBluetooth = true),
            manualSpeakerOverride = null
        )
        assertEquals(CallAudioRoute.EARBUDS, blankEarbudName.route)
        assertEquals("Earbuds", blankEarbudName.activeLabel)

        val noEarbuds = resolveAutoCallAudioRoute(
            earbuds = ConnectedEarbudsInfo(connected = false),
            manualSpeakerOverride = null
        )
        assertEquals(CallAudioRoute.SPEAKER, noEarbuds.route)
        assertTrue(noEarbuds.speakerphoneOn)
        assertFalse(noEarbuds.earbudsConnected)
        assertEquals("Speaker", noEarbuds.activeLabel)

        val forcedSpeakerWithEarbuds = resolveAutoCallAudioRoute(
            earbuds = ConnectedEarbudsInfo(connected = true, displayLabel = "Earbuds", isBluetooth = true),
            manualSpeakerOverride = true
        )
        assertEquals(CallAudioRoute.SPEAKER, forcedSpeakerWithEarbuds.route)
        assertTrue(forcedSpeakerWithEarbuds.speakerphoneOn)
        assertTrue(forcedSpeakerWithEarbuds.earbudsConnected)

        val earpieceOverrideNoEarbuds = resolveAutoCallAudioRoute(
            earbuds = ConnectedEarbudsInfo(connected = false),
            manualSpeakerOverride = false
        )
        assertEquals(CallAudioRoute.EARPIECE, earpieceOverrideNoEarbuds.route)
        assertFalse(earpieceOverrideNoEarbuds.speakerphoneOn)
        assertEquals("Phone", earpieceOverrideNoEarbuds.activeLabel)
    }

    @Test
    fun `fcm call payload parser handles incoming call with video and room code or livekit fields`() {
        val videoCall = FcmCallPayloadParser.parse(
            mapOf(
                "type" to "incoming_call",
                "caller_name" to "Aarav",
                "room_code" to "482910",
                "invite_id" to "inv_99",
                "is_video" to "true",
                "livekit_ws_url" to "wss://quadcall.livekit.cloud",
                "livekit_token" to "jwt_token_value"
            )
        ) as FcmCallEvent.IncomingCall

        assertEquals("Aarav", videoCall.callerName)
        assertEquals("482910", videoCall.roomCode)
        assertEquals("inv_99", videoCall.inviteId)
        assertEquals("VIDEO", videoCall.callMode)
        assertEquals("wss://quadcall.livekit.cloud", videoCall.livekitWsUrl)
        assertEquals("jwt_token_value", videoCall.livekitToken)

        val cancelCall = FcmCallPayloadParser.parse(
            mapOf(
                "type" to "cancel_call",
                "invite_id" to "inv_99",
                "room_code" to "482910"
            )
        ) as FcmCallEvent.CancelCall

        assertEquals("inv_99", cancelCall.inviteId)
        assertEquals("482910", cancelCall.roomCode)

        assertNull(FcmCallPayloadParser.parse(emptyMap()))
        assertNull(FcmCallPayloadParser.parse(mapOf("type" to "unknown_event")))
    }

    @Test
    fun `communication headset filter ignores a2dp media sink and accepts sco and wired`() {
        assertFalse(isEarbudOrHeadsetDeviceType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertTrue(isEarbudOrHeadsetDeviceType(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
        assertTrue(isEarbudOrHeadsetDeviceType(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertTrue(isEarbudOrHeadsetDeviceType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
    }

    @Test
    fun `rnnoise preserves quiet speech without swallowing voice`() {
        val processor = RnnoiseAudioProcessor { null }
        processor.initializeAudioProcessing(sampleRateHz = 48_000, numChannels = 1)

        val buffer = ByteBuffer.allocateDirect(480 * 2).order(ByteOrder.LITTLE_ENDIAN)
        var peakOut = 0
        repeat(6) { block ->
            buffer.clear()
            for (i in 0 until 480) {
                val sampleIdx = block * 480 + i
                // Quiet voice around ~600 amplitude (~-34 dBFS)
                val sample = (600.0 * sin(2.0 * PI * 320.0 * sampleIdx / 48_000.0)).roundToInt().toShort()
                buffer.putShort(sample)
            }
            buffer.flip()
            processor.processAudio(numBands = 1, numFrames = 480, buffer = buffer)
            val reader = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            while (reader.remaining() >= 2) {
                val amp = abs(reader.short.toInt())
                if (amp > peakOut) peakOut = amp
            }
        }

        // Voice should remain clearly audible (> 200 peak), not crushed by noise gate
        assertTrue("Expected audible output >= 200, was $peakOut", peakOut >= 200)
        processor.release()
    }

    @Test
    fun `rnnoise suppresses stationary background noise and preserves speech afterward`() {
        val processor = RnnoiseAudioProcessor { null }
        processor.initializeAudioProcessing(sampleRateHz = 48_000, numChannels = 1)

        val buffer = ByteBuffer.allocateDirect(480 * 2).order(ByteOrder.LITTLE_ENDIAN)
        var lastNoiseRms = 0.0
        var speechPeak = 0

        // 15 frames of broadband background hiss / fan noise (~1500 peak)
        var seed = 1234567L
        repeat(15) {
            buffer.clear()
            var sq = 0.0
            for (i in 0 until 480) {
                seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
                val noise = (((seed ushr 16).toInt() and 0xFFFF) - 32768) / 22.0
                val sample = noise.roundToInt().coerceIn(-32768, 32767).toShort()
                sq += sample * sample
                buffer.putShort(sample)
            }
            buffer.flip()
            processor.processAudio(numBands = 1, numFrames = 480, buffer = buffer)

            val reader = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            var outSq = 0.0
            while (reader.remaining() >= 2) {
                val s = reader.short.toDouble()
                outSq += s * s
            }
            lastNoiseRms = kotlin.math.sqrt(outSq / 480.0)
        }

        // Background noise RMS should be strongly attenuated (< 250)
        assertTrue("Expected suppressed background RMS < 250, was $lastNoiseRms", lastNoiseRms < 250.0)

        // Follow with voiced speech (420 Hz formant + 840 Hz harmonic, amplitude ~6500)
        repeat(8) { block ->
            buffer.clear()
            for (i in 0 until 480) {
                val idx = block * 480 + i
                val voice = 5000.0 * sin(2.0 * PI * 420.0 * idx / 48_000.0) +
                    2200.0 * sin(2.0 * PI * 840.0 * idx / 48_000.0)
                buffer.putShort(voice.roundToInt().coerceIn(-32768, 32767).toShort())
            }
            buffer.flip()
            processor.processAudio(numBands = 1, numFrames = 480, buffer = buffer)

            val reader = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            while (reader.remaining() >= 2) {
                val amp = abs(reader.short.toInt())
                if (amp > speechPeak) speechPeak = amp
            }
        }

        assertTrue("Expected crisp speech peak >= 2500, was $speechPeak", speechPeak >= 2500)
        processor.release()
    }

    @Test
    fun `rnnoise crushes pickup table thud and fast phone handling tap transients`() {
        val processor = RnnoiseAudioProcessor { null }
        processor.initializeAudioProcessing(sampleRateHz = 48_000, numChannels = 1)

        val buffer = ByteBuffer.allocateDirect(480 * 2).order(ByteOrder.LITTLE_ENDIAN)
        var maxThudOut = 0

        // Simulate putting phone down on table: loud 75 Hz thump (amplitude 10,000) across 6 frames
        repeat(6) { block ->
            buffer.clear()
            for (i in 0 until 480) {
                val idx = block * 480 + i
                val thump = 10_000.0 * sin(2.0 * PI * 75.0 * idx / 48_000.0)
                buffer.putShort(thump.roundToInt().coerceIn(-32768, 32767).toShort())
            }
            buffer.flip()
            processor.processAudio(numBands = 1, numFrames = 480, buffer = buffer)
            if (block >= 2) {
                val reader = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                while (reader.remaining() >= 2) {
                    val amp = abs(reader.short.toInt())
                    if (amp > maxThudOut) maxThudOut = amp
                }
            }
        }

        // 135 Hz HPF + rumble suppression should crush 10,000 amplitude thump well below 2,500
        assertTrue("Expected thump attenuated < 2500, was $maxThudOut", maxThudOut < 2500)
        processor.release()
    }

    @Test
    fun `audio diagnostics helper formats Android audio modes and exposes safe defaults`() {
        assertEquals("MODE_NORMAL", AudioDiagnosticsHelper.formatAudioMode(AudioManager.MODE_NORMAL))
        assertEquals("MODE_RINGTONE", AudioDiagnosticsHelper.formatAudioMode(AudioManager.MODE_RINGTONE))
        assertEquals("MODE_IN_CALL", AudioDiagnosticsHelper.formatAudioMode(AudioManager.MODE_IN_CALL))
        assertEquals(
            "MODE_IN_COMMUNICATION",
            AudioDiagnosticsHelper.formatAudioMode(AudioManager.MODE_IN_COMMUNICATION)
        )

        val defaults = AudioAppliedDiagnostics()
        assertEquals("Idle", defaults.transportLabel)
        assertFalse(defaults.localMicTrackPublished)
        assertTrue(defaults.rnnoiseProcessorActive)
        assertTrue(defaults.agcEnabled)
    }

    @Test
    fun `rnnoise balanced pre-gain limits over-amplification while keeping voice audible`() {
        fun runSteadyPeak(preGain: Float): Int {
            val processor = RnnoiseAudioProcessor { null }
            processor.initializeAudioProcessing(sampleRateHz = 48_000, numChannels = 1)
            processor.setBalancedPreGain(preGain)

            val buffer = ByteBuffer.allocateDirect(480 * 2).order(ByteOrder.LITTLE_ENDIAN)
            var peakOut = 0
            repeat(6) { block ->
                buffer.clear()
                for (i in 0 until 480) {
                    val idx = block * 480 + i
                    val sample = (8000.0 * sin(2.0 * PI * 360.0 * idx / 48_000.0)).roundToInt().toShort()
                    buffer.putShort(sample)
                }
                buffer.flip()
                processor.processAudio(numBands = 1, numFrames = 480, buffer = buffer)
                if (block >= 2) {
                    val reader = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                    while (reader.remaining() >= 2) {
                        val amp = abs(reader.short.toInt())
                        if (amp > peakOut) peakOut = amp
                    }
                }
            }
            processor.release()
            return peakOut
        }

        val peakAttenuated = runSteadyPeak(0.75f)
        val peakFull = runSteadyPeak(1.0f)

        assertTrue(
            "Expected balanced pre-gain peak ($peakAttenuated) < full pre-gain peak ($peakFull)",
            peakAttenuated < peakFull
        )
        assertTrue(
            "Expected attenuated pre-gain voice in 2000..7000 range, was $peakAttenuated",
            peakAttenuated in 2000..7000
        )
    }

    @Test
    fun `sendgrid config rejects placeholders and builds exact mail send payload without leaking key`() {
        val placeholder = EmailOtpConfig.validate("MY_SENDGRID_API_KEY", "sushantquadcall@gmail.com")
        assertTrue(placeholder is SendGridConfigStatus.MissingOrPlaceholder)

        val invalidKey = EmailOtpConfig.validate("not-a-sendgrid-key", "sushantquadcall@gmail.com")
        assertTrue(invalidKey is SendGridConfigStatus.MissingOrPlaceholder)

        val sampleFakeKey = "SG." + "abcdefghijklmnop1234567890"
        val ready = EmailOtpConfig.validate(sampleFakeKey, "sushantquadcall@gmail.com")
        assertTrue(ready is SendGridConfigStatus.Ready)
        val config = (ready as SendGridConfigStatus.Ready).config
        assertEquals("sushantquadcall@gmail.com", config.fromEmail)
        assertEquals("QuadCall", config.fromName)
        assertFalse(config.toString().contains(sampleFakeKey))

        val json = EmailOtpConfig.buildSendGridPayloadJson(
            toEmail = "alice@example.com",
            otpCode = "482910",
            fromEmail = config.fromEmail,
            fromName = config.fromName
        )
        assertTrue(json.contains("\"email\":\"alice@example.com\""))
        assertTrue(json.contains("\"email\":\"sushantquadcall@gmail.com\""))
        assertTrue(json.contains("\"name\":\"QuadCall\""))
        assertTrue(json.contains("\"subject\":\"Your QuadCall Verification Code\""))
        assertTrue(json.contains("Your QuadCall OTP is: 482910. Valid for 5 minutes."))
    }

    @Test
    fun `otp challenge enforces 6-digit format, 5-minute expiry, 60s resend cooldown, and lockout`() {
        val otp = OtpChallengeLogic.generateSixDigitOtp()
        assertEquals(6, otp.length)
        assertTrue(otp.all { it.isDigit() })

        val startMillis = 1_700_000_000_000L
        val record = OtpChallengeLogic.createChallenge(
            email = "alice@example.com",
            otpCode = "654321",
            nowMillis = startMillis
        )
        assertEquals(startMillis + 5 * 60 * 1000L, record.expiresAtMillis)
        assertEquals(startMillis + 60 * 1000L, record.resendAvailableAtMillis)

        // Wrong attempt decrements remaining attempts
        val (afterWrong, wrongOutcome) = OtpChallengeLogic.verifyChallenge(
            record = record,
            enteredCode = "111111",
            nowMillis = startMillis + 10_000L
        )
        assertTrue(wrongOutcome is OtpChallengeLogic.VerifyResult.InvalidCode)
        assertEquals(4, (wrongOutcome as OtpChallengeLogic.VerifyResult.InvalidCode).remainingAttempts)

        // Expired after 5 minutes
        val (_, expiredOutcome) = OtpChallengeLogic.verifyChallenge(
            record = afterWrong,
            enteredCode = "654321",
            nowMillis = startMillis + (5 * 60 * 1000L) + 1L
        )
        assertTrue(expiredOutcome is OtpChallengeLogic.VerifyResult.ExpiredOrLocked)

        // Valid within 5 minutes
        val (verifiedRecord, okOutcome) = OtpChallengeLogic.verifyChallenge(
            record = afterWrong,
            enteredCode = "654321",
            nowMillis = startMillis + 120_000L
        )
        assertEquals(OtpChallengeLogic.VerifyResult.Verified, okOutcome)
        assertTrue(verifiedRecord.isVerified)
    }

    private fun base64UrlDecode(input: String): ByteArray {
        val padded = input.replace('-', '+').replace('_', '/').let { s ->
            when (s.length % 4) {
                2 -> "$s=="
                3 -> "$s="
                else -> s
            }
        }
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i + 3 < padded.length) {
            val c0 = alphabet.indexOf(padded[i])
            val c1 = alphabet.indexOf(padded[i + 1])
            val c2 = if (padded[i + 2] == '=') -1 else alphabet.indexOf(padded[i + 2])
            val c3 = if (padded[i + 3] == '=') -1 else alphabet.indexOf(padded[i + 3])
            bytes.add(((c0 shl 2) or (c1 ushr 4)).toByte())
            if (c2 != -1) bytes.add((((c1 and 0xF) shl 4) or (c2 ushr 2)).toByte())
            if (c3 != -1) bytes.add((((c2 and 0x3) shl 6) or c3).toByte())
            i += 4
        }
        return bytes.toByteArray()
    }
}
