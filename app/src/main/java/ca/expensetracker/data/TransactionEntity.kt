package ca.expensetracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Amounts are stored as positive integer cents. Transaction type determines
 * whether an amount contributes to income or expense totals.
 */
@Entity(tableName = "transactions", indices = [
    androidx.room.Index("dateEpochDay"),
    androidx.room.Index("category"),
    androidx.room.Index("type")
])
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // "INCOME" or "EXPENSE"
    val amountCents: Long,
    val currencyCode: String = "CAD",
    val category: String,
    val merchant: String = "",
    val paymentMethod: String = "Other",
    val dateEpochDay: Long,
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    init {
        require(type == "INCOME" || type == "EXPENSE") { "Unsupported transaction type" }
        require(amountCents > 0) { "Amount must be greater than zero" }
        require(currencyCode.matches(Regex("[A-Z]{3}"))) { "Invalid currency code" }
        require(category.isNotBlank()) { "Category is required" }
    }
}
