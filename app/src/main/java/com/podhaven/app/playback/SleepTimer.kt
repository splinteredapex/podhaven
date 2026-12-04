package com.podhaven.app.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SleepState {
    data object Off : SleepState
    data class At(val endsAtMs: Long) : SleepState
    data object EndOfEpisode : SleepState
}

class SleepTimer {
    private val _state = MutableStateFlow<SleepState>(SleepState.Off)
    val state: StateFlow<SleepState> = _state.asStateFlow()

    fun setMinutes(min: Int) { _state.value = SleepState.At(System.currentTimeMillis() + min * 60_000L) }
    fun endOfEpisode() { _state.value = SleepState.EndOfEpisode }
    fun cancel() { _state.value = SleepState.Off }

    /** Adds time to a running countdown (shake to extend). */
    fun extend(min: Int) {
        val st = _state.value as? SleepState.At ?: return
        _state.value = SleepState.At(maxOf(st.endsAtMs, System.currentTimeMillis()) + min * 60_000L)
    }
}
