package com.simplehrm.local.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.simplehrm.local.cloud.CloudDocument
import com.simplehrm.local.cloud.CloudLeaveRequest
import com.simplehrm.local.cloud.CloudStaff
import com.simplehrm.local.cloud.CloudSyncData
import com.simplehrm.local.cloud.CloudVehicle

private fun staffNameById(data: CloudSyncData, id: Long?): String =
    id?.let { sid -> data.staff.firstOrNull { it.id == sid }?.fullName } ?: "Unassigned"

private fun docOwnerText(doc: CloudDocument, data: CloudSyncData): String = when (doc.ownerType) {
    "STAFF" -> data.staff.firstOrNull { it.id == doc.ownerId }?.fullName ?: "Team #${doc.ownerId}"
    "VEHICLE" -> data.vehicles.firstOrNull { it.id == doc.ownerId }?.let { "${it.vehicleName} (${it.plateNumber})" } ?: "Vehicle #${doc.ownerId}"
    else -> "Company"
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier, alert: Boolean = false) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (alert) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StatusBadge(text: String, alert: Boolean = false, warn: Boolean = false) {
    val bg = when {
        alert -> MaterialTheme.colorScheme.errorContainer
        warn -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val fg = when {
        alert -> MaterialTheme.colorScheme.onErrorContainer
        warn -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(shape = RoundedCornerShape(10.dp), color = bg) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ExpiryBadge(expiryDate: String?) {
    val days = HrmFmt.daysLeft(expiryDate) ?: return
    when {
        days < 0 -> StatusBadge("Expired ${-days}d ago", alert = true)
        days <= 30 -> StatusBadge("${days}d left", warn = true)
        else -> StatusBadge("${days}d left")
    }
}

@Composable
fun AdminHomeTab(
    data: CloudSyncData,
    onMessage: (String) -> Unit,
    onAddStaff: () -> Unit,
    onAddVehicle: () -> Unit,
    onAddDoc: () -> Unit,
    onDecideLeave: (CloudLeaveRequest) -> Unit,
    onOpenPayroll: () -> Unit = {}
) {
    val clipboard = LocalClipboardManager.current
    val activeStaff = data.staff.count { !it.isArchived }
    val activeVehicles = data.vehicles.count { !it.isArchived }
    val expiringCount = data.documents.count { val d = HrmFmt.daysLeft(it.expiryDate); d != null && d <= 30 }
    val pendingLeaves = data.leaveRequests.filter { it.status == "PENDING" }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Company Code (share with team)", style = MaterialTheme.typography.labelSmall)
                        Text(data.company.companyCode, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(data.company.companyCode))
                        onMessage("Copied ${data.company.companyCode}")
                    }) { Text("Copy") }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Active Team", activeStaff.toString(), Modifier.weight(1f))
                StatTile("Vehicles", activeVehicles.toString(), Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Documents", data.documents.size.toString(), Modifier.weight(1f), alert = expiringCount > 0)
                StatTile("Pending Leaves", pendingLeaves.size.toString(), Modifier.weight(1f), alert = pendingLeaves.isNotEmpty())
            }
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAddStaff) { Text("+ Team") }
                OutlinedButton(onClick = onAddVehicle) { Text("+ Vehicle") }
                OutlinedButton(onClick = onAddDoc) { Text("+ Document") }
                OutlinedButton(onClick = onOpenPayroll) { Text("Payroll Sheet") }
            }
        }
        if (pendingLeaves.isNotEmpty()) {
            item { Text("Pending Leave Requests", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(pendingLeaves, key = { it.id }) { req ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(staffNameById(data, req.staffId), fontWeight = FontWeight.SemiBold)
                            Text("${req.startDate}${req.rejoinDate?.let { " → $it" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                            if (!req.notes.isNullOrBlank()) Text(req.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                        TextButton(onClick = { onDecideLeave(req) }) { Text("Review") }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminStaffTab(
    data: CloudSyncData,
    onEditStaff: (CloudStaff) -> Unit,
    onStaffLogin: (CloudStaff) -> Unit,
    onQuickEntry: (QuickEntryType, CloudStaff) -> Unit
) {
    var showArchived by remember { mutableStateOf(false) }
    val list = remember(data.staff, showArchived) { data.staff.filter { it.isArchived == showArchived } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillOption("Active", !showArchived) { showArchived = false }
                PillOption("Archived", showArchived) { showArchived = true }
            }
        }
        if (list.isEmpty()) item { Text("No team members yet. Tap + to add.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it.id }) { s ->
            Card(Modifier.fillMaxWidth().clickable { onEditStaff(s) }) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(s.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (s.loginIdentifier != null) StatusBadge(if (s.loginActive) "Login ON" else "Login OFF", warn = !s.loginActive)
                    }
                    Text("${s.designation}${s.employeeCode?.let { " • $it" } ?: ""}${s.phone?.let { " • $it" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                    Text("Salary: ${HrmFmt.formatMinor(s.monthlySalaryMinor, data.company.currencyCode)} • Joined ${s.joiningDate}", style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { onEditStaff(s) }) { Text("Edit") }
                        TextButton(onClick = { onStaffLogin(s) }) { Text("Login/PIN") }
                        TextButton(onClick = { onQuickEntry(QuickEntryType.VACATION, s) }) { Text("+Vac") }
                        TextButton(onClick = { onQuickEntry(QuickEntryType.ADVANCE, s) }) { Text("+Adv") }
                        TextButton(onClick = { onQuickEntry(QuickEntryType.OVERTIME, s) }) { Text("+OT") }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminVehiclesTab(data: CloudSyncData, onEditVehicle: (CloudVehicle) -> Unit) {
    var showArchived by remember { mutableStateOf(false) }
    val list = remember(data.vehicles, showArchived) { data.vehicles.filter { it.isArchived == showArchived } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillOption("Active", !showArchived) { showArchived = false }
                PillOption("Archived", showArchived) { showArchived = true }
            }
        }
        if (list.isEmpty()) item { Text("No vehicles yet. Tap + to add.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it.id }) { v ->
            Card(Modifier.fillMaxWidth().clickable { onEditVehicle(v) }) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${v.vehicleName} (${v.plateNumber})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Model: ${v.modelYear?.toString() ?: "-"} • Driver: ${staffNameById(data, v.assignedStaffId)}", style = MaterialTheme.typography.bodySmall)
                    if (!v.notes.isNullOrBlank()) Text(v.notes, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun AdminDocsTab(data: CloudSyncData, onEditDoc: (CloudDocument) -> Unit) {
    var filter by remember { mutableStateOf(0) } // 0=All, 1=<=30d, 2=Expired
    val list = remember(data.documents, filter) {
        data.documents.filter {
            val d = HrmFmt.daysLeft(it.expiryDate)
            when (filter) { 1 -> d != null && d <= 30; 2 -> d != null && d < 0; else -> true }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillOption("All", filter == 0) { filter = 0 }
                PillOption("<=30d", filter == 1) { filter = 1 }
                PillOption("Expired", filter == 2) { filter = 2 }
            }
        }
        if (list.isEmpty()) item { Text("No matching documents.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it.id }) { doc ->
            Card(Modifier.fillMaxWidth().clickable { onEditDoc(doc) }) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(doc.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        ExpiryBadge(doc.expiryDate)
                    }
                    Text("${if (doc.ownerType == "STAFF") "TEAM" else doc.ownerType}: ${docOwnerText(doc, data)}${doc.documentNumber?.let { " • #$it" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                    Text("Issue: ${doc.issueDate ?: "-"} • Expiry: ${doc.expiryDate ?: "-"}", style = MaterialTheme.typography.bodySmall)
                    PdfAttachRow(doc, data.user.token)
                }
            }
        }
    }
}

@Composable
fun AdminRecordsTab(
    data: CloudSyncData,
    onDecideLeave: (CloudLeaveRequest) -> Unit,
    onQuickEntry: (QuickEntryType, CloudStaff) -> Unit
) {
    var mode by remember { mutableStateOf(0) } // 0=Leaves,1=Vac,2=Adv,3=OT
    val activeStaff = remember(data.staff) { data.staff.filter { !it.isArchived } }
    var targetId by remember(activeStaff) { mutableStateOf(activeStaff.firstOrNull()?.id) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillOption("Leaves", mode == 0) { mode = 0 }
                PillOption("Vacations", mode == 1) { mode = 1 }
                PillOption("Advances", mode == 2) { mode = 2 }
                PillOption("Overtime", mode == 3) { mode = 3 }
            }
        }
        if (mode in 1..3 && activeStaff.isNotEmpty()) {
            item {
                val chosen = activeStaff.firstOrNull { it.id == targetId } ?: activeStaff.first()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        activeStaff.forEach { s -> PillOption(s.fullName, s.id == chosen.id) { targetId = s.id } }
                    }
                    Button(onClick = {
                        val t = when (mode) { 1 -> QuickEntryType.VACATION; 2 -> QuickEntryType.ADVANCE; else -> QuickEntryType.OVERTIME }
                        onQuickEntry(t, chosen)
                    }) { Text(when (mode) { 1 -> "+ Add Vacation"; 2 -> "+ Add Advance"; else -> "+ Add Overtime" }) }
                }
            }
        }
        when (mode) {
            0 -> {
                if (data.leaveRequests.isEmpty()) item { Text("No leave requests yet.") }
                items(data.leaveRequests, key = { it.id }) { req ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(staffNameById(data, req.staffId), fontWeight = FontWeight.SemiBold)
                                StatusBadge(req.status, alert = req.status == "REJECTED", warn = req.status == "PENDING")
                            }
                            Text("${req.startDate}${req.rejoinDate?.let { " → $it" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                            if (!req.notes.isNullOrBlank()) Text(req.notes, style = MaterialTheme.typography.bodySmall)
                            if (req.status == "PENDING") TextButton(onClick = { onDecideLeave(req) }) { Text("Approve / Reject") }
                        }
                    }
                }
            }
            1 -> {
                if (data.vacations.isEmpty()) item { Text("No vacations recorded.") }
                items(data.vacations, key = { it.id }) { v ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(staffNameById(data, v.staffId), fontWeight = FontWeight.SemiBold)
                            Text("${v.startDate}${v.rejoinDate?.let { " → $it" } ?: " (open)"}", style = MaterialTheme.typography.bodySmall)
                            if (!v.notes.isNullOrBlank()) Text(v.notes, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            2 -> {
                if (data.advances.isEmpty()) item { Text("No advances recorded.") }
                items(data.advances, key = { it.id }) { a ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(staffNameById(data, a.staffId), fontWeight = FontWeight.SemiBold)
                                Text(a.date + (a.notes?.let { " • $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
                            }
                            Text(HrmFmt.formatMinor(a.amountMinor, data.company.currencyCode), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            else -> {
                if (data.overtime.isEmpty()) item { Text("No overtime recorded.") }
                items(data.overtime, key = { it.id }) { o ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(staffNameById(data, o.staffId), fontWeight = FontWeight.SemiBold)
                                Text(o.date + (o.notes?.let { " • $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
                            }
                            Text("${o.otMinutes} min", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StaffHomeTab(data: CloudSyncData, onRequestLeave: () -> Unit) {
    val me = data.staff.firstOrNull()
    val advTotal = data.advances.sumOf { it.amountMinor }
    val otTotal = data.overtime.sumOf { it.otMinutes }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(me?.fullName ?: data.user.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${me?.designation ?: "Team Member"}${me?.employeeCode?.let { " • $it" } ?: ""}", style = MaterialTheme.typography.bodyMedium)
                    if (me != null) {
                        Text("Joined: ${me.joiningDate} • Phone: ${me.phone ?: "-"}", style = MaterialTheme.typography.bodySmall)
                        Text("Salary: ${HrmFmt.formatMinor(me.monthlySalaryMinor, data.company.currencyCode)}", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Advances", HrmFmt.formatMinor(advTotal, data.company.currencyCode), Modifier.weight(1f))
                StatTile("OT Minutes", otTotal.toString(), Modifier.weight(1f))
            }
        }
        item {
            Button(onClick = onRequestLeave, modifier = Modifier.fillMaxWidth()) { Text("Request Leave") }
        }
        if (data.vehicles.isNotEmpty()) {
            item { Text("Assigned Vehicles", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(data.vehicles, key = { it.id }) { v ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${v.vehicleName} (${v.plateNumber})", fontWeight = FontWeight.SemiBold)
                        Text("Model: ${v.modelYear?.toString() ?: "-"}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun StaffDocsTab(data: CloudSyncData) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (data.documents.isEmpty()) item { Text("No documents assigned yet.") }
        items(data.documents, key = { it.id }) { doc ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(doc.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        ExpiryBadge(doc.expiryDate)
                    }
                    Text("${if (doc.ownerType == "STAFF") "TEAM" else doc.ownerType}: ${docOwnerText(doc, data)}${doc.documentNumber?.let { " • #$it" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                    Text("Expiry: ${doc.expiryDate ?: "-"}", style = MaterialTheme.typography.bodySmall)
                    PdfAttachRow(doc, data.user.token)
                }
            }
        }
    }
}

@Composable
fun StaffLeaveTab(data: CloudSyncData, onRequestLeave: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Button(onClick = onRequestLeave, modifier = Modifier.fillMaxWidth()) { Text("+ Submit Leave Request") } }
        item { Text("My Leave Requests", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        if (data.leaveRequests.isEmpty()) item { Text("No leave requests yet.") }
        items(data.leaveRequests, key = { it.id }) { req ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${req.startDate}${req.rejoinDate?.let { " → $it" } ?: ""}", fontWeight = FontWeight.SemiBold)
                        StatusBadge(req.status, alert = req.status == "REJECTED", warn = req.status == "PENDING")
                    }
                    if (!req.notes.isNullOrBlank()) Text(req.notes, style = MaterialTheme.typography.bodySmall)
                    if (!req.adminNote.isNullOrBlank()) Text("Admin: ${req.adminNote}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (data.vacations.isNotEmpty()) {
            item { Spacer(Modifier.height(6.dp)); Text("Approved Vacations", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(data.vacations, key = { it.id }) { v ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${v.startDate}${v.rejoinDate?.let { " → $it" } ?: ""}", fontWeight = FontWeight.SemiBold)
                        if (!v.notes.isNullOrBlank()) Text(v.notes, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun StaffPayTab(data: CloudSyncData) {
    val advTotal = data.advances.sumOf { it.amountMinor }
    val otTotal = data.overtime.sumOf { it.otMinutes }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { StaffPayrollSummaryCard(data) }
        item { Text("Advances (${HrmFmt.formatMinor(advTotal, data.company.currencyCode)})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        if (data.advances.isEmpty()) item { Text("No advances recorded.") }
        items(data.advances, key = { it.id }) { a ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(a.date + (a.notes?.let { " • $it" } ?: ""))
                    Text(HrmFmt.formatMinor(a.amountMinor, data.company.currencyCode), fontWeight = FontWeight.Bold)
                }
            }
        }
        item { Spacer(Modifier.height(6.dp)); Text("Overtime ($otTotal min)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        if (data.overtime.isEmpty()) item { Text("No overtime recorded.") }
        items(data.overtime, key = { it.id }) { o ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(o.date + (o.notes?.let { " • $it" } ?: ""))
                    Text("${o.otMinutes} min", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
