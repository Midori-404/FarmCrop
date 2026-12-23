package com.farmcrop.app.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.farmcrop.app.data.PayType
import com.farmcrop.app.data.Payroll
import com.farmcrop.app.data.Payslip
import com.farmcrop.app.t
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Label and amount, top to bottom. Lines of ₱0 are left out, except the basic pay. */
fun payslipLines(slip: Payslip): List<Pair<String, String>> {
    val work = when (slip.payType) {
        PayType.DAILY -> t("{0} days", amount(slip.days))
        PayType.PIECE -> "${amount(slip.output)} ${slip.pieceUnit.orEmpty()}"
        PayType.MONTHLY -> t("Monthly share")
    }
    val minus = { label: String, centavos: Long -> (label to "-" + peso(centavos)).takeIf { centavos > 0 } }
    return listOfNotNull(
        "${t("Basic pay")} ($work × ${rate(slip.rateCentavos, slip.payType, slip.pieceUnit)})" to peso(slip.basicCentavos),
        ("${t("Overtime")} (${hours(slip.overtimeMinutes)})" to peso(slip.overtimeCentavos)).takeIf { slip.overtimeCentavos > 0 },
        minus(t("Cash advances"), slip.advancesCentavos),
        minus(t("Other deductions"), slip.deductionsCentavos),
        minus(t("Carried over from last payslip"), slip.carriedInCentavos),
        t("Take-home pay") to peso(slip.netCentavos),
        (t("Still owed, carried to the next payslip") to peso(slip.carriedOutCentavos)).takeIf { slip.carriedOutCentavos > 0 },
    )
}

/** One A5 page per payslip, with signature lines. */
fun writePayslips(file: File, payroll: Payroll, slips: List<Payslip>) {
    val pdf = PdfDocument()
    val plain = Paint().apply { textSize = 10f; isAntiAlias = true }
    val bold = Paint(plain).apply { typeface = Typeface.DEFAULT_BOLD; textSize = 12f }
    val right = 390f
    slips.forEachIndexed { index, slip ->
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(420, 595, index + 1).create())
        val canvas = page.canvas
        canvas.drawText("FarmCrop – ${t("Payslip")}", 30f, 45f, bold)
        canvas.drawText("${payroll.fromDay} – ${payroll.toDay}", 30f, 65f, plain)
        canvas.drawText(slip.workerName, 30f, 95f, bold)
        canvas.drawText(slip.job, 30f, 110f, plain)
        var y = 145f
        payslipLines(slip).forEach { (label, value) ->
            val paint = if (label == t("Take-home pay")) bold else plain
            canvas.drawText(label, 30f, y, paint)
            canvas.drawText(value, right - paint.measureText(value), y, paint)
            canvas.drawLine(30f, y + 6, right, y + 6, Paint().apply { alpha = 60 })
            y += 24
        }
        for ((label, x) in listOf(t("Received by") to 30f, t("Paid by") to 220f)) {
            canvas.drawLine(x, 510f, x + 170, 510f, plain)
            canvas.drawText(label, x, 524f, plain)
        }
        pdf.finishPage(page)
    }
    file.outputStream().use { pdf.writeTo(it) }
    pdf.close()
}

/** Opens Android's print screen. context must be the activity. */
fun printPdf(context: Context, file: File) {
    val adapter = object : PrintDocumentAdapter() {
        override fun onLayout(old: PrintAttributes?, new: PrintAttributes, signal: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) {
            callback.onLayoutFinished(PrintDocumentInfo.Builder(file.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), old != new)
        }

        override fun onWrite(pages: Array<out PageRange>, target: ParcelFileDescriptor, signal: CancellationSignal?, callback: WriteResultCallback) {
            try {
                file.inputStream().use { input -> FileOutputStream(target.fileDescriptor).use { input.copyTo(it) } }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: IOException) {
                callback.onWriteFailed(e.message)
            }
        }
    }
    (context.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(file.name, adapter, null)
}
