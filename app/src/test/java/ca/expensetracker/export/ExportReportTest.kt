package ca.expensetracker.export

import ca.expensetracker.data.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportReportTest {
    @Test fun reportTotalsReconcileFromTransactions() {
        val report = ExportReport(
            title = "Test",
            startEpochDay = 20000,
            endEpochDay = 20030,
            transactions = listOf(
                TransactionEntity(type = "INCOME", amountCents = 10000, category = "Salary", dateEpochDay = 20001),
                TransactionEntity(type = "EXPENSE", amountCents = 1250, category = "Groceries", dateEpochDay = 20002),
                TransactionEntity(type = "EXPENSE", amountCents = 250, category = "Fuel", dateEpochDay = 20003)
            )
        )
        assertEquals(10000L, report.incomeCents)
        assertEquals(1500L, report.expenseCents)
        assertEquals(8500L, report.netCents)
    }

    @Test fun emptyReportHasZeroTotals() {
        val report = ExportReport("Empty", 20000, 20030, emptyList())
        assertEquals(0L, report.incomeCents)
        assertEquals(0L, report.expenseCents)
        assertEquals(0L, report.netCents)
    }
}
