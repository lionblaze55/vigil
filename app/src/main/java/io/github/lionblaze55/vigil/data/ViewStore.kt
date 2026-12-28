/*
 * Remembers each camera's zoom and position on the live screen, so it reopens the way you left it.
 */
package io.github.lionblaze55.vigil.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Where you left each camera's picture: the digital zoom (1 to 6) and how far it's moved, as a
 * share of the window size (so it fits again after rotating). Restored when the camera reopens.
 */
data class ViewState(val zoom: Float = 1f, val panX: Float = 0f, val panY: Float = 0f)

/** Saves [ViewState] per camera in its own small file, so moving the picture never rewrites the camera list. */
class ViewStore(private val prefs: SharedPreferences) {
    constructor(ctx: Context) : this(ctx.getSharedPreferences("view", Context.MODE_PRIVATE))

    /** Where camera [id]'s picture was left. A camera never opened gets the whole picture. */
    fun get(id: String) = ViewState(prefs.getFloat("$id.zoom", 1f), prefs.getFloat("$id.x", 0f), prefs.getFloat("$id.y", 0f))

    /** Saves where camera [id]'s picture is now. */
    fun put(id: String, v: ViewState) {
        prefs.edit().putFloat("$id.zoom", v.zoom).putFloat("$id.x", v.panX).putFloat("$id.y", v.panY).apply()
    }
}
