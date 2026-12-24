package com.farmcrop.app.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.farmcrop.app.FarmCropApp
import com.farmcrop.app.R
import com.farmcrop.app.Texts
import com.farmcrop.app.data.CheckStatus
import com.farmcrop.app.data.FakeServer
import com.farmcrop.app.data.PayType
import com.farmcrop.app.data.Payroll
import com.farmcrop.app.data.Payslip
import com.farmcrop.app.data.PhotoCheck
import com.farmcrop.app.data.Punch
import com.farmcrop.app.data.PunchType
import com.farmcrop.app.data.Settings
import com.farmcrop.app.data.Worker
import com.farmcrop.app.data.WorkerPay
import com.farmcrop.app.data.hashPin
import com.farmcrop.app.data.json
import com.farmcrop.app.data.today
import com.farmcrop.app.farm.OPEN_CHECKS
import com.farmcrop.app.farm.closeChecks
import com.farmcrop.app.farm.openChecks
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.ZipInputStream

/** Opens the real screens with a pretend server. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2000dp")
class ScreensTest {
    @get:Rule
    val rule = createComposeRule()
    private val app: FarmCropApp = ApplicationProvider.getApplicationContext()
    private val server = FakeServer()
    private val ana = Worker(id = "ana", name = "Ana", job = "Harvester")

    @Before
    fun start() {
        app.http = server
        // Android starts WorkManager on a real phone. Here nothing may upload by itself, so its tasks never run.
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().setExecutor { }.setTaskExecutor { }.build())
    }

    private fun signIn(role: String) = runBlocking {
        server.role = role
        server.rows("workers")["ana"] = JSONObject(json.encodeToString(ana))
        server.rows("worker_pay")["ana"] = JSONObject(json.encodeToString(WorkerPay("ana", PayType.DAILY, 50000)))
        server.rows("settings")["1"] = JSONObject(json.encodeToString(Settings(caretakerPin = hashPin("4821"))))
        assertEquals(null, app.store.cloud.signIn("a@x.ph", "right"))
        app.store.sync()
    }

    private fun open(screen: @Composable () -> Unit) = rule.setContent { screen() }
    private fun see(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) {
        see(text)
        rule.onAllNodesWithText(text)[0].performScrollTo().performClick()
    }
    private fun write(label: String, text: String) = rule.onNode(hasSetTextAction() and hasText(label, substring = true)).performTextInput(text)
    private fun until(done: suspend () -> Boolean) = rule.waitUntil(10_000) { runBlocking { done() } }

    @Test
    fun everyOwnerSectionOpens() {
        signIn("owner")
        val day = today().toString()
        server.answers["attendance_days"] = """[{"work_date":"$day","worker_id":"ana","name":"Ana","job":"Harvester","photo_path":null,"state":"late",
            "first_in":"${day}T00:00:00+00:00","last_out":null,"minutes":0,"clocked_in":true,"needs_review":true,"spots":null,"flags":"Weak GPS"}]"""
        server.answers["approvals"] = """[{"kind":"cash_advances","id":"c1","worker_name":"Ana","at":"${day}T00:00:00+00:00","title":"Cash advance",
            "detail":null,"photo_path":null,"before_photo_path":null,"amount_centavos":20000}]"""
        server.answers["alerts"] = """[{"kind":"absent","alert_key":"a","who":"Ben","detail":null}]"""
        server.answers["payroll_preview"] = """[{"worker_id":"ana","worker_name":"Ana","job":"x","pay_type":null,"rate_centavos":null,"piece_unit":null,"days":2.5,
            "output":0,"overtime_minutes":0,"basic_centavos":125000,"overtime_centavos":0,"advances_centavos":0,"deductions_centavos":0,"carried_in_centavos":0,
            "net_centavos":125000,"carried_out_centavos":0,"no_time_out":1,"other_output":null}]"""
        val section = androidx.compose.runtime.mutableStateOf("")
        open { androidx.compose.runtime.key(section.value) { if (section.value.isEmpty()) OwnerHome(app, null) {} else OwnerSection(app, section.value) {} } }
        see("Payroll & payslips")
        mapOf(
            "report" to "Ana – Late", "approvals" to "₱200.00", "workers" to "₱500.00 per day", "tasks" to "none chosen = everyone", "advances" to "Other deductions",
            "payroll" to "₱1,250.00", "history" to "Ana · Late", "spots" to "Save this spot", "settings" to "Work starts",
        ).forEach { (name, text) ->
            section.value = name
            see(text)
        }
    }

    @Test
    fun ownerAddsAWorkerWithPay() {
        signIn("owner")
        open { OwnerSection(app, "workers") {} }
        tap("Add worker")
        write("Name", "Ben")
        write("Job", "Picker")
        write("Rate in pesos", "350.50")
        tap("Save")
        until { app.store.sync(); server.rows("worker_pay").size == 2 }
        assertEquals("Ben", server.rows("workers").values.last().getString("name"))
        assertEquals(35050, server.rows("worker_pay").values.last().getInt("rate_centavos"))
    }

    @Test
    fun ownerApproves() {
        signIn("owner")
        server.answers["approvals"] = """[{"kind":"attendance","id":"p1","worker_name":"Ana","at":"2026-01-05T00:00:00+00:00","title":"IN MANUAL",
            "detail":"Forgot","photo_path":null,"before_photo_path":null,"amount_centavos":null}]"""
        open { OwnerSection(app, "approvals") {} }
        see("Manual time in")
        tap("Approve")
        until { server.calls.any { it.first == "review" } }
        assertEquals("""{"kind":"attendance","record_id":"p1","approve":true}""", server.calls.first { it.first == "review" }.second)
    }

    @Test
    fun manualLogNeedsThePinAndReview() {
        signIn("farm")
        open { ManualScreen(app) {} }
        see("Caretaker PIN")
        write("PIN", "1111")
        tap("OK")
        see("Wrong PIN.")
        write("PIN", "4821")
        tap("OK")
        tap("Worker: Choose…")
        tap("Ana")
        tap("Save")
        until { app.store.list<Punch>("attendance").isNotEmpty() }
        val saved = runBlocking { app.store.list<Punch>("attendance").single() }
        assertEquals("MANUAL PENDING_REVIEW IN", "${saved.source} ${saved.status} ${saved.type}")
    }

    @Test
    fun ownerAreaOpensOnlyWithThePin() {
        signIn("farm")
        app.settings.setPin("2468")
        val opened = mutableListOf<String>()
        open { FarmHome(app) { opened += it } }
        tap("Owner area")
        see("Owner PIN")
        write("PIN", "1111")
        tap("OK")
        see("Wrong PIN.")
        assertTrue(opened.isEmpty())
        write("PIN", "2468")
        tap("OK")
        rule.waitForIdle()
        assertEquals(listOf("owner"), opened)
    }

    @Test
    fun advanceIsRequested() {
        signIn("farm")
        open { AdvanceScreen(app) {} }
        tap("Worker: Choose…")
        tap("Ana")
        write("Amount in pesos", "200")
        rule.onNodeWithText("Send to the owner").assertIsEnabled()
        tap("Send to the owner")
        until { app.store.sync(); server.rows("cash_advances").size == 1 }
        assertEquals(20000, server.rows("cash_advances").values.single().getInt("amount_centavos"))
    }

    @Test
    fun farmScreensOpenInFilipino() {
        signIn("farm")
        Texts.filipino = true
        try {
            open { FarmHome(app) {} }
            see("Ana")
            see("Pindutin ang iyong litrato para mag-time in o time out.")
        } finally {
            Texts.filipino = false
        }
    }

    @Test
    fun punchAndTaskScreensOpenWithoutACamera() {
        signIn("farm")
        val which = androidx.compose.runtime.mutableStateOf(0)
        open { if (which.value == 0) PunchScreen(app, "ana") {} else if (which.value == 1) TasksScreen(app) {} else CheckScreen(app) {} }
        see("TIME IN")
        which.value = 1
        see("No tasks today.")
        which.value = 2
        see("Nobody has to take a photo now.")
    }

    @Test
    fun photoCheckCoversThoseClockedInAndMissedOnesAreRecorded() = runBlocking {
        signIn("farm")
        val now = Instant.now()
        assertTrue(openChecks(app.store, now).isEmpty())
        val came = Punch(workerId = "ana", type = PunchType.IN, timestamp = now.minusSeconds(3600).toString(), workDate = today(now).toString())
        app.store.save("attendance", came.id, came)
        assertEquals(listOf("ana"), openChecks(app.store, now).map { it.workerId })
        assertEquals(1, closeChecks(app.store, now.plusSeconds(599)).size)
        // Answered in time, but the GPS is still searching when the time runs out.
        val answered = PhotoCheck(workerId = "ana", workDate = today(now).toString(), scheduledAt = now.toString(), respondedAt = now.toString(), status = CheckStatus.DONE)
        app.store.saveDraft(OPEN_CHECKS, answered.id, answered)
        assertTrue(closeChecks(app.store, now.plusSeconds(601)).isEmpty())
        assertEquals(CheckStatus.MISSED, app.store.list<PhotoCheck>("photo_checks").single().status)
        // The app was closed before the GPS answered: the answer still counts.
        closeChecks(app.store, now.plusSeconds(661))
        assertTrue(app.store.list<PhotoCheck>(OPEN_CHECKS).isEmpty())
        assertEquals(setOf(CheckStatus.MISSED, CheckStatus.DONE), app.store.list<PhotoCheck>("photo_checks").map { it.status }.toSet())
    }

    @Test
    fun leavingTheScreenDoesNotLoseARecordThatWaitsForGps() = runBlocking {
        val position = Position(app)
        val screen = launch { position.read() }
        val saving = async { position.await() }
        delay(200)
        assertTrue(saving.isActive)
        screen.cancel()
        assertNull(withTimeout(2_000) { saving.await() })
    }

    @Test
    fun photoCheckRingsUntilSomeoneClosesIt() {
        signIn("farm")
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("x", "x", NotificationManager.IMPORTANCE_HIGH))
        manager.notify(1, Notification.Builder(app, "x").setSmallIcon(R.drawable.ic_notification).build())
        open { CheckScreen(app) {} }
        see("Nobody has to take a photo now.")
        assertEquals(1, manager.activeNotifications.size)
        tap("OK")
        rule.waitForIdle()
        assertEquals(0, manager.activeNotifications.size)
    }

    @Test
    fun payslipAndExcelHaveTheAmounts() {
        val slip = Payslip(
            "s", "p", "ana", "Ana <&>", "Harvester", PayType.DAILY, 50000, null, 2.5, 0.0, 120, 125000, 15625, 60000, 5000, 0, 75625, 0,
        )
        assertEquals(
            listOf(
                "Basic pay (2.5 days × ₱500.00 per day)" to "₱1,250.00", "Overtime (2:00)" to "₱156.25", "Cash advances" to "-₱600.00",
                "Other deductions" to "-₱50.00", "Take-home pay" to "₱756.25",
            ),
            payslipLines(slip),
        )
        val out = ByteArrayOutputStream()
        writeXlsx(out, historySheets(emptyList(), listOf(slip, slip), mapOf("p" to Payroll("p", "2026-01-01", "2026-01-07"))))
        val files = mutableMapOf<String, String>()
        ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { files[it.name] = zip.readBytes().decodeToString() }
        }
        val pay = files.getValue("xl/worksheets/sheet2.xml")
        assertTrue(pay, "Ana &lt;&amp;&gt;" in pay && "<v>756.25</v>" in pay && "<v>1512.50</v>" in pay)
        files.values.forEach { javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it.byteInputStream()) }
    }
}
