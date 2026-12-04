package com.podhaven.app.util

import com.podhaven.app.PodhavenApp
import com.podhaven.app.data.prefs.AppSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Calendar

/**
 * Night mode: on between the scheduled times (or by hand). Sets the in-app volume to the night level and
 * puts it back when night ends, unless you changed the volume in the meantime. The phone's own volume is never touched.
 */
class NightMode(private val app: PodhavenApp) {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()
    private val mutex = Mutex()

    fun start() {
        app.appScope.launch { while (true) { evaluate(); delay(30_000) } }
        app.appScope.launch { app.settingsState.collect { evaluate() } }
    }

    /** Flips night mode now. Lasts until the next scheduled start or end (or indefinitely with no schedule). */
    fun toggle() = app.appScope.launch {
        mutex.withLock {
            val s = app.settings.current()
            val now = System.currentTimeMillis()
            val want = !_active.value
            val sched = s.nightAuto && scheduled(s, now)
            app.settings.update {
                if (want == sched) it.copy(nightOverride = 0, nightOverrideUntil = 0)
                else it.copy(nightOverride = if (want) 1 else 2,
                    nightOverrideUntil = if (s.nightAuto) nextBoundary(s, now) else Long.MAX_VALUE)
            }
        }
        evaluate()
    }

    private suspend fun evaluate() = mutex.withLock {
        val s = app.settings.current()
        val now = System.currentTimeMillis()
        val overriding = s.nightOverride != 0 && now < s.nightOverrideUntil
        if (s.nightOverride != 0 && !overriding) app.settings.update { it.copy(nightOverride = 0, nightOverrideUntil = 0) }
        val on = if (overriding) s.nightOverride == 1 else s.nightAuto && scheduled(s, now)
        if (on && s.nightPrevVolume == 0) {
            val prev = app.volumePct.value
            app.volumePct.value = s.nightVolume
            app.settings.update { it.copy(nightPrevVolume = prev, playerVolume = s.nightVolume) }
            AppLog.i("Night", "On: volume $prev% -> ${s.nightVolume}%")
        } else if (!on && s.nightPrevVolume != 0) {
            val untouched = app.volumePct.value == s.nightVolume
            if (untouched) app.volumePct.value = s.nightPrevVolume
            app.settings.update { it.copy(nightPrevVolume = 0, playerVolume = app.volumePct.value) }
            AppLog.i("Night", "Off: volume ${if (untouched) "restored to ${s.nightPrevVolume}%" else "left at ${app.volumePct.value}% (changed by hand)"}")
        }
        _active.value = on
    }

    companion object {
        private fun minuteOfDay(now: Long) = Calendar.getInstance().apply { timeInMillis = now }
            .let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

        fun scheduled(s: AppSettings, now: Long = System.currentTimeMillis()): Boolean {
            val m = minuteOfDay(now); val a = s.nightStartMin; val b = s.nightEndMin
            return when {
                a == b -> false
                a < b -> m in a until b
                else -> m >= a || m < b
            }
        }

        /** Next time the schedule starts or ends. */
        fun nextBoundary(s: AppSettings, now: Long): Long = listOf(s.nightStartMin, s.nightEndMin).minOf { min ->
            Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, min / 60); set(Calendar.MINUTE, min % 60)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
            }.timeInMillis
        }

        fun clock(min: Int) = "%02d:%02d".format(min / 60, min % 60)
    }
}
