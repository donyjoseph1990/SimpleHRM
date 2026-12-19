package com.simplehrm.local.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.simplehrm.local.cloud.CloudPayroll
import com.simplehrm.local.cloud.CloudSyncData
import java.io.File
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayrollScreen(data: CloudSyncData, onBack: () -> Unit, onMessage: (String) -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var month by remember { mutableStateOf(YearMonth.now()) }
    var includeArchived by remember { mutableStateOf(false) }
    val summary = remember(data, month, includeArchived) { CloudPayroll.computeMonth(data, month, includeArchived) }
    val cur = summary.currencyCode

    fun shareText(text: String, title: String) {
        try {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(i, title))
        } catch (_: Exception) { onMessage("No share app available.") }
    }

    fun shareCsv() {
        try {
            val dir = File(context.cacheDir, "cloud_docs").apply { mkdirs() }
            val file = File(dir, "payroll_${month}.csv").apply { writeText(CloudPayroll.buildCsv(summary), Charsets.UTF_8) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val i = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(i, "Export Salary Sheet CSV"))
        } catch (_: Exception) { onMessage("Could not export CSV.") }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                title = { Text("Payroll Sheet", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    TextButton(onClick = ::shareCsv) { Text("CSV") }
                    IconButton(onClick = { shareText(CloudPayroll.buildSheetText(summary, data.company.companyName), "Share Salary Sheet") }) {
                        Icon(Icons.Default.Share, contentDescription = "Share")
                    }
                }
            )
        }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    OutlinedButton(onClick = { month = month.minusMonths(1) }) { Text("Prev") }
                    Text(CloudPayroll.monthTitle(month), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = { month = month.plusMonths(1) }) { Text("Next") }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillOption("Active Team", !includeArchived) { includeArchived = false }
                    PillOption("Include Archived", includeArchived) { includeArchived = true }
                }
            }
            item {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Total Net Payroll", style = MaterialTheme.typography.labelMedium)
                        Text(HrmFmt.formatMinor(summary.totalNetMinor, cur), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Basis: ${summary.basisLabel} • ${summary.rows.size} member(s)", style = MaterialTheme.typography.bodySmall)
                        Text("Earned: ${HrmFmt.formatMinor(summary.totalBaseMinor, cur)} | OT: +${HrmFmt.formatMinor(summary.totalOtMinor, cur)} | Adv: -${HrmFmt.formatMinor(summary.totalAdvanceMinor, cur)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (summary.rows.isEmpty()) item { Text("No team members found for this month.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(summary.rows, key = { it.staff.id }) { row ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.staff.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("${row.staff.designation} • Code: ${row.staff.employeeCode ?: "-"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(HrmFmt.formatMinor(row.netPayMinor, cur), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Text("Payable: ${row.payableDays}/${row.basisDays}d (P:${row.presentDays} Off:${row.weeklyOffDays} Vac:${row.vacationDays})", style = MaterialTheme.typography.bodySmall)
                        Text("Earned: ${HrmFmt.formatMinor(row.baseEarnedMinor, cur)} • OT (${row.otMinutes}m): +${HrmFmt.formatMinor(row.otPayMinor, cur)} • Adv: -${HrmFmt.formatMinor(row.advanceMinor, cur)}", style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { shareText(CloudPayroll.buildPayslipText(row, data.company.companyName, cur, month), "Share Payslip") }) {
                                Text("Share Payslip")
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
internal fun StaffPayrollSummaryCard(data: CloudSyncData) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    val summary = remember(data, month) { CloudPayroll.computeMonth(data, month, includeArchived = true) }
    val row = summary.rows.firstOrNull() ?: return
    val cur = data.company.currencyCode
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { month = month.minusMonths(1) }) { Text("Prev") }
                Text(CloudPayroll.monthTitle(month), fontWeight = FontWeight.Bold)
                TextButton(onClick = { month = month.plusMonths(1) }) { Text("Next") }
            }
            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Estimated Net Salary", style = MaterialTheme.typography.labelMedium)
                    Text(HrmFmt.formatMinor(row.netPayMinor, cur), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Payable: ${row.payableDays}/${row.basisDays}d (Vac: ${row.vacationDays}d)", style = MaterialTheme.typography.bodySmall)
                    Text("Earned: ${HrmFmt.formatMinor(row.baseEarnedMinor, cur)} • OT: +${HrmFmt.formatMinor(row.otPayMinor, cur)} • Adv: -${HrmFmt.formatMinor(row.advanceMinor, cur)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
