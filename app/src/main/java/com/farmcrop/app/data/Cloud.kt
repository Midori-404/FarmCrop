package com.farmcrop.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpReply(val code: Int, val body: String)

/** Sends one POST to the online database. Throws IOException when there is no internet. */
fun interface Http {
    fun post(path: String, token: String?, json: String): HttpReply
}

object SupabaseHttp : Http {
    private const val URL_BASE = "https://yqtpmpapifliurikfric.supabase.co"

    // Safe to publish: this key opens nothing by itself. The database rules in supabase/migrations decide.
    private const val PUBLISHABLE_KEY = "sb_publishable_RPSK4xmKUathTZvnr4kcFA_QsymSSJp"

    override fun post(path: String, token: String?, json: String): HttpReply {
        val connection = URL(URL_BASE + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.doOutput = true
            connection.setRequestProperty("apikey", PUBLISHABLE_KEY)
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json")
            // A record whose id is already saved is skipped, so sending it twice is harmless.
            // shortcut: new records only, edits are ignored too; use merge-duplicates once edits upload (Phase 2)
            connection.setRequestProperty("Prefer", "resolution=ignore-duplicates,return=minimal")
            connection.outputStream.use { it.write(json.toByteArray()) }
            val code = connection.responseCode
            val stream = if (code < 400) connection.inputStream else connection.errorStream
            return HttpReply(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }
}

/** This phone's login, and the sending of records that wait in the outbox. */
class Cloud(context: Context, private val outbox: OutboxDao, private val http: Http = SupabaseHttp) {
    private val prefs = context.getSharedPreferences("farmcrop_session", Context.MODE_PRIVATE)
    private val currentRole = MutableStateFlow(prefs.getString(KEY_ROLE, null))
    private val uploading = Mutex()

    /** "owner" or "farm"; null when signed out. */
    val role: StateFlow<String?> = currentRole

    /** Returns null when signed in, or the message to show. */
    suspend fun signIn(email: String, password: String): String? = withContext(Dispatchers.IO) {
        try {
            val login = JSONObject().put("email", email.trim()).put("password", password)
            val reply = http.post("/auth/v1/token?grant_type=password", null, login.toString())
            when {
                "invalid_credentials" in reply.body -> "Wrong email or password."
                reply.code != 200 -> "Could not sign in (error ${reply.code})."
                !saveSession(reply.body) -> "This login is not set up as Owner or Farm yet."
                else -> null
            }
        } catch (_: IOException) {
            "No internet. Connect and try again."
        }
    }

    /** Waiting records stay on the phone and are sent after the next sign-in. */
    fun signOut() {
        prefs.edit().clear().apply()
        currentRole.value = null
    }

    /** Sends the waiting records, oldest first. False when some must be tried again later. */
    suspend fun uploadAll(): Boolean = withContext(Dispatchers.IO) {
        uploading.withLock {
            try {
                for (item in outbox.all()) {
                    val reply = send(item) ?: return@withLock true
                    when {
                        reply.code in 200..299 -> outbox.delete(item.seq)
                        reply.code >= 500 || reply.code == 408 || reply.code == 429 -> return@withLock false
                        // Refused: keep the record and show why, but let the others through.
                        else -> outbox.setError(item.seq, "Error ${reply.code}: ${reply.body.take(200)}")
                    }
                }
                outbox.all().isEmpty()
            } catch (_: IOException) {
                false
            }
        }
    }

    /** Null when signed out. */
    private fun send(item: OutboxItem): HttpReply? {
        val path = "/rest/v1/${item.tableName}"
        val token = prefs.getString(KEY_ACCESS, null) ?: return null
        val reply = http.post(path, token, item.json)
        if (reply.code != 401) return reply
        // The access token lasts about an hour; trade the refresh token for a new one.
        if (!refresh()) return null
        return http.post(path, prefs.getString(KEY_ACCESS, null), item.json)
    }

    private fun refresh(): Boolean {
        val body = JSONObject().put("refresh_token", prefs.getString(KEY_REFRESH, null))
        val reply = http.post("/auth/v1/token?grant_type=refresh_token", null, body.toString())
        if (reply.code == 429 || reply.code >= 500) throw IOException("Refresh failed: ${reply.code}")
        val ok = reply.code == 200 && saveSession(reply.body)
        if (!ok) signOut()
        return ok
    }

    private fun saveSession(body: String): Boolean {
        val json = JSONObject(body)
        val role = json.getJSONObject("user").optJSONObject("app_metadata")?.optString("role")
        if (role != "owner" && role != "farm") return false
        prefs.edit()
            .putString(KEY_ACCESS, json.getString("access_token"))
            .putString(KEY_REFRESH, json.getString("refresh_token"))
            .putString(KEY_ROLE, role)
            .commit()
        currentRole.value = role
        return true
    }

    private companion object {
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_ROLE = "role"
    }
}
