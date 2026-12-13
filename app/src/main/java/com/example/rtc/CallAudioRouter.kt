package com.example.rtc

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CallAudioRoute(val shortLabel: String) {
    EARBUDS("Earbuds"),
    SPEAKER("Speaker"),
    EARPIECE("Phone")
}

data class ConnectedEarbudsInfo(
    val connected: Boolean,
    val displayLabel: String? = null,
    val isBluetooth: Boolean = false
)

data class CallAudioRouteState(
    val route: CallAudioRoute = CallAudioRoute.SPEAKER,
    val earbudsConnected: Boolean = false,
    val earbudsLabel: String? = null,
    val speakerphoneOn: Boolean = true,
    val activeLabel: String = "Speaker"
)

/**
 * Pure routing policy:
 * - If earbuds/headset are connected -> automatically route to earbuds unless manually overridden to speaker.
 * - If no earbuds are connected -> automatically route to loudspeaker unless manually overridden to phone earpiece.
 */
fun resolveAutoCallAudioRoute(
    earbuds: ConnectedEarbudsInfo,
    manualSpeakerOverride: Boolean?
): CallAudioRouteState {
    return if (earbuds.connected) {
        val earbudName = earbuds.displayLabel?.takeIf { it.isNotBlank() } ?: "Earbuds"
        if (manualSpeakerOverride == true) {
            CallAudioRouteState(
                route = CallAudioRoute.SPEAKER,
                earbudsConnected = true,
                earbudsLabel = earbudName,
                speakerphoneOn = true,
                activeLabel = "Speaker"
            )
        } else {
            CallAudioRouteState(
                route = CallAudioRoute.EARBUDS,
                earbudsConnected = true,
                earbudsLabel = earbudName,
                speakerphoneOn = false,
                activeLabel = earbudName
            )
        }
    } else {
        if (manualSpeakerOverride == false) {
            CallAudioRouteState(
                route = CallAudioRoute.EARPIECE,
                earbudsConnected = false,
                earbudsLabel = null,
                speakerphoneOn = false,
                activeLabel = "Phone"
            )
        } else {
            CallAudioRouteState(
                route = CallAudioRoute.SPEAKER,
                earbudsConnected = false,
                earbudsLabel = null,
                speakerphoneOn = true,
                activeLabel = "Speaker"
            )
        }
    }
}

fun isEarbudOrHeadsetDeviceType(type: Int): Boolean {
    if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
        type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
        type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
    ) {
        return true
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        type == AudioDeviceInfo.TYPE_USB_HEADSET
    ) {
        return true
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        type == AudioDeviceInfo.TYPE_BLE_HEADSET
    ) {
        return true
    }
    return false
}

fun isBluetoothEarbudDeviceType(type: Int): Boolean {
    if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
        return true
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        type == AudioDeviceInfo.TYPE_BLE_HEADSET
    ) {
        return true
    }
    return false
}

/**
 * Automatically routes QuadCall audio to connected Bluetooth/wired earbuds when present,
 * and falls back directly to the device speakerphone when no earbuds are connected.
 * Manages voice-communication AudioFocus and respects Android 12+ vs legacy AudioManager APIs
 * without mixing conflicting deprecated calls on Android 12+.
 */
class CallAudioRouter(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var isStarted = false
    private var previousEarbudsConnected: Boolean? = null
    private var manualSpeakerOverride: Boolean? = null
    private var onRouteChanged: ((CallAudioRouteState, Boolean) -> Unit)? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private val _routeState = MutableStateFlow(CallAudioRouteState())
    val routeState: StateFlow<CallAudioRouteState> = _routeState.asStateFlow()

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (focusChange == AudioManager.AUDIOFOCUS_GAIN && isStarted) {
            evaluateAndApply(resetOverrideOnHardwareChange = false)
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            if (!isStarted) return
            evaluateAndApply(resetOverrideOnHardwareChange = true)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            if (!isStarted) return
            evaluateAndApply(resetOverrideOnHardwareChange = true)
        }
    }

    @Synchronized
    fun start(onRouteChanged: ((state: CallAudioRouteState, hardwareChanged: Boolean) -> Unit)? = null) {
        if (onRouteChanged != null) {
            this.onRouteChanged = onRouteChanged
        }
        if (!isStarted) {
            isStarted = true
            previousEarbudsConnected = null
            manualSpeakerOverride = null
            requestVoiceCommunicationFocus()
            runCatching {
                audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
            }.onFailure { err ->
                Log.w(TAG, "Unable to register AudioDeviceCallback: ${err.message}")
            }
        }
        evaluateAndApply(resetOverrideOnHardwareChange = false)
    }

    @Synchronized
    fun refreshFromHardware() {
        if (!isStarted) return
        evaluateAndApply(resetOverrideOnHardwareChange = true)
    }

    @Synchronized
    fun setSpeakerphone(speakerOn: Boolean) {
        manualSpeakerOverride = speakerOn
        evaluateAndApply(resetOverrideOnHardwareChange = false)
    }

    @Synchronized
    fun toggleSpeakerphone(): CallAudioRouteState {
        val current = _routeState.value
        val nextSpeaker = !current.speakerphoneOn
        manualSpeakerOverride = nextSpeaker
        evaluateAndApply(resetOverrideOnHardwareChange = false)
        return _routeState.value
    }

    @Synchronized
    fun stop() {
        if (!isStarted) return
        isStarted = false
        onRouteChanged = null
        previousEarbudsConnected = null
        manualSpeakerOverride = null
        runCatching {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        }
        abandonVoiceCommunicationFocus()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                if (audioManager.isBluetoothScoOn) {
                    audioManager.stopBluetoothSco()
                    audioManager.isBluetoothScoOn = false
                }
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        }
        _routeState.value = CallAudioRouteState()
    }

    private fun requestVoiceCommunicationFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(audioFocusListener, mainHandler)
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "AudioFocus request skipped: ${err.message}")
        }
    }

    private fun abandonVoiceCommunicationFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(audioFocusListener)
            }
        }
    }

    @Synchronized
    private fun evaluateAndApply(resetOverrideOnHardwareChange: Boolean) {
        val earbuds = detectConnectedEarbuds()
        val prevConnected = previousEarbudsConnected
        val hardwareChanged = prevConnected != null && prevConnected != earbuds.connected
        if (resetOverrideOnHardwareChange && hardwareChanged) {
            manualSpeakerOverride = null
        }
        previousEarbudsConnected = earbuds.connected

        val nextState = resolveAutoCallAudioRoute(
            earbuds = earbuds,
            manualSpeakerOverride = manualSpeakerOverride
        )
        _routeState.value = nextState
        applyPlatformAudioRoute(nextState)
        onRouteChanged?.invoke(nextState, hardwareChanged)
    }

    private fun detectConnectedEarbuds(): ConnectedEarbudsInfo {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val commDevices = runCatching { audioManager.availableCommunicationDevices }.getOrDefault(emptyList())
            val preferredCommEarbud = commDevices
                .filter { isEarbudOrHeadsetDeviceType(it.type) }
                .minByOrNull { devicePriority(it.type) }
            if (preferredCommEarbud != null) {
                return deviceInfoToEarbudsInfo(preferredCommEarbud)
            }
        }

        val outputDevices = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        }.getOrDefault(emptyList())

        val preferredEarbud = outputDevices
            .filter { it.isSink && isEarbudOrHeadsetDeviceType(it.type) }
            .minByOrNull { devicePriority(it.type) }

        if (preferredEarbud != null) {
            return deviceInfoToEarbudsInfo(preferredEarbud)
        }

        @Suppress("DEPRECATION")
        val legacyWired = runCatching { audioManager.isWiredHeadsetOn }.getOrDefault(false)
        @Suppress("DEPRECATION")
        val legacyBtSco = runCatching { audioManager.isBluetoothScoOn }.getOrDefault(false)

        return when {
            legacyBtSco -> ConnectedEarbudsInfo(connected = true, displayLabel = "Earbuds", isBluetooth = true)
            legacyWired -> ConnectedEarbudsInfo(connected = true, displayLabel = "Headset", isBluetooth = false)
            else -> ConnectedEarbudsInfo(connected = false)
        }
    }

    private fun deviceInfoToEarbudsInfo(device: AudioDeviceInfo): ConnectedEarbudsInfo {
        val rawProductName = device.productName?.toString()?.trim()
        val label = when {
            !rawProductName.isNullOrBlank() &&
                !rawProductName.equals(Build.MODEL, ignoreCase = true) -> rawProductName.take(18)
            isBluetoothEarbudDeviceType(device.type) -> "Earbuds"
            else -> "Headset"
        }
        return ConnectedEarbudsInfo(
            connected = true,
            displayLabel = label,
            isBluetooth = isBluetoothEarbudDeviceType(device.type)
        )
    }

    private fun applyPlatformAudioRoute(target: CallAudioRouteState) {
        runCatching {
            if (audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val commDevices = audioManager.availableCommunicationDevices
                val chosen = when (target.route) {
                    CallAudioRoute.EARBUDS -> commDevices
                        .filter { isEarbudOrHeadsetDeviceType(it.type) }
                        .minByOrNull { devicePriority(it.type) }
                        ?: commDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    CallAudioRoute.SPEAKER -> commDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    CallAudioRoute.EARPIECE -> commDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                }

                if (chosen != null && audioManager.communicationDevice?.id != chosen.id) {
                    val ok = audioManager.setCommunicationDevice(chosen)
                    if (!ok) {
                        Log.w(TAG, "setCommunicationDevice(${chosen.type}) returned false")
                    }
                }
                return@runCatching
            }

            // Pre-Android 12 legacy routing
            when (target.route) {
                CallAudioRoute.EARBUDS -> {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = false
                    val hasBtEarbuds = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                        .any { it.isSink && isBluetoothEarbudDeviceType(it.type) }
                    if (hasBtEarbuds) {
                        @Suppress("DEPRECATION")
                        if (!audioManager.isBluetoothScoOn) {
                            audioManager.isBluetoothScoOn = true
                            audioManager.startBluetoothSco()
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        if (audioManager.isBluetoothScoOn) {
                            audioManager.stopBluetoothSco()
                            audioManager.isBluetoothScoOn = false
                        }
                    }
                }
                CallAudioRoute.SPEAKER -> {
                    @Suppress("DEPRECATION")
                    if (audioManager.isBluetoothScoOn) {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                    }
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = true
                }
                CallAudioRoute.EARPIECE -> {
                    @Suppress("DEPRECATION")
                    if (audioManager.isBluetoothScoOn) {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                    }
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = false
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to apply audio route ${target.route}: ${err.message}")
        }
    }

    private fun devicePriority(type: Int): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            type == AudioDeviceInfo.TYPE_BLE_HEADSET
        ) {
            return 0
        }
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) return 1
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            type == AudioDeviceInfo.TYPE_USB_HEADSET
        ) {
            return 2
        }
        if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET) return 3
        if (type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES) return 4
        return 99
    }

    private companion object {
        const val TAG = "CallAudioRouter"
    }
}
