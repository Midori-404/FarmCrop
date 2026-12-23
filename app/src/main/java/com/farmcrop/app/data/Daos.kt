package com.farmcrop.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkerDao {
    @Query("SELECT * FROM workers WHERE active = 1 ORDER BY name COLLATE NOCASE")
    fun observeActive(): Flow<List<Worker>>

    @Query("SELECT * FROM workers ORDER BY active DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<Worker>>

    @Query("SELECT * FROM workers WHERE id = :id")
    suspend fun get(id: String): Worker?

    @Upsert
    suspend fun upsert(worker: Worker)
}

@Dao
interface AttendanceDao {
    @Query("SELECT * FROM attendance WHERE workDate = :date ORDER BY timestamp")
    fun observeForDate(date: String): Flow<List<AttendanceRecord>>

    @Query(
        "SELECT * FROM attendance WHERE workerId = :workerId AND workDate = :date " +
            "AND status != 'REJECTED' ORDER BY timestamp DESC LIMIT 1"
    )
    suspend fun lastForWorkerOnDate(workerId: String, date: String): AttendanceRecord?

    @Upsert
    suspend fun upsert(record: AttendanceRecord)
}

@Dao
interface OutboxDao {
    @Insert
    suspend fun add(item: OutboxItem)

    @Query("SELECT * FROM outbox ORDER BY seq")
    suspend fun all(): List<OutboxItem>

    @Query("DELETE FROM outbox WHERE seq = :seq")
    suspend fun delete(seq: Long)

    @Query("UPDATE outbox SET error = :error WHERE seq = :seq")
    suspend fun setError(seq: Long, error: String)

    @Query("SELECT COUNT(*) FROM outbox")
    fun observeCount(): Flow<Int>

    @Query("SELECT error FROM outbox WHERE error IS NOT NULL ORDER BY seq LIMIT 1")
    fun observeError(): Flow<String?>
}
