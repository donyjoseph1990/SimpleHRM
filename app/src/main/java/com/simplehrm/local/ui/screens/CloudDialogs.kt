package com.simplehrm.local.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.simplehrm.local.cloud.ApiResult
import com.simplehrm.local.cloud.CloudAdvance
import com.simplehrm.local.cloud.CloudApi
import com.simplehrm.local.cloud.CloudCompany
import com.simplehrm.local.cloud.CloudLeaveRequest
import com.simplehrm.local.cloud.CloudOvertime
import com.simplehrm.local.cloud.CloudStaff
import com.simplehrm.local.cloud.CloudVacation
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class QuickEntryType { VACATION, ADVANCE, OVERTIME }

@Composable
fun QuickEntryDialog(
    type: QuickEntryType, staff: CloudStaff, currency: String, token: String,
    onDismiss: () -> Unit, onSaved: (CloudVacation?, CloudAdvance?, CloudOvertime?) -> Unit
) {
    val scope = rememberCoroutineScope()
    var date by remember { mutableStateOf(HrmFmt.todayIso()) }
    var rejoin by remember { mutableStateOf("") }
    var valueText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val title = when (type) {
        QuickEntryType.VACATION -> "Add Vacation: ${staff.fullName}"
        QuickEntryType.ADVANCE -> "Add Advance: ${staff.fullName}"
        QuickEntryType.OVERTIME -> "Add Overtime: ${staff.fullName}"
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField(if (type == QuickEntryType.VACATION) "Start Date *" else "Date *", date, { date = it }, Modifier.fillMaxWidth())
                if (type == QuickEntryType.VACATION) {
                    DatePickerField("Rejoin Date", rejoin, { rejoin = it }, Modifier.fillMaxWidth(), allowClear = true)
                } else {
                    OutlinedTextField(
                        valueText, { valueText = it },
                        label = { Text(if (type == QuickEntryType.ADVANCE) "Amount ($currency) *" else "Overtime Minutes *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = if (type == QuickEntryType.ADVANCE) KeyboardType.Decimal else KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                if (!HrmFmt.isIsoDate(date)) { err = "Select a valid date."; return@Button }
                val noteVal: Any = notes.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL
                val body = JSONObject().put("staffId", staff.id).put("notes", noteVal)
                when (type) {
                    QuickEntryType.VACATION -> body.put("startDate", date.trim()).put("rejoinDate", rejoin.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                    QuickEntryType.ADVANCE -> {
                        val minor = HrmFmt.parseMinor(valueText)
                        if (minor == null || minor <= 0L) { err = "Enter a valid amount > 0."; return@Button }
                        body.put("date", date.trim()).put("amountMinor", minor)
                    }
                    QuickEntryType.OVERTIME -> {
                        val mins = valueText.trim().toIntOrNull()
                        if (mins == null || mins <= 0) { err = "Enter minutes > 0."; return@Button }
                        body.put("date", date.trim()).put("otMinutes", mins)
                    }
                }
                busy = true; err = null
                scope.launch {
                    when (type) {
                        QuickEntryType.VACATION -> when (val r = CloudApi.addVacation(token, body)) {
                            is ApiResult.Ok -> onSaved(r.data, null, null); is ApiResult.Err -> err = r.message
                        }
                        QuickEntryType.ADVANCE -> when (val r = CloudApi.addAdvance(token, body)) {
                            is ApiResult.Ok -> onSaved(null, r.data, null); is ApiResult.Err -> err = r.message
                        }
                        QuickEntryType.OVERTIME -> when (val r = CloudApi.addOvertime(token, body)) {
                            is ApiResult.Ok -> onSaved(null, null, r.data); is ApiResult.Err -> err = r.message
                        }
                    }
                    busy = false
                }
            }) { Text(if (busy) "Saving..." else "Save") }
        }
    )
}

@Composable
fun LeaveRequestDialog(token: String, onDismiss: () -> Unit, onSaved: (CloudLeaveRequest) -> Unit) {
    val scope = rememberCoroutineScope()
    var start by remember { mutableStateOf(HrmFmt.todayIso()) }
    var rejoin by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Request Leave") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerField("Start Date *", start, { start = it }, Modifier.fillMaxWidth())
                DatePickerField("Expected Rejoin", rejoin, { rejoin = it }, Modifier.fillMaxWidth(), allowClear = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("Reason / Notes") }, modifier = Modifier.fillMaxWidth())
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                if (!HrmFmt.isIsoDate(start)) { err = "Select a valid start date."; return@Button }
                busy = true; err = null
                scope.launch {
                    when (val r = CloudApi.submitLeave(token, start, rejoin.ifBlank { null }, notes.ifBlank { null })) {
                        is ApiResult.Ok -> onSaved(r.data); is ApiResult.Err -> err = r.message
                    }
                    busy = false
                }
            }) { Text(if (busy) "Sending..." else "Submit") }
        }
    )
}

@Composable
fun LeaveDecisionDialog(
    req: CloudLeaveRequest, staffName: String, token: String,
    onDismiss: () -> Unit, onSaved: (CloudLeaveRequest) -> Unit
) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("APPROVED") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Leave Decision") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$staffName:${req.startDate}${req.rejoinDate?.let { " → $it" } ?: ""}", style = MaterialTheme.typography.bodyMedium)
                if (!req.notes.isNullOrBlank()) Text("Reason: ${req.notes}", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillOption("Approve", status == "APPROVED") { status = "APPROVED" }
                    PillOption("Reject", status == "REJECTED") { status = "REJECTED" }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Admin Note (optional)") }, modifier = Modifier.fillMaxWidth())
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                busy = true; err = null
                scope.launch {
                    when (val r = CloudApi.decideLeave(token, req.id, status, note.ifBlank { null })) {
                        is ApiResult.Ok -> onSaved(r.data); is ApiResult.Err -> err = r.message
                    }
                    busy = false
                }
            }) { Text(if (busy) "Saving..." else "Confirm") }
        }
    )
}

@Composable
fun ChangePinDialog(token: String, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var cur by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Change PIN / Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PasswordTextField(cur, { cur = it }, "Current PIN / Password *", Modifier.fillMaxWidth())
                PasswordTextField(next, { next = it }, "New PIN / Password (min 4) *", Modifier.fillMaxWidth())
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                if (cur.isBlank() || next.length < 4) { err = "New PIN must be at least 4 chars."; return@Button }
                busy = true; err = null
                scope.launch {
                    when (val r = CloudApi.changePin(token, cur, next)) {
                        is ApiResult.Ok -> onSaved(); is ApiResult.Err -> err = r.message
                    }
                    busy = false
                }
            }) { Text(if (busy) "Saving..." else "Update") }
        }
    )
}

@Composable
fun CloudCompanySettingsDialog(
    company: CloudCompany, token: String,
    onDismiss: () -> Unit, onSaved: (CloudCompany) -> Unit, onDeleted: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(company.companyName) }
    var currency by remember { mutableStateOf(company.currencyCode) }
    var offDay by remember { mutableStateOf(company.weeklyOffDay) }
    var basis by remember { mutableStateOf(company.dailyWageBasis) }
    var otEnabled by remember { mutableStateOf(company.otEnabled) }
    var otMode by remember { mutableStateOf(company.otMode) }
    var stdHours by remember { mutableStateOf(company.standardDailyHours) }
    var otMult by remember { mutableStateOf(company.otMultiplier) }
    var fixedRate by remember { mutableStateOf(HrmFmt.minorToInput(company.fixedOtHourlyMinor)) }
    var notifHour by remember { mutableStateOf(company.notificationHour.coerceIn(0, 23)) }
    var notifMin by remember { mutableStateOf(company.notificationMinute.coerceIn(0, 59)) }
    var alertInfo by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val timeLabel = remember(notifHour, notifMin) { String.format(java.util.Locale.US, "%02d:%02d", notifHour, notifMin) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Company Settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Company Code: ${company.companyCode}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(name, { name = it }, label = { Text("Company Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Currency", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("SAR", "AED", "INR", "USD", "QAR", "KWD", "BHD", "OMR").forEach { c -> PillOption(c, currency == c) { currency = c } }
                }
                Text("Weekly Off Day", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("FRIDAY", "SATURDAY", "SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY").forEach { d -> PillOption(d.take(3), offDay == d) { offDay = d } }
                }
                Text("Daily Wage Basis", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ACTUAL_MONTH_DAYS", "FIXED_30_DAYS", "WORKING_DAYS_ONLY").forEach { b -> PillOption(b.replace('_', ' '), basis == b) { basis = b } }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Overtime Enabled"); Switch(otEnabled, { otEnabled = it })
                }
                if (otEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("MULTIPLIER", "FIXED_HOURLY_RATE").forEach { m -> PillOption(if (m == "MULTIPLIER") "Multiplier" else "Fixed Rate", otMode == m) { otMode = m } }
                    }
                    OutlinedTextField(stdHours, { stdHours = it }, label = { Text("Standard Daily Hours") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    if (otMode == "MULTIPLIER") OutlinedTextField(otMult, { otMult = it }, label = { Text("OT Multiplier (e.g. 1.5)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    else OutlinedTextField(fixedRate, { fixedRate = it }, label = { Text("Fixed Hourly Rate ($currency)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Expiry Alert Time: $timeLabel", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        android.app.TimePickerDialog(context, { _, h, m -> notifHour = h; notifMin = m }, notifHour, notifMin, true).show()
                    }) { Text("Change") }
                }
                TextButton(enabled = !busy, onClick = {
                    scope.launch {
                        alertInfo = com.simplehrm.local.cloud.CloudExpiryNotifier.checkAndNotify(
                            context, force = true, sendSampleIfEmpty = true
                        )
                    }
                }) { Text("Send Test Expiry Alert Now") }
                if (alertInfo != null) Text(alertInfo!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                if (!confirmDelete) {
                    TextButton(enabled = !busy, onClick = { confirmDelete = true }) { Text("Delete Company Account", color = MaterialTheme.colorScheme.error) }
                } else {
                    Text("Deletes all company records permanently.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Button(
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            busy = true; err = null
                            scope.launch {
                                when (val r = CloudApi.deleteAccount(token)) {
                                    is ApiResult.Ok -> onDeleted(); is ApiResult.Err -> err = r.message
                                }
                                busy = false
                            }
                        }
                    ) { Text("Confirm Delete") }
                }
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Close") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                val rateMinor = HrmFmt.parseMinor(fixedRate) ?: 0L
                if (name.isBlank()) { err = "Company name required."; return@Button }
                busy = true; err = null
                scope.launch {
                    val body = JSONObject()
                        .put("companyName", name.trim()).put("currencyCode", currency)
                        .put("weeklyOffDay", offDay).put("dailyWageBasis", basis)
                        .put("otEnabled", otEnabled).put("otMode", otMode)
                        .put("standardDailyHours", stdHours.trim().ifBlank { "8" })
                        .put("otMultiplier", otMult.trim().ifBlank { "1.5" })
                        .put("fixedOtHourlyMinor", rateMinor)
                        .put("notificationHour", notifHour)
                        .put("notificationMinute", notifMin)
                    when (val r = CloudApi.updateCompany(token, body)) {
                        is ApiResult.Ok -> onSaved(r.data); is ApiResult.Err -> err = r.message
                    }
                    busy = false
                }
            }) { Text(if (busy) "Saving..." else "Save") }
        }
    )
}
