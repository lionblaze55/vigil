/* A SharedPreferences that lives in memory, so the stores can be tested without a phone. */
package io.github.lionblaze55.vigil

import android.content.SharedPreferences

class FakePrefs(vararg saved: Pair<String, Any>) :
    SharedPreferences,
    SharedPreferences.Editor {
    val values = mutableMapOf(*saved)

    override fun getAll(): Map<String, *> = values

    override fun getString(key: String, default: String?) = values[key] as String? ?: default

    override fun getInt(key: String, default: Int) = values[key] as Int? ?: default

    override fun getLong(key: String, default: Long) = values[key] as Long? ?: default

    override fun getFloat(key: String, default: Float) = values[key] as Float? ?: default

    override fun getBoolean(key: String, default: Boolean) = values[key] as Boolean? ?: default

    override fun getStringSet(key: String, default: Set<String>?) = error("not used")

    override fun contains(key: String) = key in values

    override fun edit(): SharedPreferences.Editor = this

    override fun putString(key: String, value: String?) = put(key, value)

    override fun putInt(key: String, value: Int) = put(key, value)

    override fun putLong(key: String, value: Long) = put(key, value)

    override fun putFloat(key: String, value: Float) = put(key, value)

    override fun putBoolean(key: String, value: Boolean) = put(key, value)

    override fun putStringSet(key: String, value: Set<String>?) = error("not used")

    override fun remove(key: String) = put(key, null)

    override fun clear(): SharedPreferences.Editor {
        values.clear()
        return this
    }

    override fun commit() = true

    override fun apply() {}

    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    private fun put(key: String, value: Any?): SharedPreferences.Editor {
        if (value == null) values.remove(key) else values[key] = value
        return this
    }
}
