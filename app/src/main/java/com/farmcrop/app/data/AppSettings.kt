package com.farmcrop.app.data

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

enum class DeviceMode { FARM, OWNER }

/** Small settings stored on this phone only. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("farmcrop_settings", Context.MODE_PRIVATE)

    var deviceMode: DeviceMode?
        get() = prefs.getString(KEY_MODE, null)?.let { DeviceMode.valueOf(it) }
        set(value) = prefs.edit().putString(KEY_MODE, value?.name).apply()

    /** Work start, in minutes after midnight (default 7:00 AM). */
    var workStartMinutes: Int
        get() = prefs.getInt(KEY_START, 7 * 60)
        set(value) = prefs.edit().putInt(KEY_START, value).apply()

    var graceMinutes: Int
        get() = prefs.getInt(KEY_GRACE, 15)
        set(value) = prefs.edit().putInt(KEY_GRACE, value).apply()

    val hasPin: Boolean get() = prefs.contains(KEY_PIN_HASH)

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
        prefs.edit()
            .putString(KEY_PIN_SALT, salt)
            .putString(KEY_PIN_HASH, hash(salt, pin))
            .apply()
    }

    fun checkPin(pin: String): Boolean {
        val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        return prefs.getString(KEY_PIN_HASH, null) == hash(salt, pin)
    }

    private fun hash(salt: String, pin: String): String =
        MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray()).toHex()

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    private companion object {
        const val KEY_MODE = "device_mode"
        const val KEY_START = "work_start_minutes"
        const val KEY_GRACE = "grace_minutes"
        const val KEY_PIN_HASH = "pin_hash"
        const val KEY_PIN_SALT = "pin_salt"
    }
}
