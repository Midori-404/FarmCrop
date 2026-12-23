package com.farmcrop.app.data

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

enum class DeviceMode { FARM, OWNER }

/** Small settings stored on this phone only. Work hours and pay rules are in the online settings. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("farmcrop_settings", Context.MODE_PRIVATE)

    var deviceMode: DeviceMode?
        get() = prefs.getString(KEY_MODE, null)?.let { DeviceMode.valueOf(it) }
        set(value) = prefs.edit().putString(KEY_MODE, value?.name).apply()

    var filipino: Boolean
        get() = prefs.getBoolean(KEY_FILIPINO, false)
        set(value) = prefs.edit().putBoolean(KEY_FILIPINO, value).apply()

    /** Alerts already shown as a notification on this phone. */
    var shownAlerts: Set<String>
        get() = prefs.getStringSet(KEY_ALERTS, emptySet())!!.toSet()
        set(value) = prefs.edit().putStringSet(KEY_ALERTS, value).apply()

    /** Makes this phone's photo-check times unpredictable. */
    val checkSecret: Long
        get() {
            if (!prefs.contains(KEY_SECRET)) prefs.edit().putLong(KEY_SECRET, SecureRandom().nextLong()).commit()
            return prefs.getLong(KEY_SECRET, 0)
        }

    val hasPin: Boolean get() = prefs.contains(KEY_PIN)

    fun setPin(pin: String) = prefs.edit().putString(KEY_PIN, hashPin(pin)).apply()

    fun checkPin(pin: String): Boolean = checkPin(pin, prefs.getString(KEY_PIN, null))

    private companion object {
        const val KEY_MODE = "device_mode"
        const val KEY_FILIPINO = "filipino"
        const val KEY_ALERTS = "shown_alerts"
        const val KEY_SECRET = "check_secret"
        const val KEY_PIN = "pin"
    }
}

/** "salt:sha256(salt:pin)", the same as on the website. */
fun hashPin(pin: String, salt: String = newId()): String =
    salt + ":" + MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray()).joinToString("") { "%02x".format(it) }

fun checkPin(pin: String, saved: String?): Boolean = saved != null && hashPin(pin, saved.substringBefore(':')) == saved
