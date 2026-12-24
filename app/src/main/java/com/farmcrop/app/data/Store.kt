package com.farmcrop.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant

/** The phone's own records: saved here first, uploaded when there is internet. */
class Store(val database: AppDatabase, val cloud: Cloud, val photos: File, val onSaved: () -> Unit) {
    private val syncing = Mutex()

    inline fun <reified T> observe(table: String): Flow<List<T>> =
        database.rowDao().observe(table).map { rows -> rows.map { json.decodeFromString<T>(it) } }

    suspend inline fun <reified T> list(table: String): List<T> =
        database.rowDao().list(table).map { json.decodeFromString<T>(it) }

    suspend fun settings(): Settings = list<Settings>("settings").firstOrNull() ?: Settings()

    /** edit = true replaces the online record too (owner only). A photo is a path under [photos]. */
    suspend inline fun <reified T> save(table: String, id: String, record: T, edit: Boolean = false, photo: String? = null) {
        val text = json.encodeToString(record)
        database.withTransaction {
            database.rowDao().put(Row(table, id, text))
            database.outboxDao().add(OutboxItem(tableName = table, recordId = id, json = text, merge = edit))
            if (photo != null) database.outboxDao().add(OutboxItem(tableName = Cloud.PHOTOS, recordId = photo))
        }
        onSaved()
    }

    suspend fun queuePhoto(path: String) {
        database.outboxDao().add(OutboxItem(tableName = Cloud.PHOTOS, recordId = path))
        onSaved()
    }

    /** Stays on this phone only, e.g. a task whose after photo is still missing. */
    suspend inline fun <reified T> saveDraft(table: String, id: String, record: T) =
        database.rowDao().put(Row(table, id, json.encodeToString(record)))

    /** Uploads, then takes over what changed online. False = try again later. */
    suspend fun sync(now: Instant = Instant.now()): Boolean = syncing.withLock {
        // Upload first: a record is then either still in the outbox or already in what is read next.
        val uploaded = cloud.uploadAll()
        val role = cloud.role.value ?: return@withLock true
        try {
            val yesterday = today(now).minusDays(1)
            pull("settings", "settings")
            pull("workers", "workers")
            pull("spots", "spots")
            pull("tasks", "tasks?work_date=gte.${if (role == "owner") yesterday.minusDays(13) else yesterday}")
            pull("attendance", "attendance?work_date=gte.$yesterday")
            if (role == "owner") pull("worker_pay", "worker_pay", "worker_id")
            for (worker in list<Worker>("workers")) if (worker.active) {
                try {
                    worker.photoPath?.let { cloud.photo(it) }
                } catch (_: CloudException) {
                    // One lost photo must not keep the others from this phone.
                }
            }
            deleteOldPhotos(now)
            uploaded
        } catch (_: IOException) {
            false
        } catch (_: CloudException) {
            uploaded
        }
    }

    private suspend fun pull(table: String, query: String, key: String = "id") {
        val rows = json.decodeFromString<List<JsonElement>>(cloud.get(query))
        database.rowDao().replace(table, rows.map { Row(table, it.jsonObject.getValue(key).jsonPrimitive.content, it.toString()) })
    }

    /** Uploaded photos stay online; the phone keeps a month of them. */
    private suspend fun deleteOldPhotos(now: Instant) {
        val waiting = database.outboxDao().all().filter { it.tableName == Cloud.PHOTOS }.map { File(photos, it.recordId) }.toSet()
        val limit = now.minus(Duration.ofDays(30)).toEpochMilli()
        photos.walk().filter { it.isFile && it.lastModified() < limit && it !in waiting && it.parentFile?.name != "workers" }
            .toList().forEach { it.delete() }
    }

    /** Pay rates must not stay behind for the next login. */
    suspend fun signOut() {
        cloud.signOut()
        database.rowDao().deleteUploaded("worker_pay")
    }
}
