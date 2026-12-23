package com.farncrop.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        Worker::class,
        AttendanceRecord::class,
        PhotoCheck::class,
        FarmTask::class,
        TaskProgress::class,
        CashAdvance::class,
        Deduction::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun workerDao(): WorkerDao
    abstract fun attendanceDao(): AttendanceDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "farncrop.db").build()
    }
}
