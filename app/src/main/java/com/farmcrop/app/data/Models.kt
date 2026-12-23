package com.farmcrop.app.data

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.UUID

/*
 * Rows of the online database (see supabase/migrations). photoPath here is photo_path there.
 * Ids are made on the phone, so records created offline never clash.
 * Money is whole centavos (Long) to avoid rounding errors.
 */

@OptIn(ExperimentalSerializationApi::class)
val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    namingStrategy = JsonNamingStrategy.SnakeCase
}

fun newId(): String = UUID.randomUUID().toString()

/** Farm days follow Philippine time, like the reports in the database. */
val ZONE: ZoneId = ZoneId.of("Asia/Manila")
fun today(now: Instant = Instant.now()): LocalDate = now.atZone(ZONE).toLocalDate()

/** The database writes "+00:00" and the phone writes "Z"; this reads both. */
fun instant(text: String): Instant = OffsetDateTime.parse(text).toInstant()

enum class PayType { DAILY, PIECE, MONTHLY }
enum class PunchType { IN, OUT }
enum class RecordSource { CAMERA, MANUAL, WEBSITE }

/** OK records count straight away; anything flagged waits for the owner. */
enum class ReviewStatus { OK, PENDING_REVIEW, APPROVED, REJECTED }
enum class CheckStatus { PENDING, DONE, MISSED }
enum class DayState { present, late, absent, not_yet }

@Serializable
data class Worker(
    val id: String = newId(),
    val name: String,
    val job: String,
    val photoPath: String? = null,
    val active: Boolean = true,
)

/** Only the owner login ever receives this. */
@Serializable
data class WorkerPay(val workerId: String, val payType: PayType, val rateCentavos: Long, val pieceUnit: String? = null)

@Serializable
data class Settings(
    val id: Int = 1,
    val workStart: String = "07:00:00",
    val workEnd: String = "17:00:00",
    val graceMinutes: Int = 15,
    val absentAlertAt: String = "09:00:00",
    val checksPerDay: Int = 2,
    val checkLimitMinutes: Int = 10,
    val halfDayMaxMinutes: Int = 300,
    val overtimePercent: Int = 125,
    val caretakerPin: String? = null,
)

@Serializable
data class Spot(
    val id: String = newId(),
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float = 30f,
    val active: Boolean = true,
)

@Serializable
data class Punch(
    val id: String = newId(),
    val workerId: String,
    val type: PunchType,
    /** The phone's clock, which a user can change. */
    val timestamp: String,
    /** Time since the phone started, which a user cannot change. Shows clock tampering. */
    val elapsedRealtime: Long? = null,
    /** The day the punch belongs to: a time-out past midnight belongs to the day before. */
    val workDate: String,
    val photoPath: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val altitudeMeters: Float? = null,
    val satellites: Int? = null,
    val isMockLocation: Boolean = false,
    val spotId: String? = null,
    val distanceMeters: Float? = null,
    val source: RecordSource = RecordSource.CAMERA,
    val manualReason: String? = null,
    val status: ReviewStatus = ReviewStatus.OK,
    val flagReason: String? = null,
)

@Serializable
data class PhotoCheck(
    val id: String = newId(),
    val workerId: String,
    val workDate: String,
    val scheduledAt: String,
    val respondedAt: String? = null,
    val photoPath: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val status: CheckStatus = CheckStatus.PENDING,
    val flagReason: String? = null,
)

@Serializable
data class FarmTask(
    val id: String = newId(),
    val workDate: String,
    val title: String,
    val unit: String? = null,
    val target: Double? = null,
    val spotId: String? = null,
    /** Empty = everyone. */
    val assignedWorkerIds: List<String> = emptyList(),
)

@Serializable
data class TaskProgress(
    val id: String = newId(),
    val taskId: String,
    val workerId: String,
    val beforePhotoPath: String? = null,
    val afterPhotoPath: String? = null,
    val beforeAt: String? = null,
    val afterAt: String? = null,
    val amountDone: Double? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val flagReason: String? = null,
    val status: ReviewStatus = ReviewStatus.PENDING_REVIEW,
)

@Serializable
data class CashAdvance(
    val id: String = newId(),
    val workerId: String,
    val amountCentavos: Long,
    val reason: String? = null,
    val requestedAt: String = Instant.now().toString(),
    val status: ReviewStatus = ReviewStatus.PENDING_REVIEW,
    val deductedInPayslipId: String? = null,
)

@Serializable
data class Deduction(
    val id: String = newId(),
    val workerId: String,
    val workDate: String,
    val label: String,
    val amountCentavos: Long,
    val deductedInPayslipId: String? = null,
)

@Serializable
data class Payroll(val id: String, val fromDay: String, val toDay: String)

@Serializable
data class Payslip(
    val id: String,
    val payrollId: String,
    val workerId: String,
    val workerName: String,
    val job: String,
    val payType: PayType,
    val rateCentavos: Long,
    val pieceUnit: String? = null,
    val days: Double,
    val output: Double,
    val overtimeMinutes: Int,
    val basicCentavos: Long,
    val overtimeCentavos: Long,
    val advancesCentavos: Long,
    val deductionsCentavos: Long,
    val carriedInCentavos: Long,
    val netCentavos: Long,
    val carriedOutCentavos: Long,
)

// Answers of the database's own functions.

@Serializable
data class WorkDay(
    val workDate: String,
    val workerId: String,
    val name: String,
    val job: String,
    val state: DayState,
    val firstIn: String?,
    val lastOut: String?,
    val minutes: Int,
    val clockedIn: Boolean,
    val needsReview: Boolean,
    val spots: String?,
    val flags: String?,
)

@Serializable
data class Approval(
    val kind: String,
    val id: String,
    val workerName: String,
    val at: String,
    val title: String,
    val detail: String?,
    val photoPath: String?,
    val beforePhotoPath: String?,
    val amountCentavos: Long?,
)

@Serializable
data class Alert(val kind: String, val alertKey: String, val who: String, val detail: String?)

@Serializable
data class PayPreview(
    val workerId: String,
    val workerName: String,
    val payType: PayType?,
    val pieceUnit: String?,
    val days: Double,
    val output: Double,
    val basicCentavos: Long,
    val overtimeCentavos: Long,
    val advancesCentavos: Long,
    val deductionsCentavos: Long,
    val carriedInCentavos: Long,
    val netCentavos: Long,
    val carriedOutCentavos: Long,
    val noTimeOut: Int,
    val otherOutput: String?,
)
