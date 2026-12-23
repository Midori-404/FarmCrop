package com.farmcrop.app.farm

import com.farmcrop.app.data.Punch
import com.farmcrop.app.data.PunchType
import com.farmcrop.app.data.ReviewStatus
import com.farmcrop.app.data.instant
import com.farmcrop.app.data.today
import java.time.Duration
import java.time.Instant

data class NextPunch(val type: PunchType, val workDate: String)

private val FORGOTTEN_AFTER: Duration = Duration.ofHours(16)

fun lastPunch(punches: List<Punch>, workerId: String): Punch? =
    punches.filter { it.workerId == workerId && it.status != ReviewStatus.REJECTED }.maxByOrNull { instant(it.timestamp) }

fun isClockedIn(last: Punch?, now: Instant): Boolean =
    last?.type == PunchType.IN && Duration.between(instant(last.timestamp), now) < FORGOTTEN_AFTER

/** OUT after an IN of the last 16 hours (it belongs to that day, also past midnight), else a new IN. Same rule as the website. */
fun nextPunch(last: Punch?, now: Instant): NextPunch =
    if (last != null && isClockedIn(last, now)) NextPunch(PunchType.OUT, last.workDate) else NextPunch(PunchType.IN, today(now).toString())
