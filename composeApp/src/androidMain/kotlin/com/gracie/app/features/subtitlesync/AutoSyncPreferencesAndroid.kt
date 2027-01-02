package com.gracie.app.features.subtitlesync

import android.content.Context
import com.gracie.app.core.storage.ProfileScopedKey
import com.gracie.app.features.subtitlesync.bubble.AutoSyncBubbleToastsAndroid
import com.gracie.app.features.player.PlaybackBufferAndroid
import com.gracie.app.features.player.audiosync.AudioSyncFallback
import com.gracie.app.features.player.AudioSyncSettings as PlayerAudioSyncSettings

internal object AutoSyncPreferencesAndroid {
    private const val preferencesName = "nuvio_autosync_settings"
    private const val preferredSubtitleAutoSyncOnStartKey =
        "preferred_subtitle_auto_sync_on_start"
    private const val aggressiveModeKey = "auto_sync_aggressive_mode"
    private const val debugLogsEnabledKey = "auto_sync_debug_logs_enabled"
    private const val syncToleranceMsKey = "auto_sync_tolerance_ms"

    // The Nuvio Reshape / AutoSync rows ("Sample across the film on mobile data", "Show
    // AudioSync statistics") use player.AudioSyncSettings, whose persistence was never
    // installed, so they reset on every launch. Its own file keeps its keys apart from the
    // audiosync.AudioSyncSettings keys in "nuvio_audio_sync_settings".
    private const val playerAudioSyncPreferencesName = "nuvio_audio_sync_player_settings"

    fun initialize(context: Context) {
        AudioSyncFallback.initialize(context)
        PlaybackBufferAndroid.initialize(context)
        AutoSyncBubbleToastsAndroid.initialize(context)
        val playerAudioSyncPreferences =
            context.getSharedPreferences(playerAudioSyncPreferencesName, Context.MODE_PRIVATE)
        PlayerAudioSyncSettings.installPersistence(
            load = { key ->
                if (playerAudioSyncPreferences.contains(key)) {
                    playerAudioSyncPreferences.getBoolean(key, false)
                } else {
                    null
                }
            },
            save = { key, value ->
                playerAudioSyncPreferences.edit().putBoolean(key, value).apply()
            },
        )
        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        AutoSyncPreferencesRepository.installPersistence(
            load = {
                val key = ProfileScopedKey.of(preferredSubtitleAutoSyncOnStartKey)
                if (preferences.contains(key)) {
                    preferences.getBoolean(key, false)
                } else {
                    null
                }
            },
            save = { enabled ->
                preferences
                    .edit()
                    .putBoolean(ProfileScopedKey.of(preferredSubtitleAutoSyncOnStartKey), enabled)
                    .apply()
            },
            loadAggressiveMode = {
                val key = ProfileScopedKey.of(aggressiveModeKey)
                if (preferences.contains(key)) {
                    preferences.getBoolean(key, true)
                } else {
                    null
                }
            },
            saveAggressiveMode = { enabled ->
                preferences
                    .edit()
                    .putBoolean(ProfileScopedKey.of(aggressiveModeKey), enabled)
                    .apply()
            },
            loadDebugLogs = {
                val key = ProfileScopedKey.of(debugLogsEnabledKey)
                if (preferences.contains(key)) {
                    preferences.getBoolean(key, false)
                } else {
                    null
                }
            },
            saveDebugLogs = { enabled ->
                preferences
                    .edit()
                    .putBoolean(ProfileScopedKey.of(debugLogsEnabledKey), enabled)
                    .apply()
            },
            loadSyncToleranceMs = {
                val key = ProfileScopedKey.of(syncToleranceMsKey)
                if (preferences.contains(key)) preferences.getInt(key, 0) else null
            },
            saveSyncToleranceMs = { toleranceMs ->
                preferences
                    .edit()
                    .putInt(ProfileScopedKey.of(syncToleranceMsKey), toleranceMs)
                    .apply()
            },
        )
    }
}
