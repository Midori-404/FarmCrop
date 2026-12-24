package com.farmcrop.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.farmcrop.app.BuildConfig
import com.farmcrop.app.FarmCropApp
import com.farmcrop.app.LanguageButton
import com.farmcrop.app.UpdateBanner
import com.farmcrop.app.UploadWorker
import com.farmcrop.app.alertText
import com.farmcrop.app.data.Alert
import com.farmcrop.app.data.Approval
import com.farmcrop.app.data.CashAdvance
import com.farmcrop.app.data.DayState
import com.farmcrop.app.data.Deduction
import com.farmcrop.app.data.FarmTask
import com.farmcrop.app.data.PayPreview
import com.farmcrop.app.data.PayType
import com.farmcrop.app.data.Payroll
import com.farmcrop.app.data.Payslip
import com.farmcrop.app.data.PhotoCheck
import com.farmcrop.app.data.Punch
import com.farmcrop.app.data.PunchType
import com.farmcrop.app.data.RecordSource
import com.farmcrop.app.data.ReviewStatus
import com.farmcrop.app.data.Settings
import com.farmcrop.app.data.Spot
import com.farmcrop.app.data.TaskProgress
import com.farmcrop.app.data.WorkDay
import com.farmcrop.app.data.Worker
import com.farmcrop.app.data.WorkerPay
import com.farmcrop.app.data.allPages
import com.farmcrop.app.data.hashPin
import com.farmcrop.app.data.json
import com.farmcrop.app.data.newId
import com.farmcrop.app.data.today
import com.farmcrop.app.farm.CheckReceiver
import com.farmcrop.app.farm.average
import com.farmcrop.app.farm.canNotify
import com.farmcrop.app.t
import com.farmcrop.app.tFlags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException

private val SECTIONS = listOf(
    "report" to "Daily report", "approvals" to "Approvals", "workers" to "Workers", "tasks" to "Tasks", "advances" to "Cash advances",
    "payroll" to "Payroll & payslips", "history" to "History & Excel", "spots" to "Farm spots", "settings" to "Settings",
)

/** The farm login gets only the "This phone" part: it cannot read pay or reports. */
@Composable
fun OwnerHome(app: FarmCropApp, onBack: (() -> Unit)?, go: (String) -> Unit) {
    val owner = app.store.cloud.role.value == "owner"
    var ringing by remember { mutableStateOf(false) }
    val action = rememberAction()
    if (onBack == null) AskPermissions()
    Screen(t("Owner area"), onBack) {
        UpdateBanner()
        if (owner) SECTIONS.forEach { (slug, name) -> BigButton(t(name)) { go("owner/$slug") } }
        else Text(t("For workers, reports and pay, use the website or a phone signed in as Owner."))
        Text(t("This phone"), style = MaterialTheme.typography.titleLarge)
        UploadStatus(app)
        Row {
            TextButton({ UploadWorker.schedule(app) }) { Text(t("Upload now")) }
            LanguageButton(app)
            TextButton({ action.run { app.store.signOut() } }) { Text(t("Sign out")) }
        }
        if (onBack != null) {
            if (!canNotify(app)) ErrorText(t("Notifications are off, so photo checks cannot ring. Allow them in the phone's settings."))
            OutlinedButton({ CheckReceiver.test(app); ringing = true }) { Text(t("Test alarm in 2 minutes")) }
            if (ringing) Text(t("The photo check rings in 2 minutes. You can switch the screen off."))
        }
        Text(t("Version {0}", BuildConfig.VERSION_NAME))
    }
}

@Composable
fun OwnerSection(app: FarmCropApp, section: String, back: () -> Unit) = when (section) {
    "report" -> ReportScreen(app, back)
    "approvals" -> ApprovalsScreen(app, back)
    "workers" -> WorkersScreen(app, back)
    "tasks" -> OwnerTasksScreen(app, back)
    "advances" -> OwnerAdvancesScreen(app, back)
    "payroll" -> PayrollScreen(app, back)
    "history" -> HistoryScreen(app, back)
    "spots" -> SpotsScreen(app, back)
    else -> SettingsScreen(app, back)
}

private suspend inline fun <reified T> FarmCropApp.online(query: String): List<T> = json.decodeFromString(store.cloud.get(query))

private suspend fun FarmCropApp.workDays(from: LocalDate, to: LocalDate): List<WorkDay> =
    allPages { store.cloud.rpc("attendance_days?order=work_date,name,worker_id&$it", period(from, to)) }

private fun period(from: LocalDate, to: LocalDate) = buildJsonObject {
    put("from_day", from.toString())
    put("to_day", to.toString())
}

fun stateName(state: DayState): String = when (state) {
    DayState.present -> t("Present")
    DayState.late -> t("Late")
    DayState.absent -> t("Absent")
    DayState.not_yet -> t("Not in yet")
}

private fun statusName(status: ReviewStatus): String = when (status) {
    ReviewStatus.OK -> "OK"
    ReviewStatus.PENDING_REVIEW -> t("Needs review")
    ReviewStatus.APPROVED -> t("Approved")
    ReviewStatus.REJECTED -> t("Rejected")
}

@Composable
private fun WorkersScreen(app: FarmCropApp, back: () -> Unit) {
    val workers = records<Worker>(app, "workers").sortedWith(compareBy({ !it.active }, { it.name.lowercase() }))
    val pay = records<WorkerPay>(app, "worker_pay").associateBy { it.workerId }
    var editing by remember { mutableStateOf<Worker?>(null) }
    val action = rememberAction()
    editing?.let {
        WorkerForm(app, it, pay[it.id]) { editing = null }
        return
    }
    Screen(t("Workers"), back) {
        BigButton(t("Add worker")) { editing = Worker(name = "", job = "") }
        ErrorText(action.error)
        workers.forEach { worker ->
            Panel {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Photo(app, worker.photoPath, worker.name)
                    Text("${worker.name}${if (worker.active) "" else " (${t("archived")})"}\n${worker.job}\n" + (pay[worker.id]?.let { rate(it.rateCentavos, it.payType, it.pieceUnit) } ?: t("No pay rate set")))
                }
                Row {
                    TextButton({ editing = worker }) { Text(t("Edit")) }
                    TextButton({ action.run { app.store.save("workers", worker.id, worker.copy(active = !worker.active), edit = true) } }) {
                        Text(if (worker.active) t("Archive") else t("Bring back"))
                    }
                }
            }
        }
    }
}

fun payTypeName(type: PayType): String = when (type) {
    PayType.DAILY -> t("per day")
    PayType.PIECE -> t("per piece")
    PayType.MONTHLY -> t("per month")
}

fun rate(centavos: Long, type: PayType, unit: String?): String = "${peso(centavos)} ${payTypeName(type)}" + (unit?.let { " / $it" } ?: "")

@Composable
private fun WorkerForm(app: FarmCropApp, worker: Worker, pay: WorkerPay?, onDone: () -> Unit) {
    var name by remember { mutableStateOf(worker.name) }
    var job by remember { mutableStateOf(worker.job) }
    var type by remember { mutableStateOf(pay?.payType ?: PayType.DAILY) }
    var pesos by remember { mutableStateOf(pay?.let { peso(it.rateCentavos).drop(1) }.orEmpty()) }
    var unit by remember { mutableStateOf(pay?.pieceUnit.orEmpty()) }
    var photo by remember { mutableStateOf(worker.photoPath) }
    var camera by remember { mutableStateOf(false) }
    val action = rememberAction()
    val centavos = centavos(pesos)
    if (camera) {
        Screen(t("Face photo"), { camera = false }) {
            LiveCamera(app, t("Take photo"), face = false, path = { "workers/${newId()}.jpg" }) { photo = it; camera = false }
        }
        return
    }
    Screen(if (worker.name.isEmpty()) t("Add worker") else t("Edit worker"), onDone) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Photo(app, photo, name, 96.dp)
            TextButton({ camera = true }) { Text(t("Take photo")) }
        }
        Input(t("Name"), name) { name = it }
        Input(t("Job"), job) { job = it }
        Choice(t("Pay type"), PayType.entries, type, { payTypeName(it) }) { type = it }
        Input(t("Rate in pesos"), pesos, number = true) { pesos = it }
        if (type == PayType.PIECE) Input(t("Piece unit (kg, sack, row)"), unit) { unit = it }
        ErrorText(action.error)
        BigButton(t("Save"), name.isNotBlank() && job.isNotBlank() && centavos != null && !action.busy) {
            action.run {
                val saved = worker.copy(name = name.trim(), job = job.trim(), photoPath = photo)
                app.store.save("workers", saved.id, saved, edit = true, photo = photo.takeIf { it != worker.photoPath })
                val rate = WorkerPay(saved.id, type, centavos!!, unit.trim().ifEmpty { null }.takeIf { type == PayType.PIECE })
                app.store.save("worker_pay", saved.id, rate, edit = true)
                onDone()
            }
        }
    }
}

@Composable
private fun SpotsScreen(app: FarmCropApp, back: () -> Unit) {
    val spots = records<Spot>(app, "spots").filter { it.active }.sortedBy { it.name.lowercase() }
    var name by remember { mutableStateOf("") }
    var radius by remember { mutableStateOf("30") }
    val action = rememberAction()
    var message by remember { mutableStateOf("") }
    AskPermissions()
    val meters = radius.toFloatOrNull()?.takeIf { it in 5f..5000f }
    Screen(t("Farm spots"), back) {
        Panel {
            Text(t("Stand in the middle of the spot."))
            Input(t("Name"), name) { name = it }
            Input(t("Size: meters from the center"), radius, number = true) { radius = it }
            BigButton(if (action.busy) t("Reading GPS…") else t("Save this spot"), name.isNotBlank() && meters != null && !action.busy) {
                message = ""
                action.run {
                    val reading = average(app.gps.collect { message = "±${it.accuracy.toInt()} m" })
                    when {
                        reading == null -> action.error = t("No GPS signal")
                        reading.fake -> action.error = t("Fake GPS")
                        reading.accuracy > 40 -> action.error = t("The signal is too weak (±{0} m). Move to the open sky and try again.", reading.accuracy.toInt())
                        else -> {
                            val spot = Spot(name = name.trim(), latitude = reading.latitude, longitude = reading.longitude, radiusMeters = meters!!)
                            app.store.save("spots", spot.id, spot, edit = true)
                            message = "✅ ${spot.name} ±${reading.accuracy.toInt()} m"
                            name = ""
                        }
                    }
                }
            }
            Text(message)
            ErrorText(action.error)
        }
        val position = rememberPosition(app)
        PositionText(app, position.latest, spots)
        spots.forEach { spot ->
            Panel {
                Text("${spot.name} · ${spot.radiusMeters.toInt()} m\n%.6f, %.6f".format(spot.latitude, spot.longitude))
                TextButton({ action.run { app.store.save("spots", spot.id, spot.copy(active = false), edit = true) } }) { Text(t("Remove")) }
            }
        }
    }
}

@Composable
private fun ReportScreen(app: FarmCropApp, back: () -> Unit) {
    var day by remember { mutableStateOf(today()) }
    val report = rememberLoad(day) { app.workDays(day, day) to app.online<Punch>("attendance?work_date=eq.$day&order=timestamp.desc") }
    Screen(t("Daily report"), back) {
        Row {
            DayField(t("Day"), day) { day = it }
            TextButton(report::reload) { Text(t("Refresh")) }
        }
        ErrorText(report.error)
        val (days, punches) = report.data ?: return@Screen
        Text(listOf(DayState.present, DayState.late, DayState.absent).joinToString(" · ") { state -> "${stateName(state)} ${days.count { it.state == state }}" }, fontWeight = FontWeight.Bold)
        days.forEach { d ->
            Panel {
                Text("${d.name} – ${stateName(d.state)}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (d.firstIn != null || d.lastOut != null) {
                    Text("${time(d.firstIn)} – ${if (d.clockedIn) t("Still clocked in") else time(d.lastOut)} · ${t("Hours")} ${hours(d.minutes)}")
                }
                val notes = listOfNotNull(d.spots, t("Needs review").takeIf { d.needsReview }, d.flags?.let { tFlags(it) })
                if (notes.isNotEmpty()) Text(notes.joinToString(" · "))
                punches.filter { it.workerId == d.workerId }.forEach { p ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Photo(app, p.photoPath, d.name)
                        val source = when (p.source) {
                            RecordSource.CAMERA -> ""
                            RecordSource.MANUAL -> "MANUAL"
                            RecordSource.WEBSITE -> t("Website – location approximate")
                        }
                        Text("${if (p.type == PunchType.IN) t("IN") else t("OUT")} ${time(p.timestamp)} $source\n${statusName(p.status)} ${tFlags(p.flagReason ?: p.manualReason)}")
                    }
                }
            }
        }
    }
}

@Composable
private fun ApprovalsScreen(app: FarmCropApp, back: () -> Unit) {
    class Inbox(val approvals: List<Approval>, val alerts: List<Alert>, val checks: List<PhotoCheck>)

    val names = records<Worker>(app, "workers").associate { it.id to it.name }
    val inbox = rememberLoad {
        Inbox(
            json.decodeFromString(app.store.cloud.rpc("approvals")), json.decodeFromString(app.store.cloud.rpc("alerts")),
            app.online("photo_checks?work_date=eq.${today()}&order=scheduled_at"),
        )
    }
    val action = rememberAction()
    val decide = { a: Approval, approve: Boolean ->
        action.run {
            try {
                app.store.cloud.rpc("review", buildJsonObject { put("kind", a.kind); put("record_id", a.id); put("approve", approve) })
            } finally {
                inbox.reload()
            }
        }
    }
    Screen(t("Approvals"), back) {
        TextButton(inbox::reload) { Text(t("Refresh")) }
        ErrorText(inbox.error ?: action.error)
        val data = inbox.data ?: return@Screen
        if (data.approvals.isEmpty()) Text(t("Nothing is waiting."))
        data.approvals.forEach { a ->
            Panel {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    a.beforePhotoPath?.let { Photo(app, it, t("Before"), 110.dp) }
                    a.photoPath?.let { Photo(app, it, a.workerName, 110.dp) }
                }
                val title = when (a.title) {
                    "IN MANUAL" -> t("Manual time in")
                    "OUT MANUAL" -> t("Manual time out")
                    "IN CAMERA", "IN WEBSITE" -> t("Time in")
                    "OUT CAMERA", "OUT WEBSITE" -> t("Time out")
                    else -> t(a.title)
                }
                Text("${a.workerName} – $title ${a.amountCentavos?.let { peso(it) }.orEmpty()}", fontWeight = FontWeight.Bold)
                Text("${dayOf(a.at)} ${time(a.at)}\n${tFlags(a.detail)}")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button({ decide(a, true) }, enabled = !action.busy) { Text(t("Approve")) }
                    OutlinedButton({ decide(a, false) }, enabled = !action.busy) { Text(t("Reject")) }
                }
            }
        }
        Text(t("Alerts"), style = MaterialTheme.typography.titleLarge)
        val alerts = data.alerts.filter { it.kind != "review" }
        if (alerts.isEmpty()) Text(t("No alerts today."))
        alerts.forEach { Text("• " + alertText(it)) }
        Text(t("Photo checks today"), style = MaterialTheme.typography.titleLarge)
        data.checks.forEach { c ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Photo(app, c.photoPath, names[c.workerId].orEmpty())
                Text("${names[c.workerId]} · ${time(c.scheduledAt)}\n${if (c.respondedAt == null) t("Missed") else t("Done") + " " + time(c.respondedAt)} ${tFlags(c.flagReason)}")
            }
        }
    }
}

@Composable
private fun OwnerTasksScreen(app: FarmCropApp, back: () -> Unit) {
    val workers = records<Worker>(app, "workers")
    val spots = records<Spot>(app, "spots")
    val tasks = records<FarmTask>(app, "tasks").sortedByDescending { it.workDate }
    val progress = rememberLoad { app.online<TaskProgress>("task_progress?created_at=gte.${today().minusDays(15)}&order=created_at") }
    var title by remember { mutableStateOf("") }
    var day by remember { mutableStateOf(today()) }
    var target by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var spot by remember { mutableStateOf<Spot?>(null) }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    val action = rememberAction()
    Screen(t("Tasks"), back) {
        Panel {
            Input(t("Task"), title) { title = it }
            DayField(t("Day"), day) { day = it }
            Choice(t("Spot"), listOf<Spot?>(null) + spots.filter { it.active }, spot, { it?.name ?: t("Anywhere") }) { spot = it }
            Input(t("Target"), target, number = true) { target = it }
            Input(t("Unit (kg, rows, trees)"), unit) { unit = it }
            Text(t("Workers") + " (" + t("none chosen = everyone") + ")")
            workers.filter { it.active }.sortedBy { it.name.lowercase() }.forEach { w ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(w.id in chosen, { on -> chosen = if (on) chosen + w.id else chosen - w.id })
                    Text(w.name)
                }
            }
            ErrorText(action.error)
            BigButton(t("Add task"), title.isNotBlank() && (target.isBlank() || target.toDoubleOrNull() != null) && !action.busy) {
                action.run {
                    val task = FarmTask(workDate = day.toString(), title = title.trim(), unit = unit.trim().ifEmpty { null }, target = target.toDoubleOrNull(), spotId = spot?.id, assignedWorkerIds = chosen.toList())
                    app.store.save("tasks", task.id, task, edit = true)
                    title = ""
                    target = ""
                    chosen = emptySet()
                }
            }
        }
        ErrorText(progress.error)
        tasks.forEach { task ->
            val work = progress.data.orEmpty().filter { it.taskId == task.id }
            Panel {
                Text(task.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("${task.workDate} · ${spots.firstOrNull { it.id == task.spotId }?.name ?: t("Anywhere")} · " + workers.filter { it.id in task.assignedWorkerIds }.joinToString { it.name }.ifEmpty { t("Everyone") })
                val done = work.filter { it.status != ReviewStatus.REJECTED }.sumOf { it.amountDone ?: 0.0 }
                Text(amount(done) + (task.target?.let { " / " + amount(it) } ?: "") + " " + task.unit.orEmpty(), fontWeight = FontWeight.Bold)
                work.forEach { p ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Photo(app, p.beforePhotoPath, t("Before"))
                        Photo(app, p.afterPhotoPath, t("After"))
                        Text("${workers.firstOrNull { it.id == p.workerId }?.name}: ${amount(p.amountDone)}\n${statusName(p.status)} ${tFlags(p.flagReason)}")
                    }
                }
            }
        }
    }
}

@Composable
private fun OwnerAdvancesScreen(app: FarmCropApp, back: () -> Unit) {
    val workers = records<Worker>(app, "workers")
    val names = workers.associate { it.id to it.name }
    val lists = rememberLoad {
        app.online<CashAdvance>("cash_advances?order=requested_at.desc&limit=200") to app.online<Deduction>("deductions?order=work_date.desc&limit=200")
    }
    var worker by remember { mutableStateOf<Worker?>(null) }
    var day by remember { mutableStateOf(today()) }
    var label by remember { mutableStateOf("") }
    var pesos by remember { mutableStateOf("") }
    val action = rememberAction()
    val centavos = centavos(pesos)?.takeIf { it > 0 }
    val paid = { payslip: String? -> if (payslip != null) t("Deducted") else t("Waiting for the next payroll") }
    Screen(t("Cash advances"), back) {
        ErrorText(lists.error ?: action.error)
        Text(t("Requests are decided in Approvals."))
        lists.data?.first?.forEach { a ->
            Text("${dayOf(a.requestedAt)} · ${names[a.workerId]} · ${peso(a.amountCentavos)} ${a.reason.orEmpty()}\n${statusName(a.status)}${if (a.status == ReviewStatus.APPROVED) " – " + paid(a.deductedInPayslipId) else ""}")
        }
        Text(t("Other deductions"), style = MaterialTheme.typography.titleLarge)
        Panel {
            Choice(t("Worker"), workers.filter { it.active }.sortedBy { it.name.lowercase() }, worker, { it.name }) { worker = it }
            DayField(t("Day"), day) { day = it }
            Input(t("What for (loan, meals…)"), label) { label = it }
            Input(t("Amount in pesos"), pesos, number = true) { pesos = it }
            BigButton(t("Add deduction"), worker != null && label.isNotBlank() && centavos != null && !action.busy) {
                action.run {
                    val record = Deduction(workerId = worker!!.id, workDate = day.toString(), label = label.trim(), amountCentavos = centavos!!)
                    app.store.save("deductions", record.id, record)
                    app.store.sync()
                    label = ""
                    pesos = ""
                    lists.reload()
                }
            }
        }
        lists.data?.second?.forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${d.workDate} · ${names[d.workerId]} · ${peso(d.amountCentavos)} ${d.label}\n${paid(d.deductedInPayslipId)}", Modifier.weight(1f))
                if (d.deductedInPayslipId == null) TextButton({ action.run { app.store.cloud.delete("deductions?id=eq.${d.id}"); lists.reload() } }) { Text(t("Remove")) }
            }
        }
    }
}

@Composable
private fun PayrollScreen(app: FarmCropApp, back: () -> Unit) {
    var from by remember { mutableStateOf(today().minusDays(6)) }
    var to by remember { mutableStateOf(today()) }
    var open by remember { mutableStateOf<Payroll?>(null) }
    val preview = rememberLoad(from, to) { json.decodeFromString<List<PayPreview>>(app.store.cloud.rpc("payroll_preview", period(from, to))) }
    val saved = rememberLoad { app.online<Payroll>("payrolls?order=to_day.desc&limit=100") }
    val action = rememberAction()
    val refresh = { preview.reload(); saved.reload() }
    open?.let { payroll ->
        PayslipsScreen(app, payroll, action, { open = null }) {
            action.run {
                app.store.cloud.rpc("payroll_undo", buildJsonObject { put("payroll_id", payroll.id) })
                open = null
                refresh()
            }
        }
        return
    }
    Screen(t("Payroll & payslips"), back) {
        Row {
            for (days in listOf(7L, 15L)) TextButton({ from = today().minusDays(days - 1); to = today() }) { Text(if (days == 7L) t("Last 7 days") else t("Last 15 days")) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DayField(t("From"), from) { from = it; if (to < it) to = it }
            DayField(t("To"), to) { to = it; if (from > it) from = it }
        }
        ErrorText(preview.error ?: action.error)
        preview.data?.forEach { p ->
            Panel {
                Row {
                    Text(p.workerName, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    Text(peso(p.netCentavos), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                val work = when (p.payType) {
                    PayType.DAILY -> t("{0} days", amount(p.days))
                    PayType.PIECE -> "${amount(p.output)} ${p.pieceUnit.orEmpty()}"
                    PayType.MONTHLY -> t("Monthly share")
                    null -> t("No pay rate set")
                }
                Text("$work · ${t("Basic pay")} ${peso(p.basicCentavos)} · ${t("Overtime")} ${peso(p.overtimeCentavos)} · ${t("Deductions")} ${peso(p.advancesCentavos + p.deductionsCentavos + p.carriedInCentavos)}")
                if (p.noTimeOut > 0) ErrorText(t("{0} days without time-out, not paid", p.noTimeOut))
                p.otherOutput?.let { ErrorText(t("Not paid, different unit: {0}", it)) }
                if (p.carriedOutCentavos > 0) Text(t("Still owed, carried to the next payslip") + ": " + peso(p.carriedOutCentavos))
            }
        }
        Text(t("Saving makes the payslips and marks the advances as deducted."))
        BigButton(t("Save payroll"), !preview.data.isNullOrEmpty() && preview.error == null && !action.busy) {
            action.run {
                val id = json.decodeFromString<String>(app.store.cloud.rpc("payroll_save", period(from, to)))
                open = Payroll(id, from.toString(), to.toString())
                refresh()
            }
        }
        Text(t("Saved payrolls"), style = MaterialTheme.typography.titleLarge)
        ErrorText(saved.error)
        saved.data?.forEach { p -> OutlinedButton({ open = p }, Modifier.fillMaxWidth()) { Text("${p.fromDay} – ${p.toDay}") } }
    }
}

@Composable
private fun PayslipsScreen(app: FarmCropApp, payroll: Payroll, action: Action, back: () -> Unit, undo: () -> Unit) {
    val context = LocalContext.current
    val slips = rememberLoad(payroll.id) { app.online<Payslip>("payslips?payroll_id=eq.${payroll.id}&order=worker_name") }
    val pdf: suspend (List<Payslip>, String) -> java.io.File = { list, name ->
        withContext(Dispatchers.IO) { sharedFile(context, "$name.pdf").also { writePayslips(it, payroll, list) } }
    }
    val title = "${payroll.fromDay} – ${payroll.toDay}"
    Screen(title, back) {
        ErrorText(slips.error ?: action.error)
        val list = slips.data ?: return@Screen
        BigButton(t("Print all"), list.isNotEmpty() && !action.busy) { action.run { printPdf(context, pdf(list, "Payslips ${payroll.fromDay}")) } }
        list.forEach { slip ->
            Panel {
                Text(slip.workerName, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                payslipLines(slip).forEach { (label, value) -> Row { Text(label, Modifier.weight(1f)); Text(value) } }
                Row {
                    TextButton({ action.run { printPdf(context, pdf(listOf(slip), "Payslip ${slip.workerName}")) } }) { Text(t("Print")) }
                    TextButton({ action.run { share(context, pdf(listOf(slip), "Payslip ${slip.workerName}"), "application/pdf") } }) { Text(t("Share")) }
                }
            }
        }
        TextButton(undo, enabled = !action.busy) { Text(t("Undo this payroll")) }
    }
}

@Composable
private fun HistoryScreen(app: FarmCropApp, back: () -> Unit) {
    var from by remember { mutableStateOf(today().minusDays(30)) }
    var to by remember { mutableStateOf(today()) }
    var worker by remember { mutableStateOf<Pair<String, String>?>(null) }
    val context = LocalContext.current
    val action = rememberAction()
    val history = rememberLoad(from, to) {
        val payrolls = app.online<Payroll>("payrolls?from_day=lte.$to&to_day=gte.$from&order=from_day").associateBy { it.id }
        val slips = if (payrolls.isEmpty()) emptyList() else allPages<Payslip> { app.store.cloud.get("payslips?payroll_id=in.(${payrolls.keys.joinToString(",")})&order=worker_name,id&$it") }
        Triple(app.workDays(from, to), slips, payrolls)
    }
    // A list that draws only what is visible: a year can be thousands of days.
    Screen(t("History & Excel"), back, scroll = false) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DayField(t("From"), from) { from = it; if (to < it) to = it }
            DayField(t("To"), to) { to = it; if (from > it) from = it }
        }
        ErrorText(history.error ?: action.error)
        val (allDays, allSlips, payrolls) = history.data ?: return@Screen
        val everyone = "" to t("Everyone")
        Choice(t("Worker"), listOf(everyone) + allDays.map { it.workerId to it.name }.distinct(), worker ?: everyone, { it.second }) { worker = it }
        val id = worker?.first.orEmpty()
        val days = allDays.filter { id.isEmpty() || it.workerId == id }
        val slips = allSlips.filter { id.isEmpty() || it.workerId == id }
        BigButton(t("Share Excel file"), !action.busy) {
            action.run {
                val file = sharedFile(context, "FarmCrop $from $to.xlsx")
                withContext(Dispatchers.IO) { file.outputStream().use { writeXlsx(it, historySheets(days, slips, payrolls)) } }
                share(context, file, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(slips) { Text("${t("Pay")} ${payrolls[it.payrollId]?.fromDay} – ${payrolls[it.payrollId]?.toDay} · ${it.workerName} · ${peso(it.netCentavos)}", fontWeight = FontWeight.Bold) }
            items(days) { Text("${it.workDate} · ${it.name} · ${stateName(it.state)} · ${time(it.firstIn)} – ${time(it.lastOut)} · ${hours(it.minutes)}") }
        }
    }
}

@Composable
private fun SettingsScreen(app: FarmCropApp, back: () -> Unit) {
    // Read online first: saving old values would undo a change made on the website.
    val current = rememberLoad { app.online<Settings>("settings").first() }
    Screen(t("Settings"), back) {
        ErrorText(current.error)
        current.data?.let { SettingsForm(app, it) }
    }
}

@Composable
private fun SettingsForm(app: FarmCropApp, s: Settings) {
    val fields = remember {
        listOf(
            "Work starts" to s.workStart.take(5), "Minutes allowed before \"late\"" to "${s.graceMinutes}", "Work ends (overtime after this)" to s.workEnd.take(5),
            "Overtime rate in % (125 = 1.25×, 0 = none)" to "${s.overtimePercent}", "Half day: up to this many minutes" to "${s.halfDayMaxMinutes}",
            "Alert me about absences at" to s.absentAlertAt.take(5), "Random photo checks per day" to "${s.checksPerDay}", "Minutes to answer a photo check" to "${s.checkLimitMinutes}",
        ).map { (label, value) -> label to mutableStateOf(value) }
    }
    var pin by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    val action = rememberAction()
    fields.forEach { (label, value) -> Input(t(label), value.value) { value.value = it; saved = false } }
    Input(t("New caretaker PIN (4 to 8 numbers)"), pin, number = true, secret = true) { pin = it; saved = false }
    ErrorText(action.error)
    BigButton(t("Save"), !action.busy) {
        val text = fields.map { it.second.value.trim() }
        val changed = try {
            fun clock(i: Int) = LocalTime.parse(text[i].padStart(5, '0')).toString()
            fun number(i: Int, range: IntRange) = text[i].toInt().also { require(it in range) }
            require(pin.isEmpty() || Regex("\\d{4,8}").matches(pin))
            s.copy(
                workStart = clock(0), graceMinutes = number(1, 0..240), workEnd = clock(2), overtimePercent = number(3, 0..500),
                halfDayMaxMinutes = number(4, 0..720), absentAlertAt = clock(5), checksPerDay = number(6, 0..4), checkLimitMinutes = number(7, 1..120),
                caretakerPin = if (pin.isEmpty()) s.caretakerPin else hashPin(pin),
            )
        } catch (_: DateTimeParseException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        if (changed == null) action.error = t("Check the values: times like 07:00, numbers without letters.")
        else action.run {
            app.store.save("settings", "1", changed, edit = true)
            pin = ""
            saved = true
        }
    }
    if (saved) Text("✅ " + t("Saved"))
}
