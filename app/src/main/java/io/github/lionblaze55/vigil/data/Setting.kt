/*
 * How one setting works. You rarely need to touch this file: to add a setting, add one line to
 * AppSettings or RecordSettings (Settings.kt) and one row to ui/SettingsScreen.kt.
 */
package io.github.lionblaze55.vigil.data

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import io.github.lionblaze55.vigil.log.AppLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

/**
 * One saved setting. Read it with [value], follow it with [flow] (or [asState] in a screen), and
 * change it with [set], which also saves it.
 */
class Setting<T : Any>(val key: String, val default: T, initial: T, private val save: (T) -> Unit) {
    private val current = MutableStateFlow(initial)
    val flow: StateFlow<T> = current.asStateFlow()
    val value: T get() = current.value

    /** Changes the setting, saves it and tells everyone following it. */
    fun set(value: T) {
        if (value == current.value) return
        save(value)
        current.value = value
        AppLog.i("Settings", "$key = $value")
    }

    /** For screens: redraws when the setting changes. */
    @Composable
    fun asState(): State<T> = flow.collectAsState()
}

/**
 * A group of settings saved in [prefs]. The functions below make a setting of each type from its
 * key and default. The key is what's written on the phone, so never rename one: people would lose
 * their choice in the next update. SettingsTest checks this.
 */
abstract class SettingsGroup(private val prefs: SharedPreferences) {
    private val all = mutableListOf<Setting<*>>()

    /** Every setting in this group, in the order they were declared. */
    val settings: List<Setting<*>> get() = all

    /** Emits all the values now, and again each time any of them changes. */
    fun changes(): Flow<List<Any>> = combine(all.map { it.flow }) { values -> values.toList() }

    /** An on/off setting. */
    protected fun boolean(key: String, default: Boolean) =
        add(Setting(key, default, prefs.getBoolean(key, default)) { prefs.edit().putBoolean(key, it).apply() })

    /** A whole number. */
    protected fun int(key: String, default: Int) =
        add(Setting(key, default, prefs.getInt(key, default)) { prefs.edit().putInt(key, it).apply() })

    /** A number with decimals. */
    protected fun float(key: String, default: Float) =
        add(Setting(key, default, prefs.getFloat(key, default)) { prefs.edit().putFloat(key, it).apply() })

    /** Text. */
    protected fun text(key: String, default: String) =
        add(Setting(key, default, prefs.getString(key, default) ?: default) { prefs.edit().putString(key, it).apply() })

    /** One of [options], saved by name. A name this version doesn't know means [default]. */
    protected fun <E : Enum<E>> choice(key: String, options: List<E>, default: E): Setting<E> {
        val saved = prefs.getString(key, null)
        val initial = options.firstOrNull { it.name == saved } ?: default
        return add(Setting(key, default, initial) { prefs.edit().putString(key, it.name).apply() })
    }

    private fun <T : Any> add(setting: Setting<T>) = setting.also { all += it }
}
