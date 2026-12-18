package com.echoflow.bots.computer

import android.content.SharedPreferences

/** A [SharedPreferences] that never touches disk, for when encrypted storage can't be opened. */
internal class InMemoryPreferences : SharedPreferences {
    private val values = HashMap<String, Any?>()
    private val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun getAll(): Map<String, *> = synchronized(values) { HashMap(values) }
    override fun getString(key: String, defValue: String?) = synchronized(values) { values[key] as? String ?: defValue }
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: Set<String>?) = synchronized(values) { values[key] as? Set<String> ?: defValues }
    override fun getInt(key: String, defValue: Int) = synchronized(values) { values[key] as? Int ?: defValue }
    override fun getLong(key: String, defValue: Long) = synchronized(values) { values[key] as? Long ?: defValue }
    override fun getFloat(key: String, defValue: Float) = synchronized(values) { values[key] as? Float ?: defValue }
    override fun getBoolean(key: String, defValue: Boolean) = synchronized(values) { values[key] as? Boolean ?: defValue }
    override fun contains(key: String) = synchronized(values) { key in values }
    override fun edit(): SharedPreferences.Editor = Editor()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) { listeners += listener }
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) { listeners -= listener }

    private inner class Editor : SharedPreferences.Editor {
        private val changes = HashMap<String, Any?>()
        private val removed = mutableSetOf<String>()
        private var clear = false

        override fun putString(key: String, value: String?) = apply { changes[key] = value }
        override fun putStringSet(key: String, values: Set<String>?) = apply { changes[key] = values?.toSet() }
        override fun putInt(key: String, value: Int) = apply { changes[key] = value }
        override fun putLong(key: String, value: Long) = apply { changes[key] = value }
        override fun putFloat(key: String, value: Float) = apply { changes[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        override fun remove(key: String) = apply { removed += key }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean {
            synchronized(values) {
                if (clear) values.clear()
                removed.forEach(values::remove)
                changes.forEach { (k, v) -> if (v == null) values.remove(k) else values[k] = v }
            }
            return true
        }
        override fun apply() { commit() }
    }
}
