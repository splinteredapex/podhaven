package com.podhaven.app.playback

import android.content.Context
import android.database.ContentObserver
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.ceil
import kotlin.math.pow

/**
 * One volume, 1-100 %, that is always what you hear. It drives the phone's media volume directly, and adds a
 * small in-app trim between the phone's steps so every 1 % is a real, even change. Press the phone's volume
 * buttons and the slider follows. (Before 1.8.0 the slider was a % of the phone volume, so the same setting
 * sounded completely different whenever the phone volume changed.)
 */
class AppVolume(context: Context) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val stream = AudioManager.STREAM_MUSIC
    private val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
    private val min = if (Build.VERSION.SDK_INT >= 28) am.getStreamMinVolume(stream) else 0

    /** Size of one phone volume step, in slider %. */
    val stepPct: Int get() = 100 / max + 1

    private val _level = MutableStateFlow(fromIndex(am.getStreamVolume(stream)))
    /** What the slider shows, 1-100. */
    val level: StateFlow<Int> = _level.asStateFlow()
    private val _trim = MutableStateFlow(1f)
    /** Player gain (0-1) applied on top of the phone's step. */
    val trim: StateFlow<Float> = _trim.asStateFlow()

    /** Phone step we last set; any other change came from the volume buttons. */
    private var ourIndex = -1

    init {
        context.contentResolver.registerContentObserver(
            android.provider.Settings.System.CONTENT_URI, true,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = syncFromPhone()
            },
        )
    }

    /** Re-reads the phone volume; if it changed outside the app, the slider follows and the trim resets. */
    fun syncFromPhone() {
        val idx = am.getStreamVolume(stream)
        if (idx == ourIndex) return
        ourIndex = -1
        _trim.value = 1f
        _level.value = fromIndex(idx)
    }

    /** Sets the volume to [pct] (1-100). */
    fun set(pct: Int) {
        val l = pct.coerceIn(1, 100)
        val p = l / 100f * max                                 // position in phone steps, e.g. 7.4 of 15
        val idx = ceil(p).toInt().coerceIn(maxOf(1, min), max)
        val frac = (p - (idx - 1)).coerceIn(0f, 1f)            // how far into this step
        val hi = db(idx); val lo = if (idx - 1 >= maxOf(1, min)) db(idx - 1) else hi - 6f
        val target = lo + frac * (hi - lo)
        ourIndex = idx
        if (am.getStreamVolume(stream) != idx) runCatching { am.setStreamVolume(stream, idx, 0) }
        _trim.value = 10f.pow((target - hi) / 20f).coerceIn(0.01f, 1f)
        _level.value = l
    }

    private fun fromIndex(idx: Int) = (idx * 100f / max).toInt().coerceIn(1, 100)

    /** dB of a phone volume step on the speaker curve; an even 50 dB spread if the phone won't say. */
    private fun db(idx: Int): Float {
        val fallback = -(max - idx) * (50f / max)
        if (Build.VERSION.SDK_INT < 28) return fallback
        val v = runCatching { am.getStreamVolumeDb(stream, idx, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) }.getOrNull()
        return if (v == null || v.isNaN() || v.isInfinite() || v > 0.5f) fallback else v
    }
}
