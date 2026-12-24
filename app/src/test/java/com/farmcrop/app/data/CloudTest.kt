package com.farmcrop.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val outbox = db.outboxDao()
    private val server = FakeServer()
    private val photos = File(context.filesDir, "photos")
    private val cloud = Cloud(context, outbox, photos, server)
    private val store = Store(db, cloud, photos) {}
    private val now = Instant.parse("2026-01-05T03:00:00Z")

    @After
    fun close() = db.close()

    private suspend fun signIn() = assertNull(cloud.signIn("a@x.ph", "right"))
    private suspend fun add(name: String): Worker = Worker(name = name, job = "x").also { store.save("workers", it.id, it) }
    private suspend fun waiting() = outbox.observeCount().first()
    private fun savedNames() = server.rows("workers").values.map { it.getString("name") }

    @Test
    fun wrongPasswordOfflineAndMissingRoleAreRefused() = runBlocking {
        assertEquals("Wrong email or password.", cloud.signIn("a@x.ph", "wrong"))
        server.online = false
        assertEquals(Cloud.NO_INTERNET, cloud.signIn("a@x.ph", "right"))
        server.online = true
        server.role = null
        assertNotNull(cloud.signIn("a@x.ph", "right"))
        assertNull(cloud.role.value)
    }

    @Test
    fun signInIsRememberedUntilSignOut() = runBlocking {
        signIn()
        assertEquals("farm", Cloud(context, outbox, photos, server).role.value)
        cloud.signOut()
        assertNull(Cloud(context, outbox, photos, server).role.value)
    }

    @Test
    fun offlineRecordsWaitThenUploadInOrder() = runBlocking {
        signIn()
        server.online = false
        add("one")
        add("two")
        assertFalse(cloud.uploadAll())
        assertEquals(2, waiting())
        server.online = true
        assertTrue(cloud.uploadAll())
        assertEquals(listOf("one", "two"), savedNames())
        assertEquals(0, waiting())
    }

    @Test
    fun recordSentAgainAfterLostReplyIsNotDuplicated() = runBlocking {
        signIn()
        add("one")
        server.loseNextReply = true
        assertFalse(cloud.uploadAll())
        assertTrue(cloud.uploadAll())
        assertEquals(2, server.posts)
        assertEquals(1, savedNames().size)
    }

    @Test
    fun sendingAgainNeverUndoesTheOwnersDecisionButEditsDoChange() = runBlocking {
        signIn()
        val worker = add("one")
        cloud.uploadAll()
        store.save("workers", worker.id, worker.copy(name = "ignored"))
        cloud.uploadAll()
        assertEquals(listOf("one"), savedNames())
        store.save("workers", worker.id, worker.copy(name = "edited"), edit = true)
        cloud.uploadAll()
        assertEquals(listOf("edited"), savedNames())
    }

    @Test
    fun expiredLoginIsRenewed() = runBlocking {
        signIn()
        add("one")
        server.tokenNumber = 2
        assertTrue(cloud.uploadAll())
        assertEquals(1, savedNames().size)
    }

    @Test
    fun endedLoginSignsOutButKeepsRecords() = runBlocking {
        signIn()
        add("one")
        server.tokenNumber = 2
        server.refreshAccepted = false
        cloud.uploadAll()
        assertNull(cloud.role.value)
        assertEquals(1, waiting())
        signIn()
        assertTrue(cloud.uploadAll())
        assertEquals(1, savedNames().size)
    }

    @Test
    fun refusedRecordIsKeptAndDoesNotBlockOthers() = runBlocking {
        signIn()
        add("bad")
        add("good")
        assertFalse(cloud.uploadAll())
        assertEquals(listOf("good"), savedNames())
        assertEquals(1, waiting())
        assertEquals("bad record", outbox.observeError().first())
    }

    @Test
    fun photosUploadOnceAndDownloadWhenMissing() = runBlocking {
        signIn()
        val file = File(photos, "attendance/1.jpg").apply { parentFile!!.mkdirs(); writeText("jpeg") }
        store.queuePhoto("attendance/1.jpg")
        store.queuePhoto("attendance/1.jpg")
        store.queuePhoto("attendance/lost.jpg")
        cloud.uploadAll()
        assertEquals("Only the lost one still waits", 1, waiting())
        file.delete()
        assertArrayEquals("jpeg".toByteArray(), cloud.photo("attendance/1.jpg").readBytes())
    }

    @Test
    fun syncTakesOverOnlineChangesButKeepsWhatStillWaits() = runBlocking {
        server.role = "owner"
        signIn()
        val old = add("old")
        store.sync(now)
        // Changed on the website, while this phone added one that is refused.
        server.rows("workers").getValue(old.id).put("name", "new").put("some_future_column", 1)
        val stuck = add("bad")
        server.rows("worker_pay")[old.id] = org.json.JSONObject("""{"worker_id":"${old.id}","pay_type":"DAILY","rate_centavos":50000,"piece_unit":null}""")
        store.sync(now)
        assertEquals(setOf("new", "bad"), store.list<Worker>("workers").map { it.name }.toSet())
        assertEquals(50000L, store.list<WorkerPay>("worker_pay").single().rateCentavos)
        server.rows("workers").remove(old.id)
        store.sync(now)
        assertEquals(listOf(stuck.id), store.list<Worker>("workers").map { it.id })
        store.signOut()
        assertTrue(store.list<WorkerPay>("worker_pay").isEmpty())
    }

    @Test
    fun longListsAreReadInPages() = runBlocking {
        val asked = mutableListOf<String>()
        val rows = allPages<Int> { page ->
            asked += page
            val offset = page.substringAfter("offset=").toInt()
            (offset until minOf(offset + 1000, 2000)).toList().toString()
        }
        assertEquals((0 until 2000).toList(), rows)
        assertEquals(listOf("limit=1000&offset=0", "limit=1000&offset=1000", "limit=1000&offset=2000"), asked)
    }

    @Test
    fun oneLostFacePhotoDoesNotBlockTheOthers() = runBlocking {
        signIn()
        store.save("workers", "1", Worker("1", "one", "x", "workers/lost.jpg"))
        store.save("workers", "2", Worker("2", "two", "x", "workers/2.jpg"))
        server.photos["workers/2.jpg"] = "jpeg".toByteArray()
        assertTrue(store.sync(now))
        assertTrue(File(photos, "workers/2.jpg").exists())
    }

    @Test
    fun farmPhoneNeverAsksForPay() = runBlocking {
        signIn()
        server.answers["worker_pay"] = "not even readable"
        assertTrue(store.sync(now))
    }

    @Test
    fun updateFromVersion020KeepsWorking() = runBlocking {
        val name = "old.db"
        context.openOrCreateDatabase(name, 0, null).apply {
            execSQL("CREATE TABLE workers (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
            execSQL("CREATE TABLE outbox (seq INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, tableName TEXT NOT NULL, json TEXT NOT NULL, error TEXT)")
            execSQL("INSERT INTO outbox (tableName, json) VALUES ('test_notes', '{}')")
            version = 1
            close()
        }
        val updated = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(AppDatabase.FROM_1_TO_2).build()
        updated.outboxDao().add(OutboxItem(tableName = "workers", recordId = "1"))
        assertEquals(1, updated.outboxDao().all().size)
        updated.close()
    }
}
