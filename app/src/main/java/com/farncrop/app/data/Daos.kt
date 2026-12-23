package com.farncrop.app.data

import androidx.room.Dao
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
