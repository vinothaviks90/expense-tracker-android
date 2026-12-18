package ca.expensetracker.backup

import ca.expensetracker.data.TransactionEntity
import java.security.MessageDigest

/**
 * Dependency-free backup file codec (pure JVM so it is unit-testable).
 *
 * Format (UTF-8 text):
 * ```
 * EXPENSE_TRACKER_BACKUP
 * version=1
 * exportedAtMillis=<long>
 * count=<int>
 * checksum=<sha-256 hex of the data section>
 * <blank line>
 * <one transaction per line, fields separated by '|', escaped>
 * ```
 * Field order: id, type, amountCents, currencyCode, category, merchant,
 * paymentMethod, dateEpochDay, notes, createdAtMillis, updatedAtMillis.
 * Escaping inside fields: '\' -> "\\", '|' -> "\|", newline -> "\n", CR -> "\r".
 *
 * Parsing is strict: any structural problem, count mismatch, checksum
 * mismatch, or invalid row rejects the whole file, so a corrupt or tampered
 * backup can never partially overwrite the live database.
 */
object BackupCodec {
    const val MAGIC = "EXPENSE_TRACKER_BACKUP"
    const val CURRENT_VERSION = 1

    data class BackupData(
        val exportedAtMillis: Long,
        val transactions: List<TransactionEntity>
    )

    class BackupFormatException(message: String) : IllegalArgumentException(message)

    fun serialize(transactions: List<TransactionEntity>, exportedAtMillis: Long): String {
        val rows = transactions.map { t ->
            listOf(
                t.id.toString(),
                t.type,
                t.amountCents.toString(),
                t.currencyCode,
                escape(t.category),
                escape(t.merchant),
                escape(t.paymentMethod),
                t.dateEpochDay.toString(),
                escape(t.notes),
                t.createdAtMillis.toString(),
                t.updatedAtMillis.toString()
            ).joinToString("|")
        }
        val dataSection = rows.joinToString("\n")
        val checksum = sha256Hex(dataSection)
        val header = listOf(
            MAGIC,
            "version=$CURRENT_VERSION",
            "exportedAtMillis=$exportedAtMillis",
            "count=${transactions.size}",
            "checksum=$checksum",
            ""
        ).joinToString("\n")
        return if (dataSection.isEmpty()) header else header + "\n" + dataSection + "\n"
    }

    fun parse(text: String): BackupData {
        val normalized = text.replace("\r\n", "\n").trimEnd('\n')
        val lines = normalized.split("\n")
        if (lines.isEmpty() || lines[0] != MAGIC) {
            throw BackupFormatException("Not an Expense Tracker backup file")
        }
        val header = mutableMapOf<String, String>()
        var index = 1
        while (index < lines.size && lines[index].isNotBlank()) {
            val eq = lines[index].indexOf('=')
            if (eq <= 0) throw BackupFormatException("Corrupt header line: '${lines[index]}'")
            header[lines[index].substring(0, eq)] = lines[index].substring(eq + 1)
            index++
        }
        // Skip the single blank separator line.
        if (index < lines.size && lines[index].isBlank()) index++
        val version = header["version"]?.toIntOrNull()
            ?: throw BackupFormatException("Missing backup version")
        if (version != CURRENT_VERSION) {
            throw BackupFormatException("Unsupported backup version: $version")
        }
        val exportedAt = header["exportedAtMillis"]?.toLongOrNull()
            ?: throw BackupFormatException("Missing export timestamp")
        val declaredCount = header["count"]?.toIntOrNull()
            ?: throw BackupFormatException("Missing transaction count")
        val declaredChecksum = header["checksum"]
            ?: throw BackupFormatException("Missing integrity checksum")

        val dataLines = lines.drop(index).filter { it.isNotBlank() }
        if (dataLines.size != declaredCount) {
            throw BackupFormatException(
                "Backup is incomplete: header says $declaredCount transactions, file contains ${dataLines.size}"
            )
        }
        val actualChecksum = sha256Hex(dataLines.joinToString("\n"))
        if (!actualChecksum.equals(declaredChecksum, ignoreCase = true)) {
            throw BackupFormatException("Backup failed its integrity check (checksum mismatch) — file may be corrupt or modified")
        }
        val transactions = dataLines.mapIndexed { i, line -> parseRow(line, i + 1) }
        return BackupData(exportedAtMillis = exportedAt, transactions = transactions)
    }

    private fun parseRow(line: String, rowNumber: Int): TransactionEntity {
        val fields = splitEscaped(line)
        if (fields.size != 11) {
            throw BackupFormatException("Row $rowNumber: expected 11 fields, found ${fields.size}")
        }
        fun longAt(pos: Int, name: String): Long = fields[pos].toLongOrNull()
            ?: throw BackupFormatException("Row $rowNumber: invalid $name '${fields[pos]}'")
        return try {
            TransactionEntity(
                id = longAt(0, "id"),
                type = fields[1],
                amountCents = longAt(2, "amount"),
                currencyCode = fields[3],
                category = fields[4],
                merchant = fields[5],
                paymentMethod = fields[6],
                dateEpochDay = longAt(7, "date"),
                notes = fields[8],
                createdAtMillis = longAt(9, "createdAt"),
                updatedAtMillis = longAt(10, "updatedAt")
            )
        } catch (e: IllegalArgumentException) {
            throw BackupFormatException("Row $rowNumber: ${e.message}")
        }
    }

    private fun escape(raw: String): String = buildString {
        for (c in raw) {
            when (c) {
                '\\' -> append("\\\\")
                '|' -> append("\\|")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(c)
            }
        }
    }

    private fun splitEscaped(line: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\\' && i + 1 < line.length -> {
                    when (line[i + 1]) {
                        'n' -> current.append('\n')
                        'r' -> current.append('\r')
                        '|' -> current.append('|')
                        '\\' -> current.append('\\')
                        else -> { current.append(c); current.append(line[i + 1]) }
                    }
                    i += 2
                }
                c == '|' -> { fields.add(current.toString()); current.clear(); i++ }
                else -> { current.append(c); i++ }
            }
        }
        fields.add(current.toString())
        return fields
    }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
