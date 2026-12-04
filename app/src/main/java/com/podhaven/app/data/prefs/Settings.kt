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
    /** Night mode: on automatically between these minutes-of-day (local time). */
    val nightAuto: Boolean = true,
    val nightStartMin: Int = 22 * 60,
    val nightEndMin: Int = 7 * 60,
    /** In-app volume % applied when night mode starts. */
    val nightVolume: Int = 35,
    /** Lower screen brightness while the app is open at night. */
    val nightDimScreen: Boolean = true,
    /** Volume to restore when night mode ends; 0 = night volume not applied. */
    val nightPrevVolume: Int = 0,
    /** Manual override: 0 none, 1 forced on, 2 forced off, until [nightOverrideUntil]. */
    val nightOverride: Int = 0,
    val nightOverrideUntil: Long = 0,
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
        val nightAuto = booleanPreferencesKey("night_auto")
        val nightStart = intPreferencesKey("night_start")
        val nightEnd = intPreferencesKey("night_end")
        val nightVolume = intPreferencesKey("night_volume")
        val nightDim = booleanPreferencesKey("night_dim")
        val nightPrev = intPreferencesKey("night_prev_volume")
        val nightOverride = intPreferencesKey("night_override")
        val nightOverrideUntil = androidx.datastore.preferences.core.longPreferencesKey("night_override_until")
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
            nightAuto = p[K.nightAuto] ?: d.nightAuto,
            nightStartMin = p[K.nightStart] ?: d.nightStartMin,
            nightEndMin = p[K.nightEnd] ?: d.nightEndMin,
            nightVolume = p[K.nightVolume] ?: d.nightVolume,
            nightDimScreen = p[K.nightDim] ?: d.nightDimScreen,
            nightPrevVolume = p[K.nightPrev] ?: d.nightPrevVolume,
            nightOverride = p[K.nightOverride] ?: d.nightOverride,
            nightOverrideUntil = p[K.nightOverrideUntil] ?: d.nightOverrideUntil,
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
            p[K.nightAuto] = n.nightAuto
            p[K.nightStart] = n.nightStartMin
            p[K.nightEnd] = n.nightEndMin
            p[K.nightVolume] = n.nightVolume
            p[K.nightDim] = n.nightDimScreen
            p[K.nightPrev] = n.nightPrevVolume
            p[K.nightOverride] = n.nightOverride
            p[K.nightOverrideUntil] = n.nightOverrideUntil
        }
    }
}
