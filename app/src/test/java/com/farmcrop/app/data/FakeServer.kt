package com.farmcrop.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Acts like Supabase: keeps rows by id, skips or merges records it already has, and checks the login. */
class FakeServer : Http {
    var online = true
    var loseNextReply = false
    var role: String? = "farm"
    var tokenNumber = 1
    var refreshAccepted = true
    var posts = 0
    val tables = mutableMapOf<String, LinkedHashMap<String, JSONObject>>()
    val photos = mutableMapOf<String, ByteArray>()

    /** Answers of database functions and other reads, by name. */
    val answers = mutableMapOf<String, String>()
    val calls = mutableListOf<Pair<String, String>>()

    fun rows(table: String) = tables.getOrPut(table) { linkedMapOf() }

    @Synchronized
    override fun send(request: HttpRequest): HttpReply {
        if (!online) throw IOException("offline")
        val text = request.body?.decodeToString().orEmpty()
        val path = request.path
        if (path.startsWith("/auth/v1/token?grant_type=password")) {
            return if (JSONObject(text).getString("password") == "right") session() else reply(400, """{"error_code":"invalid_credentials"}""")
        }
        if (path.startsWith("/auth/v1/token?grant_type=refresh_token")) return if (refreshAccepted) session() else reply(400, "{}")
        if (request.token != "access$tokenNumber") return reply(401, "{}")

        if (path.startsWith("/storage/")) {
            val name = path.substringAfter("/photos/")
            if (request.method == "GET") return photos[name]?.let { HttpReply(200, it) } ?: reply(404, """{"message":"Object not found"}""")
            if (name in photos) return reply(400, """{"statusCode":"409","error":"Duplicate","message":"The resource already exists"}""")
            photos[name] = request.body!!
            return reply(200, "{}")
        }
        val name = path.removePrefix("/rest/v1/").substringBefore('?')
        if (name.startsWith("rpc/")) {
            calls += name.removePrefix("rpc/") to text
            return reply(200, answers[name.removePrefix("rpc/")] ?: "[]")
        }
        val rows = rows(name)
        if (request.method == "GET") return reply(200, answers[name] ?: JSONArray(rows.values.toList()).toString())
        val record = JSONObject(text)
        if (record.optString("name") == "bad" || record.optString("note") == "bad") return reply(400, """{"message":"bad record"}""")
        posts++
        val id = record.optString("id").ifEmpty { record.getString("worker_id") }
        if ("merge" in request.prefer!!) rows[id] = record else rows.putIfAbsent(id, record)
        if (loseNextReply) {
            loseNextReply = false
            throw IOException("reply lost")
        }
        return reply(201, "")
    }

    private fun reply(code: Int, body: String) = HttpReply(code, body.toByteArray())

    private fun session() = reply(
        200,
        JSONObject().put("access_token", "access$tokenNumber").put("refresh_token", "r")
            .put("user", JSONObject().put("app_metadata", JSONObject().apply { role?.let { put("role", it) } })).toString(),
    )
}
