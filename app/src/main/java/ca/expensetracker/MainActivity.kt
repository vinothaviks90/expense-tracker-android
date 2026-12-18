package ca.expensetracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import ca.expensetracker.backup.BackupCodec
import ca.expensetracker.data.ExpenseDatabase
import ca.expensetracker.data.TransactionDao
import ca.expensetracker.data.TransactionEntity
import ca.expensetracker.domain.Money
import ca.expensetracker.export.ExcelExporter
import ca.expensetracker.export.ExportReport
import ca.expensetracker.export.PdfExporter
import ca.expensetracker.export.ReportRanges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    private val database by lazy { ExpenseDatabase.get(this) }
    private val dao by lazy { database.transactionDao() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                ExpenseApp(database = database, dao = dao)
            }
        }
    }
}

private enum class ExportRange(val label: String) {
    ALL("All time"), THIS_MONTH("This month"), LAST_30("Last 30 days"), THIS_YEAR("This year");

    fun bounds(today: LocalDate): Pair<Long, Long> = when (this) {
        ALL -> ReportRanges.all()
        THIS_MONTH -> ReportRanges.currentMonth(today)
        LAST_30 -> ReportRanges.last30Days(today)
        THIS_YEAR -> ReportRanges.currentYear(today)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpenseApp(database: ExpenseDatabase, dao: TransactionDao) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val transactions by dao.observeAll().collectAsState(initial = emptyList())

    // ---- Form state (add + edit share the form) ----
    var editingId by remember { mutableStateOf<Long?>(null) }
    var type by remember { mutableStateOf("EXPENSE") }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var merchant by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("Other") }
    var dateEpochDay by remember { mutableStateOf(LocalDate.now().toEpochDay()) }
    var notes by remember { mutableStateOf("") }
    var amountError by remember { mutableStateOf<String?>(null) }
    var categoryError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    // ---- Filter state ----
    var searchQuery by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("ALL") }
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    var categoryMenuOpen by remember { mutableStateOf(false) }

    // ---- Export / backup state ----
    var exportRange by remember { mutableStateOf(ExportRange.ALL) }
    var rangeMenuOpen by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<ExportReport?>(null) }
    var pendingDelete by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingRestore by remember { mutableStateOf<BackupCodec.BackupData?>(null) }

    fun showMessage(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun resetForm() {
        editingId = null
        type = "EXPENSE"
        amount = ""
        category = ""
        merchant = ""
        paymentMethod = "Other"
        dateEpochDay = LocalDate.now().toEpochDay()
        notes = ""
        amountError = null
        categoryError = null
    }

    fun startEdit(t: TransactionEntity) {
        editingId = t.id
        type = t.type
        amount = BigDecimal.valueOf(t.amountCents, 2).toPlainString()
        category = t.category
        merchant = t.merchant
        paymentMethod = t.paymentMethod
        dateEpochDay = t.dateEpochDay
        notes = t.notes
        amountError = null
        categoryError = null
    }

    // ---- SAF launchers ----
    val excelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        val report = pendingExport
        if (uri != null && report != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    ExcelExporter().write(resolver, uri, report)
                    showMessage("Excel report saved (${report.transactions.size} transactions)")
                } catch (e: Exception) {
                    showMessage("Excel export failed: ${e.message ?: "unknown error"}")
                }
            }
        }
        pendingExport = null
    }
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val report = pendingExport
        if (uri != null && report != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    PdfExporter().write(resolver, uri, report)
                    showMessage("PDF report saved (${report.transactions.size} transactions)")
                } catch (e: Exception) {
                    showMessage("PDF export failed: ${e.message ?: "unknown error"}")
                }
            }
        }
        pendingExport = null
    }
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val all = dao.getAllOnce()
                    val text = BackupCodec.serialize(all, System.currentTimeMillis())
                    resolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        ?: throw IllegalStateException("Could not open destination file")
                    showMessage("Backup saved — ${all.size} transactions")
                } catch (e: Exception) {
                    showMessage("Backup failed: ${e.message ?: "unknown error"}")
                }
            }
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val text = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("Could not read the selected file")
                    val data = BackupCodec.parse(text) // strict validation incl. checksum
                    withContext(Dispatchers.Main) { pendingRestore = data }
                } catch (e: Exception) {
                    showMessage("Restore cancelled: ${e.message ?: "invalid backup file"}")
                }
            }
        }
    }

    fun prepareExport(isExcel: Boolean) {
        scope.launch(Dispatchers.IO) {
            try {
                val (start, end) = exportRange.bounds(LocalDate.now())
                val rows = dao.getRangeOnce(start, end)
                if (rows.isEmpty()) {
                    showMessage("No transactions in '${exportRange.label}' to export")
                    return@launch
                }
                val report = ExportReport(
                    title = "Expense Report — ${exportRange.label}",
                    startEpochDay = rows.minOf { it.dateEpochDay },
                    endEpochDay = rows.maxOf { it.dateEpochDay },
                    transactions = rows
                )
                withContext(Dispatchers.Main) {
                    pendingExport = report
                    val stamp = LocalDate.now().toString()
                    if (isExcel) excelLauncher.launch("expense-report-$stamp.xlsx")
                    else pdfLauncher.launch("expense-report-$stamp.pdf")
                }
            } catch (e: Exception) {
                showMessage("Export failed: ${e.message ?: "unknown error"}")
            }
        }
    }

    val filtered = remember(transactions, searchQuery, typeFilter, categoryFilter) {
        transactions.filter { t ->
            (typeFilter == "ALL" || t.type == typeFilter) &&
                (categoryFilter == null || t.category == categoryFilter) &&
                (searchQuery.isBlank() ||
                    t.category.contains(searchQuery, ignoreCase = true) ||
                    t.merchant.contains(searchQuery, ignoreCase = true) ||
                    t.notes.contains(searchQuery, ignoreCase = true))
        }
    }
    val categories = remember(transactions) { transactions.map { it.category }.distinct().sorted() }
    val income = transactions.filter { it.type == "INCOME" }.sumOf { it.amountCents }
    val expenses = transactions.filter { it.type == "EXPENSE" }.sumOf { it.amountCents }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Expense Tracker") }) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Current balance (CAD)", style = MaterialTheme.typography.titleMedium)
                        Text(Money.formatCents(income - expenses), style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Income\n${Money.formatCents(income)}")
                            Text("Expenses\n${Money.formatCents(expenses)}")
                        }
                    }
                }
            }

            item {
                Text(if (editingId == null) "Add transaction" else "Edit transaction", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == "EXPENSE", onClick = { type = "EXPENSE" }, label = { Text("Expense") })
                    FilterChip(selected = type == "INCOME", onClick = { type = "INCOME" }, label = { Text("Income") })
                }
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it; amountError = null },
                    label = { Text("Amount (CAD)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = amountError != null,
                    supportingText = { amountError?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category, onValueChange = { category = it; categoryError = null },
                    label = { Text("Category") },
                    isError = categoryError != null,
                    supportingText = { categoryError?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = merchant, onValueChange = { merchant = it }, label = { Text("Merchant (optional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = paymentMethod, onValueChange = { paymentMethod = it }, label = { Text("Payment method") }, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Date: ${LocalDate.ofEpochDay(dateEpochDay)}")
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
                        val cents = try {
                            Money.toCents(amount)
                        } catch (e: IllegalArgumentException) {
                            amountError = e.message ?: "Enter a valid amount"
                            return@Button
                        }
                        if (category.isBlank()) {
                            categoryError = "Category is required"
                            return@Button
                        }
                        val now = System.currentTimeMillis()
                        val entity = TransactionEntity(
                            id = editingId ?: 0,
                            type = type,
                            amountCents = cents,
                            category = category.trim(),
                            merchant = merchant.trim(),
                            paymentMethod = paymentMethod.trim().ifBlank { "Other" },
                            dateEpochDay = dateEpochDay,
                            notes = notes.trim(),
                            updatedAtMillis = now
                        )
                        val wasEditing = editingId != null
                        scope.launch(Dispatchers.IO) {
                            try {
                                if (wasEditing) dao.update(entity) else dao.insert(entity)
                                withContext(Dispatchers.Main) { resetForm() }
                                showMessage(if (wasEditing) "Transaction updated" else "Transaction saved")
                            } catch (e: Exception) {
                                showMessage("Could not save: ${e.message ?: "database error"}")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (editingId == null) "Save transaction" else "Update transaction") }
                if (editingId != null) {
                    OutlinedButton(onClick = { resetForm() }, modifier = Modifier.fillMaxWidth()) { Text("Cancel editing") }
                }
            }

            item {
                Text("Export & backup", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { rangeMenuOpen = true }) { Text("Range: ${exportRange.label}") }
                    DropdownMenu(expanded = rangeMenuOpen, onDismissRequest = { rangeMenuOpen = false }) {
                        ExportRange.values().forEach { range ->
                            DropdownMenuItem(
                                text = { Text(range.label) },
                                onClick = { exportRange = range; rangeMenuOpen = false }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { prepareExport(isExcel = true) }) { Text("Export Excel") }
                    Button(onClick = { prepareExport(isExcel = false) }) { Text("Export PDF") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { backupLauncher.launch("expense-tracker-backup-${LocalDate.now()}.etbak") }) { Text("Backup") }
                    OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("*/*")) }) { Text("Restore") }
                }
            }

            item {
                Text("Transactions", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = searchQuery, onValueChange = { searchQuery = it },
                    label = { Text("Search category, merchant, notes") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = typeFilter == "ALL", onClick = { typeFilter = "ALL" }, label = { Text("All") })
                    FilterChip(selected = typeFilter == "INCOME", onClick = { typeFilter = "INCOME" }, label = { Text("Income") })
                    FilterChip(selected = typeFilter == "EXPENSE", onClick = { typeFilter = "EXPENSE" }, label = { Text("Expenses") })
                    OutlinedButton(onClick = { categoryMenuOpen = true }) {
                        Text(categoryFilter ?: "All categories")
                    }
                    DropdownMenu(expanded = categoryMenuOpen, onDismissRequest = { categoryMenuOpen = false }) {
                        DropdownMenuItem(text = { Text("All categories") }, onClick = { categoryFilter = null; categoryMenuOpen = false })
                        categories.forEach { c ->
                            DropdownMenuItem(text = { Text(c) }, onClick = { categoryFilter = c; categoryMenuOpen = false })
                        }
                    }
                }
                Text("${filtered.size} shown", style = MaterialTheme.typography.bodySmall)
            }

            items(filtered, key = { it.id }) { t ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(t.category, style = MaterialTheme.typography.titleMedium)
                                Text("${t.type} • ${LocalDate.ofEpochDay(t.dateEpochDay)}")
                                if (t.merchant.isNotBlank()) Text(t.merchant, style = MaterialTheme.typography.bodySmall)
                                if (t.notes.isNotBlank()) Text(t.notes, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                (if (t.type == "EXPENSE") "−" else "+") + Money.formatCents(t.amountCents),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { startEdit(t) }) { Text("Edit") }
                            TextButton(onClick = { pendingDelete = t }) { Text("Delete") }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = dateEpochDay * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { dateEpochDay = it / 86_400_000L }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = pickerState)
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete transaction?") },
            text = {
                Text(
                    "${target.category} — ${Money.formatCents(target.amountCents)} on " +
                        "${LocalDate.ofEpochDay(target.dateEpochDay)}. You can undo right after deleting."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    scope.launch(Dispatchers.IO) {
                        try {
                            dao.delete(target)
                            val result = snackbar.showSnackbar("Transaction deleted", actionLabel = "Undo")
                            if (result == SnackbarResult.ActionPerformed) {
                                dao.insert(target)
                            }
                        } catch (e: Exception) {
                            showMessage("Delete failed: ${e.message ?: "database error"}")
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }

    pendingRestore?.let { data ->
        val backupDate = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .format(Instant.ofEpochMilli(data.exportedAtMillis).atZone(ZoneId.systemDefault()))
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore backup?") },
            text = {
                Text(
                    "Backup from $backupDate contains ${data.transactions.size} transactions. " +
                        "Restoring REPLACES your current ${transactions.size} transactions. This cannot be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch(Dispatchers.IO) {
                        try {
                            database.withTransaction {
                                dao.deleteAll()
                                dao.insertAll(data.transactions)
                            }
                            withContext(Dispatchers.Main) { resetForm() }
                            showMessage("Restored ${data.transactions.size} transactions")
                        } catch (e: Exception) {
                            showMessage("Restore failed: ${e.message ?: "database error"}")
                        }
                    }
                }) { Text("Replace & restore") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } }
        )
    }
}
