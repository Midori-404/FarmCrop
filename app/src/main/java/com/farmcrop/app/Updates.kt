package com.farmcrop.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

const val RELEASES_PAGE = "https://github.com/Midori-404/FarmCrop/releases/latest"

/** True when tag (v1.10.0) is newer than the installed version (v1.9.2). Development builds never ask. */
fun isNewer(tag: String, installed: String): Boolean {
    fun parts(version: String) = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$").find(version)?.groupValues?.drop(1)?.map { it.toInt() }
    val new = parts(tag) ?: return false
    val old = parts(installed) ?: return false
    return new.zip(old).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: false
}

/** The newest version on GitHub, or null when this one is the newest or there is no internet. */
suspend fun findUpdate(): String? = withContext(Dispatchers.IO) {
    try {
        val connection = URL("https://api.github.com/repos/Midori-404/FarmCrop/releases/latest").openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        val tag = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).getString("tag_name")
        tag.takeIf { isNewer(it, BuildConfig.VERSION_NAME) }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }
}
