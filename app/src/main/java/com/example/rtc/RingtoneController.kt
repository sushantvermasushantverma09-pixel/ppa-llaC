package com.example.rtc

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.R
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Plays QuadCall's custom distinctive ringtone with optional High-Volume Override:
 * even when the device is muted or in silent mode, the ringtone plays on the Alarm/Ring
 * stream at maximum volume, acquires dedicated ringtone audio focus, and synchronously
 * stops/releases MediaPlayer + abandons audio focus before call audio starts.
 */
class RingtoneController(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var mediaPlayer: MediaPlayer? = null
    private var ringtoneFocusRequest: AudioFocusRequest? = null
    private var previousAlarmVolume: Int? = null
    private var previousRingVolume: Int? = null
    private var isPlaying = false

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        ) {
            stopRinging()
        }
    }

    @Synchronized
    fun startRinging(highVolumeOverride: Boolean, vibrate: Boolean) {
        if (isPlaying) return
        stopAllActiveRinging(except = this)
        isPlaying = true
        activeInstances.add(this)

        try {
            if (highVolumeOverride) {
                previousAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                previousRingVolume = audioManager.getStreamVolume(AudioManager.STREAM_RING)
                val maxAlarm = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                runCatching {
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxAlarm, 0)
                }
                runCatching {
                    val maxRing = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING)
                    audioManager.setStreamVolume(AudioManager.STREAM_RING, maxRing, 0)
                }
            }

            val usage = if (highVolumeOverride) {
                AudioAttributes.USAGE_ALARM
            } else {
                AudioAttributes.USAGE_NOTIFICATION_RINGTONE
            }
            requestRingtoneAudioFocus(usage)

            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                appContext.resources.openRawResourceFd(R.raw.quadcall_ringtone).use { afd ->
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                isLooping = true
                if (highVolumeOverride) {
                    setVolume(1.0f, 1.0f)
                }
                prepare()
                start()
            }
            mediaPlayer = player

            if (vibrate) {
                startVibration()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start custom ringtone: ${e.message}")
            stopRinging()
        }
    }

    @Synchronized
    fun stopRinging() {
        isPlaying = false
        activeInstances.remove(this)
        try {
            mediaPlayer?.let { player ->
                runCatching {
                    if (player.isPlaying) {
                        player.stop()
                    }
                }
                runCatching { player.reset() }
                runCatching { player.release() }
            }
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }

        stopVibration()
        abandonRingtoneAudioFocus()

        previousAlarmVolume?.let { prev ->
            runCatching { audioManager.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0) }
            previousAlarmVolume = null
        }
        previousRingVolume?.let { prev ->
            runCatching { audioManager.setStreamVolume(AudioManager.STREAM_RING, prev, 0) }
            previousRingVolume = null
        }
    }

    private fun requestRingtoneAudioFocus(usage: Int) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build()
                ringtoneFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_RING,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        }
    }

    private fun abandonRingtoneAudioFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ringtoneFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                ringtoneFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(focusChangeListener)
            }
        }
    }

    private fun startVibration() {
        val pattern = longArrayOf(0, 450, 250, 450, 900)
        runCatching {
            val vibrator = getVibrator()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0)
            }
        }
    }

    private fun stopVibration() {
        runCatching {
            getVibrator()?.cancel()
        }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    companion object {
        private const val TAG = "RingtoneController"
        private val activeInstances = Collections.newSetFromMap(ConcurrentHashMap<RingtoneController, Boolean>())

        fun stopAllActiveRinging(except: RingtoneController? = null) {
            activeInstances.toList().forEach { controller ->
                if (controller !== except) {
                    runCatching { controller.stopRinging() }
                }
            }
        }
    }
}
