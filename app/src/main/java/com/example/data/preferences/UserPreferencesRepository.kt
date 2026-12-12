package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppPreferences
import com.example.data.model.ThemeMode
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
        val CHAT_WALLPAPER_URI = stringPreferencesKey("chat_wallpaper_uri")
        val CHAT_MUSIC_URI = stringPreferencesKey("chat_music_uri")
        val BACKGROUND_SETUP_PROMPT_SHOWN = booleanPreferencesKey("background_setup_prompt_shown")
    }

    val preferencesFlow: Flow<AppPreferences> = dataStore.data.map { prefs ->
        AppPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { ThemeMode.fromString(it) } ?: ThemeMode.DARK,
            aiNoiseCancellation = prefs[Keys.AI_NOISE_CANCELLATION] ?: true,
            autoGainControl = prefs[Keys.AUTO_GAIN_CONTROL] ?: true,
            opusCodecEnabled = prefs[Keys.OPUS_CODEC_ENABLED] ?: true,
            spatialAudio = prefs[Keys.SPATIAL_AUDIO] ?: true,
            lowDataMode = prefs[Keys.LOW_DATA_MODE] ?: false,
            highVolumeRingtoneOverride = prefs[Keys.HIGH_VOLUME_RINGTONE] ?: true,
            vibrateOnIncoming = prefs[Keys.VIBRATE_ON_INCOMING] ?: true,
            chatWallpaperUri = prefs[Keys.CHAT_WALLPAPER_URI]?.takeIf { it.isNotBlank() },
            chatMusicUri = prefs[Keys.CHAT_MUSIC_URI]?.takeIf { it.isNotBlank() },
            backgroundSetupPromptShown = prefs[Keys.BACKGROUND_SETUP_PROMPT_SHOWN] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAiNoiseCancellation(enabled: Boolean) {
        dataStore.edit { it[Keys.AI_NOISE_CANCELLATION] = enabled }
    }

    suspend fun setAutoGainControl(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_GAIN_CONTROL] = enabled }
    }

    suspend fun setOpusCodecEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.OPUS_CODEC_ENABLED] = enabled }
    }

    suspend fun setSpatialAudio(enabled: Boolean) {
        dataStore.edit { it[Keys.SPATIAL_AUDIO] = enabled }
    }

    suspend fun setLowDataMode(enabled: Boolean) {
        dataStore.edit { it[Keys.LOW_DATA_MODE] = enabled }
    }

    suspend fun setHighVolumeRingtoneOverride(enabled: Boolean) {
        dataStore.edit { it[Keys.HIGH_VOLUME_RINGTONE] = enabled }
    }

    suspend fun setVibrateOnIncoming(enabled: Boolean) {
        dataStore.edit { it[Keys.VIBRATE_ON_INCOMING] = enabled }
    }

    suspend fun setChatWallpaperUri(uri: String?) {
        dataStore.edit {
            if (uri.isNullOrBlank()) it.remove(Keys.CHAT_WALLPAPER_URI)
            else it[Keys.CHAT_WALLPAPER_URI] = uri
        }
    }

    suspend fun setChatMusicUri(uri: String?) {
        dataStore.edit {
            if (uri.isNullOrBlank()) it.remove(Keys.CHAT_MUSIC_URI)
            else it[Keys.CHAT_MUSIC_URI] = uri
        }
    }

    suspend fun setBackgroundSetupPromptShown(shown: Boolean) {
        dataStore.edit { it[Keys.BACKGROUND_SETUP_PROMPT_SHOWN] = shown }
    }
}
