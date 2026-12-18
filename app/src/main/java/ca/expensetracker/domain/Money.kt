package ca.expensetracker.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

object Money {
    fun toCents(input: String): Long {
        val amount = input.trim().toBigDecimalOrNull()
            ?: throw IllegalArgumentException("Enter a valid amount")
        require(amount > BigDecimal.ZERO) { "Amount must be greater than zero" }
        require(amount.scale().coerceAtLeast(0) <= 2) { "CAD amounts support at most two decimal places" }
        return amount.setScale(2, RoundingMode.UNNECESSARY)
            .movePointRight(2).longValueExact()
    }

    fun formatCents(cents: Long, currencyCode: String = "CAD"): String {
        val formatter = NumberFormat.getCurrencyInstance(Locale.CANADA)
        formatter.currency = Currency.getInstance(currencyCode)
        return formatter.format(BigDecimal.valueOf(cents, 2))
    }

    fun netCents(incomeCents: Long, expenseCents: Long): Long =
        Math.subtractExact(incomeCents, expenseCents)
}
