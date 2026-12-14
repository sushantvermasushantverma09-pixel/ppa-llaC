package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppPreferences
import com.example.data.model.ThemeMode
import com.example.data.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.quadCallDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "quadcall_preferences"
)

class UserPreferencesRepository(context: Context) {
    private val dataStore = context.applicationContext.quadCallDataStore

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AI_NOISE_CANCELLATION = booleanPreferencesKey("ai_noise_cancellation")
        val AUTO_GAIN_CONTROL = booleanPreferencesKey("auto_gain_control")
        val OPUS_CODEC_ENABLED = booleanPreferencesKey("opus_codec_enabled")
        val SPATIAL_AUDIO = booleanPreferencesKey("spatial_audio")
        val LOW_DATA_MODE = booleanPreferencesKey("low_data_mode")
        val HIGH_VOLUME_RINGTONE = booleanPreferencesKey("high_volume_ringtone_override")
        val VIBRATE_ON_INCOMING = booleanPreferencesKey("vibrate_on_incoming")
        val MESSAGE_NOTIFICATIONS_ENABLED = booleanPreferencesKey("message_notifications_enabled")
        val CALL_JOIN_LEAVE_SOUNDS_ENABLED = booleanPreferencesKey("call_join_leave_sounds_enabled")
        val SETTINGS_LOCKED = booleanPreferencesKey("settings_locked")
        val CHAT_WALLPAPER_URI = stringPreferencesKey("chat_wallpaper_uri")
        val CHAT_MUSIC_URI = stringPreferencesKey("chat_music_uri")
        val BACKGROUND_SETUP_PROMPT_SHOWN = booleanPreferencesKey("background_setup_prompt_shown")
        val VERIFIED_GOOGLE_OTP_SESSION_KEY = stringPreferencesKey("verified_google_otp_session_key")
        val LEGACY_OWNER_UID = stringPreferencesKey("legacy_preferences_owner_uid")
    }

    private fun userStringKey(userId: String, key: String) =
        stringPreferencesKey("u_${userId}_$key")

    private fun userBoolKey(userId: String, key: String) =
        booleanPreferencesKey("u_${userId}_$key")

    val preferencesFlow: Flow<AppPreferences> = dataStore.data.map { prefs ->
        mapGlobalPreferences(prefs)
    }

    fun preferencesFlowForUser(userId: String?): Flow<AppPreferences> {
        val uid = userId?.takeIf { it.isNotBlank() } ?: return preferencesFlow
        return dataStore.data.map { prefs ->
            mapUserPreferences(prefs, uid)
        }
    }

    private fun mapGlobalPreferences(prefs: Preferences): AppPreferences = AppPreferences(
        themeMode = prefs[Keys.THEME_MODE]?.let { ThemeMode.fromString(it) } ?: ThemeMode.DARK,
        aiNoiseCancellation = prefs[Keys.AI_NOISE_CANCELLATION] ?: true,
        autoGainControl = prefs[Keys.AUTO_GAIN_CONTROL] ?: true,
        opusCodecEnabled = prefs[Keys.OPUS_CODEC_ENABLED] ?: true,
        spatialAudio = prefs[Keys.SPATIAL_AUDIO] ?: true,
        lowDataMode = prefs[Keys.LOW_DATA_MODE] ?: false,
        highVolumeRingtoneOverride = prefs[Keys.HIGH_VOLUME_RINGTONE] ?: true,
        vibrateOnIncoming = prefs[Keys.VIBRATE_ON_INCOMING] ?: true,
        messageNotificationsEnabled = prefs[Keys.MESSAGE_NOTIFICATIONS_ENABLED] ?: true,
        callJoinLeaveSoundsEnabled = prefs[Keys.CALL_JOIN_LEAVE_SOUNDS_ENABLED] ?: true,
        settingsLocked = prefs[Keys.SETTINGS_LOCKED] ?: false,
        chatWallpaperUri = prefs[Keys.CHAT_WALLPAPER_URI]?.takeIf { it.isNotBlank() },
        chatMusicUri = prefs[Keys.CHAT_MUSIC_URI]?.takeIf { it.isNotBlank() },
        backgroundSetupPromptShown = prefs[Keys.BACKGROUND_SETUP_PROMPT_SHOWN] ?: false,
        verifiedGoogleOtpSessionKey = prefs[Keys.VERIFIED_GOOGLE_OTP_SESSION_KEY]?.takeIf { it.isNotBlank() }
    )

    private fun mapUserPreferences(prefs: Preferences, uid: String): AppPreferences {
        val legacyOwner = prefs[Keys.LEGACY_OWNER_UID]
        val canFallbackToGlobal = legacyOwner == null || legacyOwner == uid

        fun readBool(name: String, globalKey: Preferences.Key<Boolean>, default: Boolean): Boolean {
            val scoped = prefs[userBoolKey(uid, name)]
            if (scoped != null) return scoped
            return (if (canFallbackToGlobal) prefs[globalKey] else null) ?: default
        }

        fun readStr(name: String, globalKey: Preferences.Key<String>): String? {
            val scoped = prefs[userStringKey(uid, name)]
            if (scoped != null) return scoped
            return if (canFallbackToGlobal) prefs[globalKey] else null
        }

        return AppPreferences(
            themeMode = readStr("theme_mode", Keys.THEME_MODE)?.let { ThemeMode.fromString(it) } ?: ThemeMode.DARK,
            aiNoiseCancellation = readBool("ai_noise_cancellation", Keys.AI_NOISE_CANCELLATION, true),
            autoGainControl = readBool("auto_gain_control", Keys.AUTO_GAIN_CONTROL, true),
            opusCodecEnabled = readBool("opus_codec_enabled", Keys.OPUS_CODEC_ENABLED, true),
            spatialAudio = readBool("spatial_audio", Keys.SPATIAL_AUDIO, true),
            lowDataMode = readBool("low_data_mode", Keys.LOW_DATA_MODE, false),
            highVolumeRingtoneOverride = readBool("high_volume_ringtone_override", Keys.HIGH_VOLUME_RINGTONE, true),
            vibrateOnIncoming = readBool("vibrate_on_incoming", Keys.VIBRATE_ON_INCOMING, true),
            messageNotificationsEnabled = readBool("message_notifications_enabled", Keys.MESSAGE_NOTIFICATIONS_ENABLED, true),
            callJoinLeaveSoundsEnabled = readBool("call_join_leave_sounds_enabled", Keys.CALL_JOIN_LEAVE_SOUNDS_ENABLED, true),
            settingsLocked = readBool("settings_locked", Keys.SETTINGS_LOCKED, false),
            chatWallpaperUri = readStr("chat_wallpaper_uri", Keys.CHAT_WALLPAPER_URI)?.takeIf { it.isNotBlank() },
            chatMusicUri = readStr("chat_music_uri", Keys.CHAT_MUSIC_URI)?.takeIf { it.isNotBlank() },
            backgroundSetupPromptShown = prefs[Keys.BACKGROUND_SETUP_PROMPT_SHOWN] ?: false,
            verifiedGoogleOtpSessionKey = prefs[Keys.VERIFIED_GOOGLE_OTP_SESSION_KEY]?.takeIf { it.isNotBlank() }
        )
    }

    private fun MutablePreferences.claimLegacyOwnerIfUnset(uid: String) {
        if (this[Keys.LEGACY_OWNER_UID] == null) {
            this[Keys.LEGACY_OWNER_UID] = uid
        }
    }

    suspend fun applyCloudSettings(userId: String, settings: UserSettings) {
        val uid = userId.trim()
        if (uid.isEmpty()) return
        dataStore.edit { prefs ->
            prefs.claimLegacyOwnerIfUnset(uid)
            val cleanTheme = ThemeMode.fromString(settings.themeMode).name
            prefs[userStringKey(uid, "theme_mode")] = cleanTheme
            prefs[userBoolKey(uid, "ai_noise_cancellation")] = settings.aiNoiseCancellation
            prefs[userBoolKey(uid, "auto_gain_control")] = settings.autoGainControl
            prefs[userBoolKey(uid, "opus_codec_enabled")] = settings.opusCodecEnabled
            prefs[userBoolKey(uid, "spatial_audio")] = settings.spatialAudio
            prefs[userBoolKey(uid, "low_data_mode")] = settings.lowDataMode
            prefs[userBoolKey(uid, "high_volume_ringtone_override")] = settings.highVolumeRingtoneOverride
            prefs[userBoolKey(uid, "vibrate_on_incoming")] = settings.vibrateOnIncoming
            prefs[userBoolKey(uid, "message_notifications_enabled")] = settings.messageNotificationsEnabled
            prefs[userBoolKey(uid, "call_join_leave_sounds_enabled")] = settings.callJoinLeaveSoundsEnabled
            prefs[userBoolKey(uid, "settings_locked")] = settings.settingsLocked

            val wallpaper = settings.chatWallpaperUri?.takeIf { it.isNotBlank() }
            if (wallpaper == null) prefs.remove(userStringKey(uid, "chat_wallpaper_uri"))
            else prefs[userStringKey(uid, "chat_wallpaper_uri")] = wallpaper

            val music = settings.chatMusicUri?.takeIf { it.isNotBlank() }
            if (music == null) prefs.remove(userStringKey(uid, "chat_music_uri"))
            else prefs[userStringKey(uid, "chat_music_uri")] = music

            // Mirror active user's settings to global keys for startup theme & FCM alerts
            prefs[Keys.THEME_MODE] = cleanTheme
            prefs[Keys.AI_NOISE_CANCELLATION] = settings.aiNoiseCancellation
            prefs[Keys.AUTO_GAIN_CONTROL] = settings.autoGainControl
            prefs[Keys.OPUS_CODEC_ENABLED] = settings.opusCodecEnabled
            prefs[Keys.SPATIAL_AUDIO] = settings.spatialAudio
            prefs[Keys.LOW_DATA_MODE] = settings.lowDataMode
            prefs[Keys.HIGH_VOLUME_RINGTONE] = settings.highVolumeRingtoneOverride
            prefs[Keys.VIBRATE_ON_INCOMING] = settings.vibrateOnIncoming
            prefs[Keys.MESSAGE_NOTIFICATIONS_ENABLED] = settings.messageNotificationsEnabled
            prefs[Keys.CALL_JOIN_LEAVE_SOUNDS_ENABLED] = settings.callJoinLeaveSoundsEnabled
            prefs[Keys.SETTINGS_LOCKED] = settings.settingsLocked
            if (wallpaper == null) prefs.remove(Keys.CHAT_WALLPAPER_URI) else prefs[Keys.CHAT_WALLPAPER_URI] = wallpaper
            if (music == null) prefs.remove(Keys.CHAT_MUSIC_URI) else prefs[Keys.CHAT_MUSIC_URI] = music
        }
    }

    suspend fun setThemeMode(mode: ThemeMode, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userStringKey(uid, "theme_mode")] = mode.name
            }
        }
    }

    suspend fun setAiNoiseCancellation(enabled: Boolean, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.AI_NOISE_CANCELLATION] = enabled
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userBoolKey(uid, "ai_noise_cancellation")] = enabled
            }
        }
    }

    suspend fun setAutoGainControl(enabled: Boolean, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.AUTO_GAIN_CONTROL] = enabled
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userBoolKey(uid, "auto_gain_control")] = enabled
            }
        }
    }

    suspend fun setOpusCodecEnabled(enabled: Boolean, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.OPUS_CODEC_ENABLED] = enabled
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userBoolKey(uid, "opus_codec_enabled")] = enabled
            }
        }
    }

    suspend fun setSpatialAudio(enabled: Boolean, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.SPATIAL_AUDIO] = enabled
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userBoolKey(uid, "spatial_audio")] = enabled
            }
        }
    }

    suspend fun setLowDataMode(enabled: Boolean, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.LOW_DATA_MODE] = enabled
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userBoolKey(uid, "low_data_mode")] = enabled
            }
        }
    }

    suspend fun setHighVolumeRingtoneOverride(enabled: Boolean, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.HIGH_VOLUME_RINGTONE] = enabled
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userBoolKey(uid, "high_volume_ringtone_override")] = enabled
            }
        }
    }

    suspend fun setVibrateOnIncoming(enabled: Boolean, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.VIBRATE_ON_INCOMING] = enabled
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userBoolKey(uid, "vibrate_on_incoming")] = enabled
            }
        }
    }

    suspend fun setMessageNotificationsEnabled(enabled: Boolean, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.MESSAGE_NOTIFICATIONS_ENABLED] = enabled
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userBoolKey(uid, "message_notifications_enabled")] = enabled
            }
        }
    }

    suspend fun setCallJoinLeaveSoundsEnabled(enabled: Boolean, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.CALL_JOIN_LEAVE_SOUNDS_ENABLED] = enabled
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userBoolKey(uid, "call_join_leave_sounds_enabled")] = enabled
            }
        }
    }

    suspend fun setSettingsLocked(locked: Boolean, userId: String? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.SETTINGS_LOCKED] = locked
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                prefs[userBoolKey(uid, "settings_locked")] = locked
            }
        }
    }

    suspend fun setChatWallpaperUri(uri: String?, userId: String? = null) {
        dataStore.edit { prefs ->
            if (uri.isNullOrBlank()) prefs.remove(Keys.CHAT_WALLPAPER_URI)
            else prefs[Keys.CHAT_WALLPAPER_URI] = uri
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                val key = userStringKey(uid, "chat_wallpaper_uri")
                if (uri.isNullOrBlank()) prefs.remove(key) else prefs[key] = uri
            }
        }
    }

    suspend fun setChatMusicUri(uri: String?, userId: String? = null) {
        dataStore.edit { prefs ->
            if (uri.isNullOrBlank()) prefs.remove(Keys.CHAT_MUSIC_URI)
            else prefs[Keys.CHAT_MUSIC_URI] = uri
            userId?.takeIf { it.isNotBlank() }?.let { uid ->
                prefs.claimLegacyOwnerIfUnset(uid)
                val key = userStringKey(uid, "chat_music_uri")
                if (uri.isNullOrBlank()) prefs.remove(key) else prefs[key] = uri
            }
        }
    }

    suspend fun setBackgroundSetupPromptShown(shown: Boolean) {
        dataStore.edit { it[Keys.BACKGROUND_SETUP_PROMPT_SHOWN] = shown }
    }

    suspend fun setVerifiedGoogleOtpSessionKey(sessionKey: String?) {
        dataStore.edit {
            if (sessionKey.isNullOrBlank()) it.remove(Keys.VERIFIED_GOOGLE_OTP_SESSION_KEY)
            else it[Keys.VERIFIED_GOOGLE_OTP_SESSION_KEY] = sessionKey
        }
    }
}
