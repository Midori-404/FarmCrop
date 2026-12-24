package com.farmcrop.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonObject
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpRequest(
    val method: String,
    val path: String,
    val token: String?,
    val body: ByteArray? = null,
    val type: String = "application/json",
    val prefer: String? = null,
)

class HttpReply(val code: Int, val bytes: ByteArray) {
    val body: String get() = bytes.decodeToString()
}

/** Talks to the online database. Throws IOException when there is no internet. */
fun interface Http {
    fun send(request: HttpRequest): HttpReply
}

const val PAGE = 1000

/** Supabase gives at most 1000 rows at a time; this reads them all. The query needs a complete order. */
suspend inline fun <reified T> allPages(read: suspend (page: String) -> String): List<T> {
    val rows = mutableListOf<T>()
    do {
        val page = json.decodeFromString<List<T>>(read("limit=$PAGE&offset=${rows.size}"))
        rows += page
    } while (page.size == PAGE)
    return rows
}

/** The online database said no. The message is meant for the user. */
class CloudException(message: String) : Exception(message)

object SupabaseHttp : Http {
    private const val URL_BASE = "https://yqtpmpapifliurikfric.supabase.co"

    // Safe to publish: this key opens nothing by itself. The database rules in supabase/migrations decide.
    private const val PUBLISHABLE_KEY = "sb_publishable_RPSK4xmKUathTZvnr4kcFA_QsymSSJp"

    override fun send(request: HttpRequest): HttpReply {
        val connection = URL(URL_BASE + request.path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = request.method
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("apikey", PUBLISHABLE_KEY)
            request.token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            request.prefer?.let { connection.setRequestProperty("Prefer", it) }
            request.body?.let { body ->
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", request.type)
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            val stream = if (code < 400) connection.inputStream else connection.errorStream
            return HttpReply(code, stream?.use { it.readBytes() } ?: ByteArray(0))
        } finally {
            connection.disconnect()
        }
    }
}

/** This phone's login, and everything that is sent to or read from the online database. */
class Cloud(context: Context, private val outbox: OutboxDao, private val photos: File, private val http: Http = SupabaseHttp) {
    private val prefs = context.getSharedPreferences("farmcrop_session", Context.MODE_PRIVATE)
    private val currentRole = MutableStateFlow(prefs.getString(KEY_ROLE, null))
    private val accessToken: String? get() = prefs.getString(KEY_ACCESS, null)

    /** "owner" or "farm"; null when signed out. */
    val role: StateFlow<String?> = currentRole

    /** Returns null when signed in, or the message to show. */
    suspend fun signIn(email: String, password: String): String? = withContext(Dispatchers.IO) {
        try {
            val login = JSONObject().put("email", email.trim()).put("password", password)
            val reply = http.send(HttpRequest("POST", "/auth/v1/token?grant_type=password", null, login.toString().toByteArray()))
            when {
                "invalid_credentials" in reply.body -> "Wrong email or password."
                reply.code != 200 -> "Could not sign in. Try again later."
                !saveSession(reply.body) -> "This login is not set up as Owner or Farm yet."
                else -> null
            }
        } catch (_: IOException) {
            NO_INTERNET
        }
    }

    /** Waiting records stay on the phone and are sent after the next sign-in. */
    fun signOut() {
        prefs.edit().clear().apply()
        currentRole.value = null
    }

    /** Sends the waiting records, oldest first. False when some must be tried again later. */
    suspend fun uploadAll(): Boolean = withContext(Dispatchers.IO) {
        try {
            for (item in outbox.all()) {
                if (item.tableName == PHOTOS && !File(photos, item.recordId).exists()) {
                    outbox.setError(item.seq, "A photo is missing on this phone.")
                    continue
                }
                val reply = authorized { token -> item.request(token) } ?: return@withContext true
                when {
                    reply.code in 200..299 || item.isPhotoAlreadyOnline(reply) -> outbox.delete(item.seq)
                    reply.code >= 500 || reply.code == 408 || reply.code == 429 -> return@withContext false
                    // Refused: keep the record and show why, but let the others through.
                    else -> outbox.setError(item.seq, reply.message())
                }
            }
            outbox.all().isEmpty()
        } catch (_: IOException) {
            false
        }
    }

    private fun OutboxItem.request(token: String) =
        if (tableName == PHOTOS) {
            HttpRequest("POST", "/storage/v1/object/photos/$recordId", token, File(photos, recordId).readBytes(), "image/jpeg")
        } else {
            val duplicates = if (merge) "merge-duplicates" else "ignore-duplicates"
            HttpRequest("POST", "/rest/v1/$tableName", token, json.toByteArray(), prefer = "resolution=$duplicates,return=minimal")
        }

    private fun OutboxItem.isPhotoAlreadyOnline(reply: HttpReply) =
        tableName == PHOTOS && (reply.code == 409 || "Duplicate" in reply.body)

    /** Reads rows, e.g. get("tasks?work_date=gte.2026-01-05"). */
    suspend fun get(query: String): String = answer { token -> HttpRequest("GET", "/rest/v1/$query", token) }.body

    /** Runs a function of the database. The name may end in ?order=… and so on. */
    suspend fun rpc(name: String, args: JsonObject = JsonObject(emptyMap())): String =
        answer { token -> HttpRequest("POST", "/rest/v1/rpc/$name", token, args.toString().toByteArray()) }.body

    suspend fun delete(query: String) {
        answer { token -> HttpRequest("DELETE", "/rest/v1/$query", token) }
    }

    /** The photo on this phone, downloaded first when it is not here yet. */
    suspend fun photo(path: String): File = withContext(Dispatchers.IO) {
        val file = File(photos, path)
        if (!file.exists()) {
            val bytes = answer { token -> HttpRequest("GET", "/storage/v1/object/authenticated/photos/$path", token) }.bytes
            file.parentFile!!.mkdirs()
            // Write aside first, so a cut download never looks like a photo.
            val part = File.createTempFile("photo", null, file.parentFile)
            part.writeBytes(bytes)
            part.renameTo(file)
        }
        file
    }

    private suspend fun answer(request: (token: String) -> HttpRequest): HttpReply = withContext(Dispatchers.IO) {
        val reply = authorized(request) ?: throw CloudException("Please sign in again.")
        if (reply.code !in 200..299) throw CloudException(reply.message())
        reply
    }

    private fun HttpReply.message(): String = try {
        JSONObject(body).getString("message")
    } catch (_: JSONException) {
        "Error $code: ${body.take(200)}"
    }

    /** Null when signed out. */
    private fun authorized(request: (token: String) -> HttpRequest): HttpReply? {
        val token = accessToken ?: return null
        val reply = http.send(request(token))
        if (reply.code != 401) return reply
        // The access token lasts about an hour; trade the refresh token for a new one.
        refresh(token)
        return http.send(request(accessToken ?: return null))
    }

    /** One at a time: a refresh token works only once. */
    @Synchronized
    private fun refresh(expired: String) {
        if (accessToken != expired) return
        val body = JSONObject().put("refresh_token", prefs.getString(KEY_REFRESH, null))
        val reply = http.send(HttpRequest("POST", "/auth/v1/token?grant_type=refresh_token", null, body.toString().toByteArray()))
        if (reply.code == 429 || reply.code >= 500) throw IOException("Refresh failed: ${reply.code}")
        if (reply.code != 200 || !saveSession(reply.body)) signOut()
    }

    private fun saveSession(body: String): Boolean {
        val session = JSONObject(body)
        val role = session.getJSONObject("user").optJSONObject("app_metadata")?.optString("role")
        if (role != "owner" && role != "farm") return false
        prefs.edit()
            .putString(KEY_ACCESS, session.getString("access_token"))
            .putString(KEY_REFRESH, session.getString("refresh_token"))
            .putString(KEY_ROLE, role)
            .commit()
        currentRole.value = role
        return true
    }

    companion object {
        const val PHOTOS = "photos"
        const val NO_INTERNET = "No internet. Connect and try again."
        private const val KEY_ACCESS = "access_token"
        private const val KEY_REFRESH = "refresh_token"
        private const val KEY_ROLE = "role"
    }
}
