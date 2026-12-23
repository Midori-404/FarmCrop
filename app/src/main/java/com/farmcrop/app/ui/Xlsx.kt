package com.farmcrop.app.ui

import com.farmcrop.app.data.Payroll
import com.farmcrop.app.data.Payslip
import com.farmcrop.app.data.WorkDay
import com.farmcrop.app.t
import com.farmcrop.app.tFlags
import java.io.OutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Cells are text, numbers (BigDecimal) or null. */
class Sheet(val name: String, val rows: List<List<Any?>>)

private const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
private const val RELS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val PACKAGE = "http://schemas.openxmlformats.org/package/2006"

private fun escape(text: String) = text.filter { it >= ' ' || it == '\n' || it == '\t' }
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** A plain Excel file: text and numbers, no styling. The website's xlsx.ts writes the same layout. */
fun writeXlsx(out: OutputStream, sheets: List<Sheet>) {
    val numbers = sheets.indices.map { it + 1 }
    val files = linkedMapOf(
        "[Content_Types].xml" to """<Types xmlns="$PACKAGE/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>${numbers.joinToString("") { """<Override PartName="/xl/worksheets/sheet$it.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" }}</Types>""",
        "_rels/.rels" to """<Relationships xmlns="$PACKAGE/relationships"><Relationship Id="rId1" Type="$RELS/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
        "xl/workbook.xml" to """<workbook xmlns="$MAIN" xmlns:r="$RELS"><sheets>${numbers.joinToString("") { """<sheet name="${escape(sheets[it - 1].name)}" sheetId="$it" r:id="rId$it"/>""" }}</sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to """<Relationships xmlns="$PACKAGE/relationships">${numbers.joinToString("") { """<Relationship Id="rId$it" Type="$RELS/worksheet" Target="worksheets/sheet$it.xml"/>""" }}</Relationships>""",
    )
    sheets.forEachIndexed { i, sheet ->
        val rows = sheet.rows.joinToString("") { row ->
            row.joinToString("", "<row>", "</row>") { cell ->
                when (cell) {
                    null -> "<c/>"
                    is BigDecimal -> "<c><v>${cell.toPlainString()}</v></c>"
                    else -> """<c t="inlineStr"><is><t xml:space="preserve">${escape(cell.toString())}</t></is></c>"""
                }
            }
        }
        files["xl/worksheets/sheet${i + 1}.xml"] = """<worksheet xmlns="$MAIN"><sheetData>$rows</sheetData></worksheet>"""
    }
    ZipOutputStream(out).use { zip ->
        files.forEach { (name, text) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>$text""".toByteArray())
            zip.closeEntry()
        }
    }
}

private fun total(rows: List<List<Any?>>, column: Int) = rows.fold(BigDecimal.ZERO) { sum, row -> sum + row[column] as BigDecimal }

/** The Excel file: attendance per day, and pay in pesos, each ending in a total. */
fun historySheets(days: List<WorkDay>, slips: List<Payslip>, payrolls: Map<String, Payroll>): List<Sheet> {
    val attendance = days.map { d ->
        listOf(
            d.workDate, d.name, d.job, stateName(d.state), d.firstIn?.let { time(it) }, d.lastOut?.let { time(it) },
            BigDecimal(d.minutes).divide(BigDecimal(60), 2, RoundingMode.HALF_UP), d.spots, t("Needs review").takeIf { d.needsReview }, d.flags?.let { tFlags(it) },
        )
    }
    val pay = slips.map { s ->
        listOf(payrolls[s.payrollId]?.fromDay, payrolls[s.payrollId]?.toDay, s.workerName) + listOf(
            s.basicCentavos, s.overtimeCentavos, s.advancesCentavos, s.deductionsCentavos, s.carriedInCentavos, s.netCentavos, s.carriedOutCentavos,
        ).map { BigDecimal(it).movePointLeft(2) }
    }
    return listOf(
        Sheet(
            t("Attendance"),
            listOf(listOf(t("Day"), t("Name"), t("Job"), t("Status"), t("Time in"), t("Time out"), t("Hours"), t("Spot"), t("Needs review"), t("Notes"))) +
                attendance + listOf(listOf(t("Total"), null, null, null, null, null, total(attendance, 6))),
        ),
        Sheet(
            t("Pay"),
            listOf(
                listOf(
                    t("From"), t("To"), t("Name"), t("Basic pay"), t("Overtime"), t("Cash advances"), t("Other deductions"),
                    t("Carried over from last payslip"), t("Take-home pay"), t("Still owed, carried to the next payslip"),
                ),
            ) + pay + listOf(listOf(t("Total"), null, null) + (3..9).map { total(pay, it) }),
        ),
    )
}
