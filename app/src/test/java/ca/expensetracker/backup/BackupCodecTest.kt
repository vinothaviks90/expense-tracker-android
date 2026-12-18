package ca.expensetracker.backup

import ca.expensetracker.data.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private fun sampleTransactions() = listOf(
        TransactionEntity(
            id = 1, type = "INCOME", amountCents = 250000, category = "Salary",
            merchant = "Employer Inc", paymentMethod = "E-Transfer",
            dateEpochDay = 20300, notes = "October pay",
            createdAtMillis = 111111, updatedAtMillis = 222222
        ),
        TransactionEntity(
            id = 2, type = "EXPENSE", amountCents = 1234, category = "Groceries",
            merchant = "Store | Mart", paymentMethod = "Credit",
            dateEpochDay = 20301, notes = "milk \\ eggs\nsecond line",
            createdAtMillis = 333333, updatedAtMillis = 444444
        ),
        TransactionEntity(
            id = 3, type = "EXPENSE", amountCents = 5000, category = "Fuel",
            dateEpochDay = 20302, createdAtMillis = 555555, updatedAtMillis = 666666
        )
    )

    @Test fun roundTripPreservesEveryField() {
        val original = sampleTransactions()
        val parsed = BackupCodec.parse(BackupCodec.serialize(original, exportedAtMillis = 999000))
        assertEquals(999000L, parsed.exportedAtMillis)
        assertEquals(original, parsed.transactions)
    }

    @Test fun roundTripEmptyDatabase() {
        val parsed = BackupCodec.parse(BackupCodec.serialize(emptyList(), exportedAtMillis = 5L))
        assertEquals(0, parsed.transactions.size)
        assertEquals(5L, parsed.exportedAtMillis)
    }

    @Test fun tamperedDataFailsChecksum() {
        val text = BackupCodec.serialize(sampleTransactions(), exportedAtMillis = 1L)
        val tampered = text.replace("Groceries", "Groceriez")
        val error = assertThrows(BackupCodec.BackupFormatException::class.java) {
            BackupCodec.parse(tampered)
        }
        assertTrue(error.message!!.contains("integrity"))
    }

    @Test fun truncatedFileFailsCountCheck() {
        val text = BackupCodec.serialize(sampleTransactions(), exportedAtMillis = 1L)
        // Drop the last transaction row (trimEnd first: lines() on the raw
        // text would yield a trailing "" for the final newline, and dropping
        // that would leave all rows intact).
        val truncated = text.trimEnd('\n').lines().dropLast(1).joinToString("\n")
        assertThrows(BackupCodec.BackupFormatException::class.java) {
            BackupCodec.parse(truncated)
        }
    }

    @Test fun wrongFileIsRejected() {
        assertThrows(BackupCodec.BackupFormatException::class.java) {
            BackupCodec.parse("just some random text\nwith lines")
        }
    }

    @Test fun unsupportedVersionIsRejected() {
        val text = BackupCodec.serialize(sampleTransactions(), exportedAtMillis = 1L)
            .replace("version=1", "version=99")
        val error = assertThrows(BackupCodec.BackupFormatException::class.java) {
            BackupCodec.parse(text)
        }
        assertTrue(error.message!!.contains("version"))
    }

    @Test fun invalidRowDataIsRejected() {
        // Negative amount violates the entity rules; build the row by hand but
        // keep the declared count and checksum consistent so only row
        // validation can catch it.
        val good = BackupCodec.serialize(sampleTransactions(), exportedAtMillis = 1L)
        val bodyRows = good.trimEnd('\n').split("\n").drop(6)
        val badRow = "9|EXPENSE|-500|CAD|Groceries||Other|20301||1|1"
        val newBody = (bodyRows + badRow).joinToString("\n")
        // Recompute the checksum the same way the codec does, via a fresh
        // serialize of a valid twin then swapping the row is not possible —
        // instead verify parse rejects on field validation path using a
        // count/checksum-consistent handcrafted file:
        val crafted = craftFile(newBody, count = 4)
        assertThrows(BackupCodec.BackupFormatException::class.java) {
            BackupCodec.parse(crafted)
        }
    }

    private fun craftFile(dataSection: String, count: Int): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(dataSection.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return listOf(
            BackupCodec.MAGIC, "version=1", "exportedAtMillis=1",
            "count=$count", "checksum=$hex", "", dataSection
        ).joinToString("\n") + "\n"
    }
}
