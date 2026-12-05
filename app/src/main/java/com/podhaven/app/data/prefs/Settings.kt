package com.podhaven.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { DARK, LIGHT, SYSTEM }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.DARK,
    val wifiOnlyDownloads: Boolean = true,
    val autoDeletePlayed: Boolean = true,
    val keepLatestPerShow: Int = 3,
    val storageCapMb: Int = 4096,
    val skipBackSec: Int = 10,
    val skipForwardSec: Int = 30,
    val skipSilence: Boolean = false,
    val volumeBoost: Boolean = false,
    val forceOffline: Boolean = false,
    val refreshHours: Int = 4,
    val autoPlayQueue: Boolean = true,
    /** In-app volume, 1-100 %, on a log curve on top of the phone's volume. */
    val playerVolume: Int = 100,
    /** Accent colour name (see ui.theme.Accent). */
    val accent: String = "TEAL",
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("settings")

class SettingsStore(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val wifiOnly = booleanPreferencesKey("wifi_only")
        val autoDelete = booleanPreferencesKey("auto_delete_played")
        val keepLatest = intPreferencesKey("keep_latest")
        val cap = intPreferencesKey("storage_cap_mb")
        val back = intPreferencesKey("skip_back")
        val fwd = intPreferencesKey("skip_fwd")
        val silence = booleanPreferencesKey("skip_silence")
        val boost = booleanPreferencesKey("volume_boost")
        val forceOffline = booleanPreferencesKey("force_offline")
        val refresh = intPreferencesKey("refresh_hours")
        val autoPlay = booleanPreferencesKey("auto_play_queue")
        val volume = intPreferencesKey("player_volume")
        val accent = stringPreferencesKey("accent")
    }

    val flow: Flow<AppSettings> = context.dataStore.data.map { fromPrefs(it) }

    private fun fromPrefs(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            wifiOnlyDownloads = p[K.wifiOnly] ?: d.wifiOnlyDownloads,
            autoDeletePlayed = p[K.autoDelete] ?: d.autoDeletePlayed,
            keepLatestPerShow = p[K.keepLatest] ?: d.keepLatestPerShow,
            storageCapMb = p[K.cap] ?: d.storageCapMb,
            skipBackSec = p[K.back] ?: d.skipBackSec,
            skipForwardSec = p[K.fwd] ?: d.skipForwardSec,
            skipSilence = p[K.silence] ?: d.skipSilence,
            volumeBoost = p[K.boost] ?: d.volumeBoost,
            forceOffline = p[K.forceOffline] ?: d.forceOffline,
            refreshHours = p[K.refresh] ?: d.refreshHours,
            autoPlayQueue = p[K.autoPlay] ?: d.autoPlayQueue,
            playerVolume = p[K.volume] ?: d.playerVolume,
            accent = p[K.accent] ?: d.accent,
        )
    }

    suspend fun current(): AppSettings = flow.first()

    suspend fun update(block: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val n = block(fromPrefs(p))
            p[K.theme] = n.theme.name
            p[K.wifiOnly] = n.wifiOnlyDownloads
            p[K.autoDelete] = n.autoDeletePlayed
            p[K.keepLatest] = n.keepLatestPerShow
            p[K.cap] = n.storageCapMb
            p[K.back] = n.skipBackSec
            p[K.fwd] = n.skipForwardSec
            p[K.silence] = n.skipSilence
            p[K.boost] = n.volumeBoost
            p[K.forceOffline] = n.forceOffline
            p[K.refresh] = n.refreshHours
            p[K.autoPlay] = n.autoPlayQueue
            p[K.volume] = n.playerVolume
            p[K.accent] = n.accent
            // Night mode was removed in 1.8.0: drop its old saved settings.
            listOf("night_auto", "night_start", "night_end", "night_volume", "night_dim", "night_prev_volume", "night_override")
                .forEach { k -> p.remove(intPreferencesKey(k)); p.remove(booleanPreferencesKey(k)) }
            p.remove(androidx.datastore.preferences.core.longPreferencesKey("night_override_until"))
        }
    }
}
