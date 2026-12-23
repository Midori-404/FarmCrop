package com.farmcrop.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudTest {
    /** Acts like Supabase: a record whose id is already saved is skipped. */
    private class FakeServer : Http {
        var online = true
        var loseNextReply = false
        var role: String? = "farm"
        var tokenNumber = 1
        var refreshAccepted = true
        var posts = 0
        val saved = linkedMapOf<String, String>()

        override fun post(path: String, token: String?, json: String): HttpReply {
            if (!online) throw IOException("offline")
            val body = JSONObject(json)
            return when (path) {
                "/auth/v1/token?grant_type=password" ->
                    if (body.getString("password") == "right") session()
                    else HttpReply(400, """{"error_code":"invalid_credentials"}""")
                "/auth/v1/token?grant_type=refresh_token" ->
                    if (refreshAccepted) session() else HttpReply(400, "{}")
                "/rest/v1/test_notes" -> {
                    if (token != "access$tokenNumber") return HttpReply(401, "{}")
                    if (body.getString("note") == "bad") return HttpReply(400, "bad note")
                    posts++
                    saved.putIfAbsent(body.getString("id"), body.getString("note"))
                    if (loseNextReply) {
                        loseNextReply = false
                        throw IOException("reply lost")
                    }
                    HttpReply(201, "")
                }
                else -> HttpReply(404, "")
            }
        }

        private fun session() = HttpReply(
            200,
            """{"access_token":"access$tokenNumber","refresh_token":"r",
                "user":{"app_metadata":{${role?.let { "\"role\":\"$it\"" }.orEmpty()}}}}""",
        )
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val outbox = db.outboxDao()
    private val server = FakeServer()
    private val cloud = Cloud(context, outbox, server)

    @After
    fun close() = db.close()

    private suspend fun add(note: String) =
        outbox.add(OutboxItem(tableName = "test_notes", json = """{"id":"${newId()}","note":"$note"}"""))

    @Test
    fun wrongPasswordOfflineAndMissingRoleAreRefused() = runBlocking {
        assertEquals("Wrong email or password.", cloud.signIn("a@x.ph", "wrong"))
        server.online = false
        assertEquals("No internet. Connect and try again.", cloud.signIn("a@x.ph", "right"))
        server.online = true
        server.role = null
        assertNotNull(cloud.signIn("a@x.ph", "right"))
        assertNull(cloud.role.value)
    }

    @Test
    fun signInIsRememberedUntilSignOut() = runBlocking {
        assertNull(cloud.signIn("a@x.ph", "right"))
        assertEquals("farm", Cloud(context, outbox, server).role.value)
        cloud.signOut()
        assertNull(Cloud(context, outbox, server).role.value)
    }

    @Test
    fun offlineRecordsWaitThenUploadInOrder() = runBlocking {
        cloud.signIn("a@x.ph", "right")
        server.online = false
        add("one")
        add("two")
        assertFalse(cloud.uploadAll())
        assertEquals(2, outbox.observeCount().first())
        server.online = true
        assertTrue(cloud.uploadAll())
        assertEquals(listOf("one", "two"), server.saved.values.toList())
        assertEquals(0, outbox.observeCount().first())
    }

    @Test
    fun recordSentAgainAfterLostReplyIsNotDuplicated() = runBlocking {
        cloud.signIn("a@x.ph", "right")
        add("one")
        server.loseNextReply = true
        assertFalse(cloud.uploadAll())
        assertTrue(cloud.uploadAll())
        assertEquals(2, server.posts)
        assertEquals(1, server.saved.size)
    }

    @Test
    fun expiredLoginIsRenewed() = runBlocking {
        cloud.signIn("a@x.ph", "right")
        add("one")
        server.tokenNumber = 2
        assertTrue(cloud.uploadAll())
        assertEquals(1, server.saved.size)
    }

    @Test
    fun endedLoginSignsOutButKeepsRecords() = runBlocking {
        cloud.signIn("a@x.ph", "right")
        add("one")
        server.tokenNumber = 2
        server.refreshAccepted = false
        cloud.uploadAll()
        assertNull(cloud.role.value)
        assertEquals(1, outbox.observeCount().first())
        cloud.signIn("a@x.ph", "right")
        assertTrue(cloud.uploadAll())
        assertEquals(1, server.saved.size)
    }

    @Test
    fun refusedRecordIsKeptAndDoesNotBlockOthers() = runBlocking {
        cloud.signIn("a@x.ph", "right")
        add("bad")
        add("good")
        assertFalse(cloud.uploadAll())
        assertEquals(listOf("good"), server.saved.values.toList())
        assertEquals(1, outbox.observeCount().first())
        assertEquals("Error 400: bad note", outbox.observeError().first())
    }
}
