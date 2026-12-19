package com.echoflow.bots.computer

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Where the bot computer's settings live: the Nirvana key, the IDs of what EchoFlow created
 * with it, echod's token and the cached signed endpoints. Everything here is a credential or
 * points at one, so it is encrypted at rest (Android Keystore), like EchoFlow's other API keys.
 */
class ComputerStore(context: Context) {
    private val prefs: SharedPreferences = openEncrypted(context.applicationContext)
        // A Keystore change (restore to a new device, cleared credentials) leaves the old file
        // unreadable: start over rather than fail, since everything here can be set up again.
        ?: run { context.applicationContext.deleteSharedPreferences(FILE); openEncrypted(context.applicationContext) }
        // Never fall back to plaintext: without the Keystore the key only lives until the app closes.
        ?: InMemoryPreferences()

    /** False when the Keystore is unavailable and nothing will survive a restart. */
    val persistent: Boolean get() = prefs !is InMemoryPreferences

    private fun openEncrypted(context: Context): SharedPreferences? = runCatching {
        EncryptedSharedPreferences.create(
            context,
            FILE,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrNull()

    var apiKey: String by string("nirvana_api_key")
    var projectId: String by string("nirvana_project_id")
    var region: String by string("nirvana_region", NirvanaApi.REGIONS.first())
    var vmId: String by string("sandbox_vm_id")
    var sandboxId: String by string("sandbox_id")
    var token: String by string("echod_token")
    var installedVersion: Int
        get() = prefs.getInt("installed_version", 0)
        set(value) = prefs.edit().putInt("installed_version", value).apply()
    var execdUrl: String by string("execd_url")
    var echodUrl: String by string("echod_url")
    var endpointsExpireAt: Long
        get() = prefs.getLong("endpoints_expire_at", 0)
        set(value) = prefs.edit().putLong("endpoints_expire_at", value).apply()
    var lastUsedAt: Long
        get() = prefs.getLong("last_used_at", 0)
        set(value) = prefs.edit().putLong("last_used_at", value).apply()
    /** Minutes of no bot activity before the computer pauses itself; 0 keeps it running. */
    var autoPauseMinutes: Int
        get() = prefs.getInt("auto_pause_minutes", 15)
        set(value) = prefs.edit().putInt("auto_pause_minutes", value).apply()
    var runningPerHour: Float
        get() = prefs.getFloat("running_per_hour", 0f)
        set(value) = prefs.edit().putFloat("running_per_hour", value).apply()
    var pausedPerHour: Float
        get() = prefs.getFloat("paused_per_hour", 0f)
        set(value) = prefs.edit().putFloat("paused_per_hour", value).apply()

    val isConnected get() = apiKey.isNotBlank() && projectId.isNotBlank()

    fun clearEndpoints() {
        execdUrl = ""; echodUrl = ""; endpointsExpireAt = 0
    }

    fun clearAll() = prefs.edit().clear().apply()

    private fun string(key: String, default: String = "") = object : kotlin.properties.ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = prefs.getString(key, default) ?: default
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: String) {
            prefs.edit().putString(key, value).apply()
        }
    }

    private companion object {
        const val FILE = "bot_computer_secure"
    }
}
