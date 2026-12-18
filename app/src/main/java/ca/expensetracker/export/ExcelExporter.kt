package ca.expensetracker.export

import android.content.ContentResolver
import android.net.Uri
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.io.IOException
import java.time.LocalDate

class ExcelExporter {
    /**
     * Writes a real XLSX workbook to a URI obtained from ACTION_CREATE_DOCUMENT.
     * Caller must execute this on a background dispatcher.
     */
    @Throws(IOException::class)
    fun write(resolver: ContentResolver, uri: Uri, report: ExportReport) {
        resolver.openOutputStream(uri)?.use { output -> write(output, report) }
            ?: throw IOException("Could not open destination file")
    }

    /**
     * Stream-based core, separated from Android types so the workbook can be
     * generated and verified in plain JVM unit tests.
     */
    @Throws(IOException::class)
    fun write(output: java.io.OutputStream, report: ExportReport) {
        val workbook = XSSFWorkbook()
        try {
            val headerStyle = workbook.createCellStyle().apply {
                val font = workbook.createFont().apply { bold = true }
                setFont(font)
            }
            val transactions = workbook.createSheet("Transactions")
            val headers = listOf("ID", "Date", "Type", "Category", "Merchant", "Payment Method", "Amount", "Currency", "Notes")
            val header = transactions.createRow(0)
            headers.forEachIndexed { index, label ->
                header.createCell(index).apply {
                    setCellValue(label)
                    cellStyle = headerStyle
                }
            }
            report.transactions.forEachIndexed { index, t ->
                val row = transactions.createRow(index + 1)
                row.createCell(0).setCellValue(t.id.toDouble())
                row.createCell(1).setCellValue(LocalDate.ofEpochDay(t.dateEpochDay).toString())
                row.createCell(2).setCellValue(t.type)
                row.createCell(3).setCellValue(t.category)
                row.createCell(4).setCellValue(t.merchant)
                row.createCell(5).setCellValue(t.paymentMethod)
                row.createCell(6).setCellValue(t.amountCents / 100.0)
                row.createCell(7).setCellValue(t.currencyCode)
                // Explicitly write as a string; user text must never become a formula.
                row.createCell(8).setCellValue(t.notes)
            }
            headers.indices.forEach { transactions.setColumnWidth(it, if (it == 8) 9000 else 5000) }
            transactions.createFreezePane(0, 1)
            transactions.setAutoFilter(org.apache.poi.ss.util.CellRangeAddress(0, report.transactions.size, 0, headers.lastIndex))

            val monthly = workbook.createSheet("Summary")
            monthly.createRow(0).createCell(0).setCellValue("Report")
            monthly.getRow(0).createCell(1).setCellValue(report.title)
            monthly.createRow(1).apply {
                createCell(0).setCellValue("Start date")
                createCell(1).setCellValue(LocalDate.ofEpochDay(report.startEpochDay).toString())
            }
            monthly.createRow(2).apply {
                createCell(0).setCellValue("End date")
                createCell(1).setCellValue(LocalDate.ofEpochDay(report.endEpochDay).toString())
            }
            monthly.createRow(4).apply {
                createCell(0).setCellValue("Income (CAD)")
                createCell(1).setCellValue(report.incomeCents / 100.0)
            }
            monthly.createRow(5).apply {
                createCell(0).setCellValue("Expenses (CAD)")
                createCell(1).setCellValue(report.expenseCents / 100.0)
            }
            monthly.createRow(6).apply {
                createCell(0).setCellValue("Net balance (CAD)")
                createCell(1).setCellValue(report.netCents / 100.0)
            }

            val categories = workbook.createSheet("Category Summary")
            categories.createRow(0).apply {
                createCell(0).setCellValue("Category")
                createCell(1).setCellValue("Expenses (CAD)")
                createCell(2).setCellValue("Transaction count")
            }
            report.transactions.filter { it.type == "EXPENSE" }
                .groupBy { it.category }.toSortedMap().entries.forEachIndexed { i, entry ->
                    val row = categories.createRow(i + 1)
                    row.createCell(0).setCellValue(entry.key)
                    row.createCell(1).setCellValue(entry.value.sumOf { it.amountCents } / 100.0)
                    row.createCell(2).setCellValue(entry.value.size.toDouble())
                }
            (0..2).forEach { categories.setColumnWidth(it, 7000) }

            workbook.write(output)
        } finally {
            workbook.close()
        }
    }
}
