package com.farmcrop.app.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.elementNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The phone's classes must fit the database, which is written in SQL. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
class ModelsTest {
    private val sql = File("../supabase/migrations").listFiles()!!.sorted().joinToString("\n") { it.readText() }

    private fun names(serializer: KSerializer<*>) =
        serializer.descriptor.elementNames.map { it.replace(Regex("[A-Z]")) { c -> "_" + c.value.lowercase() } }.toSet()

    private fun columns(table: String): Map<String, String> {
        val create = Regex("create table public\\.$table \\((.*?)\\n\\);", RegexOption.DOT_MATCHES_ALL).find(sql)!!.groupValues[1]
        val added = Regex("alter table public\\.$table\\n(.*?);", RegexOption.DOT_MATCHES_ALL).findAll(sql).joinToString("\n") { it.groupValues[1] }
        val all = create.lines() + added.lines().map { it.trim().removePrefix("add column ") }
        return all.mapNotNull { Regex("^\\s*\"?([a-z_]+)\"? ((?:uuid|text|int|bigint|real|double|numeric|boolean|date|time|timestamptz)\\b.*)").find(it) }
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun everyRecordFitsItsTable() {
        mapOf(
            "workers" to Worker.serializer(), "worker_pay" to WorkerPay.serializer(), "settings" to Settings.serializer(), "spots" to Spot.serializer(),
            "attendance" to Punch.serializer(), "photo_checks" to PhotoCheck.serializer(), "tasks" to FarmTask.serializer(),
            "task_progress" to TaskProgress.serializer(), "cash_advances" to CashAdvance.serializer(), "deductions" to Deduction.serializer(),
            "payrolls" to Payroll.serializer(), "payslips" to Payslip.serializer(),
        ).forEach { (table, serializer) ->
            val columns = columns(table)
            assertEquals("$table has no such column", emptySet<String>(), names(serializer) - columns.keys)
            val required = columns.filterValues { "not null" in it && "default" !in it || "primary key" in it }.keys
            assertEquals("$table needs these too", emptySet<String>(), required - names(serializer))
        }
    }

    @Test
    fun everyAnswerFitsItsFunction() {
        mapOf(
            "attendance_days" to WorkDay.serializer(), "approvals" to Approval.serializer(), "alerts" to Alert.serializer(), "payroll_preview" to PayPreview.serializer(),
        ).forEach { (function, serializer) ->
            val answer = sql.substringAfter("create function public.$function(").substringAfter("returns table (").substringBefore("language sql")
            names(serializer).forEach { assertTrue("$function does not return $it", Regex("\\b$it\\b").containsMatchIn(answer)) }
        }
    }
}
