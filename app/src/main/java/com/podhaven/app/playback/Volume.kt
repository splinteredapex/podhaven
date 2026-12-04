package com.podhaven.app.playback

import kotlin.math.pow

/**
 * In-app volume on a logarithmic (perceptual) curve: 100 % = full, each step is a fixed number of dB,
 * 1 % = -45 dB. Gives far finer control at the quiet end than the phone's volume notches.
 */
object Volume {
    private const val RANGE_DB = 45f

    fun gain(pct: Int): Float {
        val p = pct.coerceIn(1, 100)
        if (p == 100) return 1f
        return 10f.pow((p - 100) / 99f * RANGE_DB / 20f)
    }
}
