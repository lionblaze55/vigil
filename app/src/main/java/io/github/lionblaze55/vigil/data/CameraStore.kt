/*
 * The saved camera list. It's kept as JSON in a preferences file, with the passwords stored
 * separately and encrypted (see Secrets.kt).
 */
package io.github.lionblaze55.vigil.data

import android.content.Context
import android.content.SharedPreferences
import io.github.lionblaze55.vigil.log.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** The saved cameras, in the order shown on the home screen. */
class CameraStore(private val prefs: SharedPreferences, private val secrets: SecretStore) {
    constructor(ctx: Context) : this(ctx.getSharedPreferences("cameras", Context.MODE_PRIVATE), Secrets(ctx))

    private val _cameras = MutableStateFlow(load())
    val cameras: StateFlow<List<CameraConfig>> = _cameras.asStateFlow()

    /** The camera with this [id], or null if it was removed. */
    fun get(id: String): CameraConfig? = _cameras.value.firstOrNull { it.id == id }

    /** Adds [cam], or replaces the camera with the same id. */
    fun save(cam: CameraConfig) {
        val list = _cameras.value.toMutableList()
        val i = list.indexOfFirst { it.id == cam.id }
        if (i >= 0) list[i] = cam else list += cam
        write(list)
    }

    /** Removes a camera and its password. Its clips stay (see ClipLibrary). */
    fun delete(id: String) {
        secrets.remove("pw.$id")
        write(_cameras.value.filterNot { it.id == id })
    }

    /** Changes one camera in place, like `update(id) { it.copy(recording = true) }`. */
    fun update(id: String, block: (CameraConfig) -> CameraConfig) {
        get(id)?.let { save(block(it)) }
    }

    private fun write(list: List<CameraConfig>) {
        val arr = JSONArray()
        for (c in list) {
            arr.put(c.toJson())
            // Only when it changed. If a saved password can't be read for a moment, it loads as
            // empty, and saving that here would wipe the good one.
            if (c.password != get(c.id)?.password) secrets.put("pw.${c.id}", c.password)
        }
        prefs.edit().putString("list", arr.toString()).apply()
        _cameras.value = list
    }

    private fun load(): List<CameraConfig> {
        val arr = runCatching { JSONArray(prefs.getString("list", "[]")) }
            .onFailure { AppLog.w("Cameras", "couldn't read the camera list", it) }
            .getOrElse { JSONArray() }
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            CameraConfig.fromJson(o, secrets.get("pw.${o.optString("id")}").orEmpty())
        }
    }
}
