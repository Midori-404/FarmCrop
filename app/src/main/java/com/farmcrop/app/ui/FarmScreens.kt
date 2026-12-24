package com.farmcrop.app.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.farmcrop.app.FarmCropApp
import com.farmcrop.app.data.CashAdvance
import com.farmcrop.app.data.CheckStatus
import com.farmcrop.app.data.FarmTask
import com.farmcrop.app.data.PhotoCheck
import com.farmcrop.app.data.Punch
import com.farmcrop.app.data.PunchType
import com.farmcrop.app.data.RecordSource
import com.farmcrop.app.data.ReviewStatus
import com.farmcrop.app.data.Spot
import com.farmcrop.app.data.TaskProgress
import com.farmcrop.app.data.Worker
import com.farmcrop.app.data.ZONE
import com.farmcrop.app.data.checkPin
import com.farmcrop.app.data.instant
import com.farmcrop.app.data.newId
import com.farmcrop.app.data.today
import com.farmcrop.app.farm.CheckReceiver
import com.farmcrop.app.farm.OPEN_CHECKS
import com.farmcrop.app.farm.Reading
import com.farmcrop.app.farm.Where
import com.farmcrop.app.farm.arrow
import com.farmcrop.app.farm.best
import com.farmcrop.app.farm.closeChecks
import com.farmcrop.app.farm.deadline
import com.farmcrop.app.farm.finishCheck
import com.farmcrop.app.farm.flags
import com.farmcrop.app.farm.isClockedIn
import com.farmcrop.app.farm.isEnough
import com.farmcrop.app.farm.lastPunch
import com.farmcrop.app.farm.match
import com.farmcrop.app.farm.nearest
import com.farmcrop.app.farm.nextPunch
import com.farmcrop.app.farm.signal
import com.farmcrop.app.t
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeParseException

/** One of the phone's own tables, always up to date on the screen. */
@Composable
inline fun <reified T> records(app: FarmCropApp, table: String): List<T> =
    remember { app.store.observe<T>(table) }.collectAsStateWithLifecycle(emptyList()).value

@Composable
fun activeWorkers(app: FarmCropApp): List<Worker> = records<Worker>(app, "workers").filter { it.active }.sortedBy { it.name.lowercase() }

/** How many records still wait, and why one was refused. */
@Composable
fun UploadStatus(app: FarmCropApp) {
    val outbox = remember { app.store.database.outboxDao() }
    val waiting by remember { outbox.observeCount() }.collectAsStateWithLifecycle(0)
    val error by remember { outbox.observeError() }.collectAsStateWithLifecycle(null)
    Text(if (waiting == 0) t("Everything is uploaded") else t("{0} waiting to upload", waiting))
    error?.let { ErrorText(t("Not accepted online.") + " " + t(it)) }
}

@Composable
fun FarmHome(app: FarmCropApp, go: (String) -> Unit) {
    val workers = activeWorkers(app)
    val punches = records<Punch>(app, "attendance")
    val checks = records<PhotoCheck>(app, OPEN_CHECKS).filter { it.respondedAt == null }
    var askPin by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(Instant.now()) }
    AskPermissions()
    LaunchedEffect(Unit) {
        while (true) {
            now = Instant.now()
            closeChecks(app.store, now)
            delay(30_000)
        }
    }

    if (askPin) {
        PinScreen(t("Owner PIN"), app.settings::checkPin, { askPin = false }) { askPin = false; go("owner") }
        return
    }
    Screen(t("Farm"), scroll = false) {
        LazyVerticalGrid(GridCells.Adaptive(140.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (checks.isNotEmpty()) BigButton("🔔 " + t("Photo check") + " (${checks.size})") { go("check") }
                    Text(t("Tap your photo to time in or out."), fontSize = 18.sp)
                    if (workers.isEmpty()) Text(t("No workers yet. The owner adds them; then connect this phone to the internet."))
                }
            }
            items(workers, key = { it.id }) { worker ->
                val last = lastPunch(punches, worker.id)
                Column(Modifier.clickable { go("punch/${worker.id}") }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Photo(app, worker.photoPath, worker.name, 132.dp)
                    Text(worker.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    if (last != null && isClockedIn(last, now)) Text(t("IN") + " " + time(last.timestamp), color = MaterialTheme.colorScheme.primary)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(t("Tasks")) { go("tasks") }
                    BigButton(t("Cash advance")) { go("advance") }
                    BigButton(t("Manual log")) { go("manual") }
                    BigButton(t("Owner area")) { askPin = true }
                    UploadStatus(app)
                }
            }
        }
    }
}

/** Reads the GPS for as long as the screen is open. */
class Position(private val app: FarmCropApp) {
    var latest by mutableStateOf<Reading?>(null)
        private set
    private val enough = MutableStateFlow(false)
    private var startedAt = SystemClock.elapsedRealtime()

    suspend fun read() {
        startedAt = SystemClock.elapsedRealtime()
        enough.value = false
        var firstAt = 0L
        try {
            app.gps.readings().collect {
                val now = SystemClock.elapsedRealtime()
                if (firstAt == 0L) firstAt = now
                val best = best(it)!!
                latest = best
                enough.value = isEnough(best.accuracy, now - firstAt)
            }
        } finally {
            // The screen was left or went dark: save with what there is, instead of losing the record.
            enough.value = true
        }
    }

    /** The best reading of the last seconds. Waits up to 30 seconds from the opening of the screen; null without a signal. */
    suspend fun await(): Reading? {
        withTimeoutOrNull(startedAt + 30_000 - SystemClock.elapsedRealtime()) { enough.first { it } }
        return latest?.takeIf { SystemClock.elapsedRealtime() - it.at < 30_000 }
    }
}

@Composable
fun rememberPosition(app: FarmCropApp): Position {
    val position = remember { Position(app) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { position.read() } }
    return position
}

@Composable
fun PositionText(app: FarmCropApp, reading: Reading?, spots: List<Spot>) {
    if (reading == null) {
        Text(if (app.gps.isOn) t("Looking for GPS…") else t("GPS is off. Turn on Location in the phone's settings."))
        return
    }
    Text("${t(signal(reading.accuracy).label)} ±${reading.accuracy.toInt()} m")
    nearest(reading, spots)?.let {
        Text(
            if (it.where == Where.OUTSIDE) t("Not at any farm spot, {0} m from {1}", it.meters.toInt(), it.spot.name)
            else t("At {0}", it.spot.name),
        )
    }
}

@Composable
fun PunchScreen(app: FarmCropApp, workerId: String, onBack: () -> Unit) {
    val worker = records<Worker>(app, "workers").firstOrNull { it.id == workerId }
    val spots = records<Spot>(app, "spots")
    val position = rememberPosition(app)
    val action = rememberAction(app.scope)
    val last = rememberLoad { listOfNotNull(lastPunch(app.store.list("attendance"), workerId)) }.data
    var done by remember { mutableStateOf<Punch?>(null) }

    if (worker == null || last == null) return
    val id = remember { newId() }
    val next = nextPunch(last.firstOrNull(), Instant.now()).type
    val label = { type: PunchType -> if (type == PunchType.IN) t("TIME IN") else t("TIME OUT") }
    Screen(worker.name, onBack) {
        val punch = done
        if (punch != null) {
            Text("${worker.name} – ${label(punch.type)} – ${time(punch.timestamp)} ✅", fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)
            punch.flagReason?.let { Text(t("Needs review") + ": " + com.farmcrop.app.tFlags(it)) }
            BigButton("OK", onClick = onBack)
            LaunchedEffect(Unit) { delay(5_000); onBack() }
            return@Screen
        }
        LiveCamera(app, label(next), face = true, enabled = !action.busy, path = { "attendance/$id.jpg" }) { photo ->
            // The time is that of the photo, not of the GPS that may take longer.
            val now = Instant.now()
            val elapsed = SystemClock.elapsedRealtime()
            action.run {
                val reading = position.await()
                val spot = reading?.let { nearest(it, spots) }
                val flags = flags(reading, spot)
                val turn = nextPunch(last.firstOrNull(), now)
                val record = Punch(
                    id = id, workerId = worker.id, type = turn.type, timestamp = now.toString(), elapsedRealtime = elapsed, workDate = turn.workDate,
                    photoPath = photo, latitude = reading?.latitude, longitude = reading?.longitude, accuracyMeters = reading?.accuracy,
                    altitudeMeters = reading?.altitude?.toFloat(), satellites = reading?.satellites, isMockLocation = reading?.fake ?: false,
                    spotId = spot?.takeIf { it.where != Where.OUTSIDE }?.spot?.id, distanceMeters = spot?.meters?.toFloat(),
                    flagReason = flags, status = if (flags == null) ReviewStatus.OK else ReviewStatus.PENDING_REVIEW,
                )
                app.store.save("attendance", id, record, photo = photo)
                done = record
            }
        }
        if (action.busy) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(); Text("  " + t("Saving… waiting for GPS, up to 30 seconds.")) }
        ErrorText(action.error)
        PositionText(app, position.latest, spots)
    }
}

private val REASONS = listOf("Camera broken", "No GPS", "Forgot")

@Composable
fun ManualScreen(app: FarmCropApp, onBack: () -> Unit) {
    val workers = activeWorkers(app)
    val pin = records<com.farmcrop.app.data.Settings>(app, "settings").firstOrNull()?.caretakerPin
    val action = rememberAction()
    var unlocked by remember { mutableStateOf(false) }
    var worker by remember { mutableStateOf<Worker?>(null) }
    var type by remember { mutableStateOf(PunchType.IN) }
    var day by remember { mutableStateOf(today()) }
    var at by remember { mutableStateOf("%02d:%02d".format(LocalTime.now(ZONE).hour, LocalTime.now(ZONE).minute)) }
    var reason by remember { mutableStateOf(REASONS.first()) }
    var saved by remember { mutableStateOf(false) }

    if (pin != null && !unlocked) {
        PinScreen(t("Caretaker PIN"), { checkPin(it, pin) }, onBack) { unlocked = true }
        return
    }
    Screen(t("Manual log"), onBack) {
        if (pin == null) {
            Text(t("The owner has not set a caretaker PIN yet."))
            return@Screen
        }
        Text(t("For the caretaker. The owner must approve it before it counts."))
        Choice(t("Worker"), workers, worker, { it.name }) { worker = it; saved = false }
        Choice(t("Time in or out"), PunchType.entries, type, { if (it == PunchType.IN) t("TIME IN") else t("TIME OUT") }) { type = it }
        DayField(t("Day"), day) { day = it }
        Input(t("Time") + " (HH:MM)", at) { at = it }
        Choice(t("Reason"), REASONS, reason, { t(it) }) { reason = it }
        ErrorText(action.error)
        BigButton(t("Save"), worker != null && !action.busy) {
            action.error = null
            val now = Instant.now()
            val time = try {
                day.atTime(LocalTime.parse(at.trim().padStart(5, '0'))).atZone(ZONE).toInstant()
            } catch (_: DateTimeParseException) {
                action.error = t("Write the time like 07:30 or 16:45.")
                return@BigButton
            }
            if (time > now) {
                action.error = t("This time is still in the future.")
                return@BigButton
            }
            action.run {
                // A time-out belongs to the day of its time-in, also past midnight.
                val before = app.store.list<Punch>("attendance").filter { instant(it.timestamp) <= time }
                val next = nextPunch(lastPunch(before, worker!!.id), time)
                val record = Punch(
                    workerId = worker!!.id, type = type, timestamp = time.toString(), elapsedRealtime = SystemClock.elapsedRealtime(),
                    workDate = if (type == PunchType.OUT && next.type == PunchType.OUT) next.workDate else day.toString(),
                    source = RecordSource.MANUAL, manualReason = reason, status = ReviewStatus.PENDING_REVIEW,
                )
                app.store.save("attendance", record.id, record)
                saved = true
                worker = null
            }
        }
        if (saved) Text("✅ MANUAL – " + t("Needs review"), fontSize = 20.sp)
    }
}

private const val DRAFTS = "progress_drafts"

@Composable
fun TasksScreen(app: FarmCropApp, onBack: () -> Unit) {
    val workers = activeWorkers(app)
    val spots = records<Spot>(app, "spots")
    val drafts = records<TaskProgress>(app, DRAFTS)
    val yesterday = today().minusDays(1).toString()
    val tasks = records<FarmTask>(app, "tasks").filter { it.workDate in yesterday..today().toString() }.sortedByDescending { it.workDate }
    var open by remember { mutableStateOf<Pair<FarmTask, Worker>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val chosen = open
    if (chosen != null) {
        val (task, worker) = chosen
        TaskPhotoScreen(app, task, worker, spots.firstOrNull { it.id == task.spotId }, drafts.firstOrNull { it.taskId == task.id && it.workerId == worker.id }) {
            message = it
            open = null
        }
        return
    }
    Screen(t("Tasks"), onBack) {
        message?.let { Text("✅ $it", fontSize = 20.sp) }
        if (tasks.isEmpty()) Text(t("No tasks today."))
        tasks.forEach { task ->
            Panel {
                Text(task.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(listOfNotNull(task.workDate, spots.firstOrNull { it.id == task.spotId }?.name, task.target?.let { "${t("Target")}: ${amount(it)} ${task.unit.orEmpty()}" }).joinToString(" · "))
                Choice(
                    t("Worker"), workers.filter { task.assignedWorkerIds.isEmpty() || it.id in task.assignedWorkerIds }, null,
                    { worker -> worker.name + if (drafts.any { it.taskId == task.id && it.workerId == worker.id }) " – " + t("take the after photo") else "" },
                ) { message = null; open = task to it }
            }
        }
    }
}

/** Before photo first; the same screen asks for the after photo and the amount the next time. */
@Composable
private fun TaskPhotoScreen(app: FarmCropApp, task: FarmTask, worker: Worker, spot: Spot?, draft: TaskProgress?, onDone: (String?) -> Unit) {
    val position = rememberPosition(app)
    val action = rememberAction(app.scope)
    // Stays the same when the draft is saved, so the screen does not jump to "after" by itself.
    val before = remember { draft }
    val id = remember { before?.id ?: newId() }
    var done by remember { mutableStateOf("") }
    val amountDone = done.replace(",", "").toDoubleOrNull()?.takeIf { it >= 0 }

    Screen("${worker.name} – ${task.title}", { onDone(null) }) {
        val here = position.latest
        if (spot != null && here != null) {
            val match = match(here, spot)
            Text(
                if (match.where == Where.OUTSIDE) t("Go {0} m {1} to {2}", match.meters.toInt(), arrow(here.latitude, here.longitude, spot.latitude, spot.longitude), spot.name)
                else t("At {0}", spot.name),
                fontSize = 22.sp,
            )
        }
        PositionText(app, here, emptyList())
        if (before != null) Input(t("Amount done") + " (${task.unit.orEmpty()})", done, number = true) { done = it }
        LiveCamera(
            app, if (before == null) t("Before photo") else t("After photo"), face = false,
            enabled = !action.busy && (before == null || amountDone != null), path = { "progress/$id-${if (before == null) "before" else "after"}.jpg" },
        ) { photo ->
            val now = Instant.now().toString()
            action.run {
                val reading = position.await()
                val wrongSpot = if (spot != null && reading != null && match(reading, spot).where == Where.OUTSIDE) {
                    if (before == null) "Before photo not at the task's spot" else "After photo not at the task's spot"
                } else null
                val problems = listOfNotNull(before?.flagReason, flags(reading, null), wrongSpot).flatMap { it.split("; ") }.distinct().joinToString("; ").ifEmpty { null }
                if (before == null) {
                    app.store.saveDraft(DRAFTS, id, TaskProgress(id = id, taskId = task.id, workerId = worker.id, beforePhotoPath = photo, beforeAt = now, flagReason = problems))
                    onDone(t("Before photo saved. Take the after photo when the work is done."))
                } else {
                    val record = before.copy(
                        afterPhotoPath = photo, afterAt = now, amountDone = amountDone, flagReason = problems,
                        latitude = reading?.latitude, longitude = reading?.longitude, accuracyMeters = reading?.accuracy,
                    )
                    // The before photo waits with the draft, so both photos are sent together with the record.
                    app.store.save("task_progress", id, record, photo = photo)
                    app.store.queuePhoto(before.beforePhotoPath!!)
                    app.store.database.rowDao().delete(DRAFTS, id)
                    onDone(t("Sent. The owner will decide."))
                }
            }
        }
        if (action.busy) Text(t("Saving… waiting for GPS, up to 30 seconds."))
        ErrorText(action.error)
    }
}

@Composable
fun AdvanceScreen(app: FarmCropApp, onBack: () -> Unit) {
    val workers = activeWorkers(app)
    val action = rememberAction()
    var worker by remember { mutableStateOf<Worker?>(null) }
    var pesos by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    val amount = centavos(pesos)?.takeIf { it > 0 }
    Screen(t("Cash advance"), onBack) {
        Choice(t("Worker"), workers, worker, { it.name }) { worker = it; sent = false }
        Input(t("Amount in pesos"), pesos, number = true) { pesos = it }
        Input(t("Reason"), reason) { reason = it }
        ErrorText(action.error)
        BigButton(t("Send to the owner"), worker != null && amount != null && !action.busy) {
            action.run {
                val record = CashAdvance(workerId = worker!!.id, amountCentavos = amount!!, reason = reason.trim().ifEmpty { null })
                app.store.save("cash_advances", record.id, record)
                sent = true
                worker = null
                pesos = ""
                reason = ""
            }
        }
        if (sent) Text("✅ " + t("Sent. The owner will decide."), fontSize = 20.sp)
    }
}

/** Everyone who is clocked in takes a photo before the time is up. */
@Composable
fun CheckScreen(app: FarmCropApp, onBack: () -> Unit) {
    val checks = records<PhotoCheck>(app, OPEN_CHECKS).filter { it.respondedAt == null }
    val workers = records<Worker>(app, "workers").associateBy { it.id }
    val spots = records<Spot>(app, "spots")
    val settings = records<com.farmcrop.app.data.Settings>(app, "settings").firstOrNull() ?: com.farmcrop.app.data.Settings()
    var answering by remember { mutableStateOf<PhotoCheck?>(null) }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Instant.now()
            if (answering == null) closeChecks(app.store, now)
            delay(1_000)
        }
    }

    // It rings until someone answers or closes it: with the screen off, Android opens this screen by itself.
    val leave = { CheckReceiver.stopRinging(app); onBack() }
    BackHandler { if (answering == null) leave() else { answering = null } }
    val check = answering
    if (check != null) {
        val position = rememberPosition(app)
        val action = rememberAction(app.scope)
        Screen(workers[check.workerId]?.name.orEmpty(), { answering = null }) {
            LiveCamera(app, t("Take photo"), face = true, enabled = !action.busy, path = { "checks/${check.id}.jpg" }) { photo ->
                val at = Instant.now()
                val late = at > deadline(check, settings)
                val answer = check.copy(respondedAt = at.toString(), photoPath = photo, status = if (late) CheckStatus.MISSED else CheckStatus.DONE)
                action.run {
                    // Noted before waiting for the GPS, so that the time cannot run out meanwhile.
                    app.store.saveDraft(OPEN_CHECKS, answer.id, answer)
                    val reading = position.await()
                    finishCheck(
                        app.store,
                        answer.copy(
                            latitude = reading?.latitude, longitude = reading?.longitude, accuracyMeters = reading?.accuracy,
                            flagReason = flags(reading, reading?.let { nearest(it, spots) }),
                        ),
                    )
                    answering = null
                }
            }
            if (action.busy) Text(t("Saving… waiting for GPS, up to 30 seconds."))
            ErrorText(action.error)
        }
        return
    }
    Screen("🔔 " + t("Photo check"), leave) {
        if (checks.isEmpty()) {
            Text(t("Nobody has to take a photo now."), fontSize = 20.sp)
            BigButton("OK", onClick = leave)
        }
        checks.forEach { open ->
            val left = Duration.between(now, deadline(open, settings)).seconds.coerceAtLeast(0)
            Row(Modifier.fillMaxWidth().clickable { CheckReceiver.stopRinging(app); answering = open }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Photo(app, workers[open.workerId]?.photoPath, workers[open.workerId]?.name.orEmpty(), 96.dp)
                Column {
                    Text(workers[open.workerId]?.name.orEmpty(), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(t("Time left: {0}", "%d:%02d".format(left / 60, left % 60)))
                }
            }
        }
    }
}
