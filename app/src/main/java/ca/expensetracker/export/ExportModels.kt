package ca.expensetracker.export

import ca.expensetracker.data.TransactionEntity
import java.time.LocalDate

/** Pure date-range helpers for exports (JVM-testable). Epoch-day bounds, inclusive. */
object ReportRanges {
    fun all(): Pair<Long, Long> =
        LocalDate.of(1900, 1, 1).toEpochDay() to LocalDate.of(2100, 12, 31).toEpochDay()

    fun currentMonth(today: LocalDate): Pair<Long, Long> {
        val first = today.withDayOfMonth(1)
        val last = first.plusMonths(1).minusDays(1)
        return first.toEpochDay() to last.toEpochDay()
    }

    fun last30Days(today: LocalDate): Pair<Long, Long> =
        today.minusDays(29).toEpochDay() to today.toEpochDay()

    fun currentYear(today: LocalDate): Pair<Long, Long> =
        LocalDate.of(today.year, 1, 1).toEpochDay() to LocalDate.of(today.year, 12, 31).toEpochDay()
}

data class ExportReport(
    val title: String,
    val startEpochDay: Long,
    val endEpochDay: Long,
    val transactions: List<TransactionEntity>
) {
    val incomeCents: Long
        get() = transactions.filter { it.type == "INCOME" }.fold(0L) { acc, t -> Math.addExact(acc, t.amountCents) }
    val expenseCents: Long
        get() = transactions.filter { it.type == "EXPENSE" }.fold(0L) { acc, t -> Math.addExact(acc, t.amountCents) }
    val netCents: Long get() = Math.subtractExact(incomeCents, expenseCents)
}
