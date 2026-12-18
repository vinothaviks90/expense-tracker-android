package ca.expensetracker.export

import android.content.ContentResolver
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import ca.expensetracker.domain.Money
import java.io.IOException
import java.time.LocalDate

class PdfExporter {
    /**
     * Generates a multi-page A4-like report with repeated table headings.
     * Caller must execute this on a background dispatcher.
     */
    @Throws(IOException::class)
    fun write(resolver: ContentResolver, uri: Uri, report: ExportReport) {
        val document = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 18f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        }
        var pageNumber = 0
        var page: PdfDocument.Page? = null
        var canvas: android.graphics.Canvas? = null
        var y = 0f

        fun startPage() {
            pageNumber++
            page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page!!.canvas
            y = 42f
            if (pageNumber == 1) {
                canvas!!.drawText(report.title, margin, y, titlePaint)
                y += 22f
                canvas!!.drawText(
                    "${LocalDate.ofEpochDay(report.startEpochDay)} to ${LocalDate.ofEpochDay(report.endEpochDay)}",
                    margin, y, paint
                )
                y += 18f
                canvas!!.drawText("Income: ${Money.formatCents(report.incomeCents)}", margin, y, paint); y += 14f
                canvas!!.drawText("Expenses: ${Money.formatCents(report.expenseCents)}", margin, y, paint); y += 14f
                canvas!!.drawText("Net balance: ${Money.formatCents(report.netCents)}", margin, y, paint); y += 24f
            }
            canvas!!.drawText("Date", margin, y, paint)
            canvas!!.drawText("Type", 112f, y, paint)
            canvas!!.drawText("Category / Merchant", 165f, y, paint)
            canvas!!.drawText("Amount", 475f, y, paint)
            y += 8f
            canvas!!.drawLine(margin, y, pageWidth - margin, y, paint)
            y += 14f
        }

        try {
            startPage()
            report.transactions.sortedWith(compareByDescending<ca.expensetracker.data.TransactionEntity> { it.dateEpochDay }.thenByDescending { it.id })
                .forEach { t ->
                    if (y > pageHeight - 52f) {
                        canvas!!.drawText("Page $pageNumber", pageWidth - 75f, pageHeight - 22f, paint)
                        document.finishPage(page!!)
                        startPage()
                    }
                    val categoryMerchant = (t.category + if (t.merchant.isBlank()) "" else " / ${t.merchant}")
                        .take(46)
                    canvas!!.drawText(LocalDate.ofEpochDay(t.dateEpochDay).toString(), margin, y, paint)
                    canvas!!.drawText(t.type, 112f, y, paint)
                    canvas!!.drawText(categoryMerchant, 165f, y, paint)
                    canvas!!.drawText(Money.formatCents(t.amountCents, t.currencyCode), 475f, y, paint)
                    y += 15f
                }
            canvas!!.drawText("Page $pageNumber", pageWidth - 75f, pageHeight - 22f, paint)
            document.finishPage(page!!)
            resolver.openOutputStream(uri)?.use { document.writeTo(it) }
                ?: throw IOException("Could not open destination file")
        } finally {
            document.close()
        }
    }
}
