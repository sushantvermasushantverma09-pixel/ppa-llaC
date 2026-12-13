package com.example.rtc

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build

data class AudioAppliedDiagnostics(
    val audioMode: String = "MODE_NORMAL",
    val audioRoute: String = "Speaker",
    val hardwareAecSupported: Boolean = false,
    val hardwareNsSupported: Boolean = false,
    val rnnoiseProcessorActive: Boolean = true,
    val agcEnabled: Boolean = true,
    val localMicTrackPublished: Boolean = false,
    val transportLabel: String = "Idle"
)

object AudioDiagnosticsHelper {

    fun formatAudioMode(mode: Int): String = when (mode) {
        AudioManager.MODE_NORMAL -> "MODE_NORMAL"
        AudioManager.MODE_RINGTONE -> "MODE_RINGTONE"
        AudioManager.MODE_IN_CALL -> "MODE_IN_CALL"
        AudioManager.MODE_IN_COMMUNICATION -> "MODE_IN_COMMUNICATION"
        AudioManager.MODE_CALL_SCREENING -> "MODE_CALL_SCREENING"
        else -> "MODE_$mode"
    }

    fun readSnapshot(
        context: Context,
        liveKitState: LiveKitCallingState,
        rtcState: RtcEngineState,
        aiNoiseCancellationPref: Boolean,
        autoGainControlPref: Boolean
    ): AudioAppliedDiagnostics {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val currentMode = am?.let { formatAudioMode(it.mode) } ?: "UNKNOWN"

        val hardwareAec = runCatching { AcousticEchoCanceler.isAvailable() }.getOrDefault(false)
        val hardwareNs = runCatching { NoiseSuppressor.isAvailable() }.getOrDefault(false)

        val route = when {
            liveKitState.isActive -> liveKitState.activeAudioRouteLabel
            rtcState.isInitialized -> rtcState.activeAudioRouteLabel
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val commDevice = runCatching { am?.communicationDevice }.getOrNull()
                when (commDevice?.type) {
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> commDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Earbuds"
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Headset"
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Phone"
                    else -> "Speaker"
                }
            }
            else -> "Speaker"
        }

        val rnnoiseActive = when {
            liveKitState.isActive -> liveKitState.rnnoiseProcessorActive
            rtcState.isInitialized -> rtcState.aiNoiseCancellationActive && rtcState.rnnoiseTelemetry.enabled
            else -> aiNoiseCancellationPref
        }

        val localMicPublished = when {
            liveKitState.isActive -> liveKitState.localMicTrackPublished
            rtcState.isInitialized -> rtcState.localAudioTrackPublished
            else -> false
        }

        val transport = when {
            liveKitState.isActive -> "LiveKit SFU"
            rtcState.isInitialized -> "P2P Mesh"
            else -> "Idle"
        }

        return AudioAppliedDiagnostics(
            audioMode = currentMode,
            audioRoute = route,
            hardwareAecSupported = hardwareAec,
            hardwareNsSupported = hardwareNs,
            rnnoiseProcessorActive = rnnoiseActive,
            agcEnabled = autoGainControlPref,
            localMicTrackPublished = localMicPublished,
            transportLabel = transport
        )
    }
}
