package ca.expensetracker.export

import ca.expensetracker.data.TransactionEntity
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/**
 * Verifies the real XLSX the app produces: Apache POI runs on the JVM, so the
 * workbook is generated and re-opened here and its rows/totals are checked.
 * (PDF generation uses Android's PdfDocument and cannot run on the JVM.)
 */
class ExcelExporterTest {

    private fun report() = ExportReport(
        title = "Test Report",
        startEpochDay = 20300,
        endEpochDay = 20331,
        transactions = listOf(
            TransactionEntity(id = 1, type = "INCOME", amountCents = 250000, category = "Salary", merchant = "Employer Inc", paymentMethod = "E-Transfer", dateEpochDay = 20300, notes = "pay"),
            TransactionEntity(id = 2, type = "EXPENSE", amountCents = 1234, category = "Groceries", merchant = "Store", paymentMethod = "Credit", dateEpochDay = 20301, notes = ""),
            TransactionEntity(id = 3, type = "EXPENSE", amountCents = 5000, category = "Fuel", merchant = "", paymentMethod = "Debit", dateEpochDay = 20302, notes = "")
        )
    )

    @Test fun workbookOpensWithCorrectRowsAndTotals() {
        val out = ByteArrayOutputStream()
        ExcelExporter().write(out, report())

        val workbook = XSSFWorkbook(ByteArrayInputStream(out.toByteArray()))
        assertNotNull(workbook.getSheet("Transactions"))
        assertNotNull(workbook.getSheet("Summary"))
        assertNotNull(workbook.getSheet("Category Summary"))

        val tx = workbook.getSheet("Transactions")
        assertEquals(4, tx.lastRowNum + 1) // header + 3 transactions
        assertEquals("Salary", tx.getRow(1).getCell(3).stringCellValue)
        assertEquals(2500.0, tx.getRow(1).getCell(6).numericCellValue, 0.001)
        assertEquals(12.34, tx.getRow(2).getCell(6).numericCellValue, 0.001)

        val summary = workbook.getSheet("Summary")
        assertEquals(2500.0, summary.getRow(4).getCell(1).numericCellValue, 0.001)   // income
        assertEquals(62.34, summary.getRow(5).getCell(1).numericCellValue, 0.001)   // expenses
        assertEquals(2437.66, summary.getRow(6).getCell(1).numericCellValue, 0.001)  // net

        val categories = workbook.getSheet("Category Summary")
        assertEquals(3, categories.lastRowNum + 1) // header + Groceries + Fuel
        workbook.close()
    }

    @Test fun emptyReportStillProducesValidWorkbook() {
        val empty = ExportReport("Empty", 20300, 20331, emptyList())
        val out = ByteArrayOutputStream()
        ExcelExporter().write(out, empty)
        val workbook = XSSFWorkbook(ByteArrayInputStream(out.toByteArray()))
        assertEquals(1, workbook.getSheet("Transactions").lastRowNum + 1) // header only
        workbook.close()
    }
}

class ReportRangesTest {
    @Test fun currentMonthBounds() {
        val (start, end) = ReportRanges.currentMonth(LocalDate.of(2026, 2, 10))
        assertEquals(LocalDate.of(2026, 2, 1).toEpochDay(), start)
        assertEquals(LocalDate.of(2026, 2, 28).toEpochDay(), end)
    }

    @Test fun last30DaysBounds() {
        val today = LocalDate.of(2026, 10, 21)
        val (start, end) = ReportRanges.last30Days(today)
        assertEquals(today.toEpochDay(), end)
        assertEquals(29, end - start)
    }

    @Test fun currentYearBounds() {
        val (start, end) = ReportRanges.currentYear(LocalDate.of(2026, 6, 15))
        assertEquals(LocalDate.of(2026, 1, 1).toEpochDay(), start)
        assertEquals(LocalDate.of(2026, 12, 31).toEpochDay(), end)
    }
}
