/*
 * What each camera's recorder is doing right now. The recorders write it and the screens read it.
 */
package io.github.lionblaze55.vigil.record

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** What a camera's recorder is doing, shown on its card and the live screen. */
data class RecStatus(
    val state: State = State.CONNECTING,
    /** Motion right now (from whichever source). */
    val motion: Boolean = false,
    /** A clip is being written. */
    val writing: Boolean = false,
    /** Why it isn't working, while state is ERROR. */
    val message: String? = null
) {
    enum class State { CONNECTING, WATCHING, ERROR }
}

/** Recorder status per camera id. A camera that isn't recording has no entry. */
object RecorderState {
    private val _all = MutableStateFlow<Map<String, RecStatus>>(emptyMap())
    val all: StateFlow<Map<String, RecStatus>> = _all

    /** Called by the recorder. Null removes the camera, once its recorder has stopped. */
    internal fun set(id: String, s: RecStatus?) = _all.update { if (s == null) it - id else it + (id to s) }
}
