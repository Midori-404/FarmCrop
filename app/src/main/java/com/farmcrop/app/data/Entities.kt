package com.farmcrop.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/*
 * All tables use text UUIDs so that records created offline on different phones
 * never clash when they are synced to the cloud later.
 * Money is stored as whole centavos (Long) to avoid rounding errors.
 * `syncedAt` stays null until the record has been uploaded.
 */

fun newId(): String = UUID.randomUUID().toString()

enum class PayType { DAILY, PIECE, MONTHLY }

@Entity(tableName = "workers")
data class Worker(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val job: String,
    val payType: PayType,
    /** Daily rate, piece rate, or monthly salary, in centavos. */
    val rateCentavos: Long,
    /** Unit for piece work, e.g. "kg", "sack", "row". */
    val pieceUnit: String? = null,
    val photoPath: String? = null,
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val syncedAt: Long? = null,
)

enum class PunchType { IN, OUT }

/** How the record was made: by the worker with camera, or by the caretaker by hand. */
enum class RecordSource { CAMERA, MANUAL }

/** OK records count straight away; anything flagged waits for the owner. */
enum class ReviewStatus { OK, PENDING_REVIEW, APPROVED, REJECTED }

@Entity(
    tableName = "attendance",
    indices = [Index("workerId"), Index("workDate")],
)
data class AttendanceRecord(
    @PrimaryKey val id: String = newId(),
    val workerId: String,
    val type: PunchType,
    /** Wall-clock time from the phone (can be changed by the user). */
    val timestamp: Long,
    /** Time since phone boot; cannot be changed by the user. Used to detect clock tampering. */
    val elapsedRealtime: Long,
    /** Local date "yyyy-MM-dd" the punch belongs to. */
    val workDate: String,
    val photoPath: String?,
    val latitude: Double?,
    val longitude: Double?,
    val accuracyMeters: Float?,
    val isMockLocation: Boolean = false,
    val source: RecordSource = RecordSource.CAMERA,
    val manualReason: String? = null,
    val status: ReviewStatus = ReviewStatus.OK,
    /** Why the record was flagged, e.g. "No GPS signal". */
    val flagReason: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val syncedAt: Long? = null,
)

enum class CheckStatus { PENDING, DONE, MISSED }

/** Random photo check: one row per worker per alarm. */
@Entity(tableName = "photo_checks", indices = [Index("workerId"), Index("workDate")])
data class PhotoCheck(
    @PrimaryKey val id: String = newId(),
    val workerId: String,
    val workDate: String,
    val scheduledAt: Long,
    val respondedAt: Long? = null,
    val photoPath: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val status: CheckStatus = CheckStatus.PENDING,
    val syncedAt: Long? = null,
)

@Entity(tableName = "tasks", indices = [Index("workDate")])
data class FarmTask(
    @PrimaryKey val id: String = newId(),
    val workDate: String,
    val title: String,
    val description: String? = null,
    /** e.g. "kg", "rows", "trees" */
    val unit: String? = null,
    val target: Double? = null,
    val assignedWorkerId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val syncedAt: Long? = null,
)

@Entity(tableName = "task_progress", indices = [Index("taskId"), Index("workerId")])
data class TaskProgress(
    @PrimaryKey val id: String = newId(),
    val taskId: String,
    val workerId: String,
    val beforePhotoPath: String? = null,
    val afterPhotoPath: String? = null,
    val amountDone: Double? = null,
    val status: ReviewStatus = ReviewStatus.PENDING_REVIEW,
    val createdAt: Long = System.currentTimeMillis(),
    val syncedAt: Long? = null,
)

@Entity(tableName = "cash_advances", indices = [Index("workerId")])
data class CashAdvance(
    @PrimaryKey val id: String = newId(),
    val workerId: String,
    val amountCentavos: Long,
    val reason: String? = null,
    val requestedAt: Long = System.currentTimeMillis(),
    val status: ReviewStatus = ReviewStatus.PENDING_REVIEW,
    val decidedAt: Long? = null,
    /** Set when the advance has been taken off a payslip. */
    val deductedInPayslipId: String? = null,
    val syncedAt: Long? = null,
)

@Entity(tableName = "deductions", indices = [Index("workerId")])
data class Deduction(
    @PrimaryKey val id: String = newId(),
    val workerId: String,
    val workDate: String,
    val label: String,
    val amountCentavos: Long,
    val deductedInPayslipId: String? = null,
    val syncedAt: Long? = null,
)

/** A record waiting to be sent to the online database. Removed once the database has it. */
@Entity(tableName = "outbox")
data class OutboxItem(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val tableName: String,
    val json: String,
    /** Why the database refused it, if it did. */
    val error: String? = null,
)
