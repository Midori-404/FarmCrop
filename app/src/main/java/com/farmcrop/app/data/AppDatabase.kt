package com.farmcrop.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** The phone's copy of a record, so that the farm screens work with no internet. json is one class of Models.kt. */
@Entity(tableName = "rows", primaryKeys = ["tableName", "id"])
data class Row(val tableName: String, val id: String, val json: String)

/** A record waiting to be sent to the online database. Removed once the database has it. */
@Entity(tableName = "outbox")
data class OutboxItem(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    /** A database table, or "photos" for a file to upload; then recordId is its path. */
    val tableName: String,
    val recordId: String,
    val json: String = "",
    /** True for the owner's edits. False = a new record; one that is already online is left as it is. */
    val merge: Boolean = false,
    /** Why the database refused it, if it did. */
    val error: String? = null,
)

@Dao
interface RowDao {
    @Query("SELECT json FROM `rows` WHERE tableName = :table")
    fun observe(table: String): Flow<List<String>>

    @Query("SELECT json FROM `rows` WHERE tableName = :table")
    suspend fun list(table: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: Row)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMissing(rows: List<Row>)

    @Query("DELETE FROM `rows` WHERE tableName = :table AND id = :id")
    suspend fun delete(table: String, id: String)

    @Query("DELETE FROM `rows` WHERE tableName = :table AND id NOT IN (SELECT recordId FROM outbox WHERE tableName = :table)")
    suspend fun deleteUploaded(table: String)

    /** Takes over the online records, but keeps this phone's own changes that still wait to upload. */
    @Transaction
    suspend fun replace(table: String, rows: List<Row>) {
        deleteUploaded(table)
        addMissing(rows)
    }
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

@Database(entities = [Row::class, OutboxItem::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun rowDao(): RowDao
    abstract fun outboxDao(): OutboxDao

    companion object {
        /** v0.2.0 used only its outbox, and only for test notes; its other tables were always empty. */
        val FROM_1_TO_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (table in listOf("workers", "attendance", "photo_checks", "tasks", "task_progress", "cash_advances", "deductions", "outbox")) {
                    db.execSQL("DROP TABLE IF EXISTS `$table`")
                }
                db.execSQL("CREATE TABLE IF NOT EXISTS `rows` (`tableName` TEXT NOT NULL, `id` TEXT NOT NULL, `json` TEXT NOT NULL, PRIMARY KEY(`tableName`, `id`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `outbox` (`seq` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `tableName` TEXT NOT NULL, " +
                        "`recordId` TEXT NOT NULL, `json` TEXT NOT NULL, `merge` INTEGER NOT NULL, `error` TEXT)"
                )
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "farmcrop.db").addMigrations(FROM_1_TO_2).build()
    }
}
