package com.simplehrm.local.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.simplehrm.local.cloud.ApiResult
import com.simplehrm.local.cloud.CloudApi
import com.simplehrm.local.cloud.CloudDocument
import com.simplehrm.local.cloud.CloudStaff
import com.simplehrm.local.cloud.CloudVehicle
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun StaffFormDialog(
    existing: CloudStaff?, currency: String, token: String,
    onDismiss: () -> Unit, onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var fullName by remember { mutableStateOf(existing?.fullName ?: "") }
    var designation by remember { mutableStateOf(existing?.designation ?: "Staff") }
    var empCode by remember { mutableStateOf(existing?.employeeCode ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var joiningDate by remember { mutableStateOf(existing?.joiningDate ?: HrmFmt.todayIso()) }
    var salary by remember { mutableStateOf(HrmFmt.minorToInput(existing?.monthlySalaryMinor ?: 0L)) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var archived by remember { mutableStateOf(existing?.isArchived ?: false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (existing == null) "Add Staff" else "Edit Staff") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(fullName, { fullName = it }, label = { Text("Full Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(designation, { designation = it }, label = { Text("Designation") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(empCode, { empCode = it }, label = { Text("Employee Code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = it }, label = { Text("Phone") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(joiningDate, { joiningDate = it }, label = { Text("Joining Date (YYYY-MM-DD) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(salary, { salary = it }, label = { Text("Monthly Salary ($currency)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                if (existing != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Archived")
                        Switch(archived, { archived = it })
                    }
                }
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                val minor = HrmFmt.parseMinor(salary)
                if (fullName.isBlank()) { err = "Full name is required."; return@Button }
                if (!HrmFmt.isIsoDate(joiningDate)) { err = "Joining date must be YYYY-MM-DD."; return@Button }
                if (minor == null) { err = "Enter a valid salary amount."; return@Button }
                busy = true; err = null
                scope.launch {
                    val body = JSONObject()
                        .put("fullName", fullName.trim())
                        .put("designation", designation.trim().ifBlank { "Staff" })
                        .put("employeeCode", empCode.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                        .put("phone", phone.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                        .put("joiningDate", joiningDate.trim())
                        .put("monthlySalaryMinor", minor)
                        .put("isArchived", archived)
                        .put("notes", notes.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                    when (val r = CloudApi.saveStaff(token, existing?.id, body)) {
                        is ApiResult.Ok -> onSaved()
                        is ApiResult.Err -> err = r.message
                    }
                    busy = false
                }
            }) { Text(if (busy) "Saving..." else "Save") }
        }
    )
}

@Composable
fun StaffLoginDialog(
    staff: CloudStaff, companyCode: String, token: String,
    onDismiss: () -> Unit, onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var loginId by remember { mutableStateOf(staff.loginIdentifier ?: staff.employeeCode ?: staff.phone ?: "") }
    var pin by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(if (staff.loginIdentifier != null) staff.loginActive else true) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Staff Login: ${staff.fullName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Company Code: $companyCode", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(loginId, { loginId = it }, label = { Text("Login ID (Code/Phone/User) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    pin, { pin = it },
                    label = { Text(if (staff.loginIdentifier == null) "PIN / Password (min 4) *" else "New PIN (leave blank to keep)") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Login Active")
                    Switch(active, { active = it })
                }
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                if (loginId.trim().length < 3) { err = "Login ID must be at least 3 chars."; return@Button }
                if (staff.loginIdentifier == null && pin.length < 4) { err = "Set a PIN (min 4 chars)."; return@Button }
                if (pin.isNotEmpty() && pin.length < 4) { err = "PIN must be at least 4 chars."; return@Button }
                busy = true; err = null
                scope.launch {
                    when (val r = CloudApi.setStaffLogin(token, staff.id, loginId, pin.ifBlank { null }, active)) {
                        is ApiResult.Ok -> onSaved()
                        is ApiResult.Err -> err = r.message
                    }
                    busy = false
                }
            }) { Text(if (busy) "Saving..." else "Save Login") }
        }
    )
}

@Composable
fun VehicleFormDialog(
    existing: CloudVehicle?, staffList: List<CloudStaff>, token: String,
    onDismiss: () -> Unit, onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val activeStaff = remember(staffList) { staffList.filter { !it.isArchived } }
    var name by remember { mutableStateOf(existing?.vehicleName ?: "") }
    var plate by remember { mutableStateOf(existing?.plateNumber ?: "") }
    var year by remember { mutableStateOf(existing?.modelYear?.toString() ?: "") }
    var assignedId by remember { mutableStateOf<Long?>(existing?.assignedStaffId) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var archived by remember { mutableStateOf(existing?.isArchived ?: false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (existing == null) "Add Vehicle" else "Edit Vehicle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Vehicle Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(plate, { plate = it }, label = { Text("Plate Number *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("Model Year") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Text("Assign to Staff", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillOption("None", assignedId == null) { assignedId = null }
                    activeStaff.forEach { s -> PillOption(s.fullName, assignedId == s.id) { assignedId = s.id } }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                if (existing != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Archived")
                        Switch(archived, { archived = it })
                    }
                }
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                if (name.isBlank() || plate.isBlank()) { err = "Vehicle name and plate are required."; return@Button }
                busy = true; err = null
                scope.launch {
                    val body = JSONObject()
                        .put("vehicleName", name.trim())
                        .put("plateNumber", plate.trim())
                        .put("modelYear", year.toIntOrNull() ?: JSONObject.NULL)
                        .put("assignedStaffId", assignedId ?: JSONObject.NULL)
                        .put("isArchived", archived)
                        .put("notes", notes.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                    when (val r = CloudApi.saveVehicle(token, existing?.id, body)) {
                        is ApiResult.Ok -> onSaved()
                        is ApiResult.Err -> err = r.message
                    }
                    busy = false
                }
            }) { Text(if (busy) "Saving..." else "Save") }
        }
    )
}

@Composable
fun DocumentFormDialog(
    existing: CloudDocument?, staffList: List<CloudStaff>, vehicleList: List<CloudVehicle>, token: String,
    onDismiss: () -> Unit, onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val activeStaff = remember(staffList) { staffList.filter { !it.isArchived } }
    val activeVehicles = remember(vehicleList) { vehicleList.filter { !it.isArchived } }
    var ownerType by remember { mutableStateOf(existing?.ownerType ?: "STAFF") }
    var ownerId by remember { mutableStateOf(existing?.ownerId ?: activeStaff.firstOrNull()?.id ?: 0L) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var docNo by remember { mutableStateOf(existing?.documentNumber ?: "") }
    var issueDate by remember { mutableStateOf(existing?.issueDate ?: "") }
    var expiryDate by remember { mutableStateOf(existing?.expiryDate ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (existing == null) "Add Document" else "Edit Document") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("STAFF", "VEHICLE", "COMPANY").forEach { t ->
                        PillOption(t, ownerType == t) {
                            ownerType = t
                            ownerId = when (t) {
                                "STAFF" -> activeStaff.firstOrNull()?.id ?: 0L
                                "VEHICLE" -> activeVehicles.firstOrNull()?.id ?: 0L
                                else -> 0L
                            }
                        }
                    }
                }
                if (ownerType == "STAFF") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        activeStaff.forEach { s -> PillOption(s.fullName, ownerId == s.id) { ownerId = s.id } }
                    }
                } else if (ownerType == "VEHICLE") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        activeVehicles.forEach { v -> PillOption("${v.vehicleName} (${v.plateNumber})", ownerId == v.id) { ownerId = v.id } }
                    }
                }
                OutlinedTextField(title, { title = it }, label = { Text("Title (Iqama/Passport/Istimara) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(docNo, { docNo = it }, label = { Text("Document Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(issueDate, { issueDate = it }, label = { Text("Issue Date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(expiryDate, { expiryDate = it }, label = { Text("Expiry Date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                if (existing != null) {
                    TextButton(enabled = !busy, onClick = {
                        busy = true; err = null
                        scope.launch {
                            when (val r = CloudApi.deleteDocument(token, existing.id)) {
                                is ApiResult.Ok -> onSaved()
                                is ApiResult.Err -> err = r.message
                            }
                            busy = false
                        }
                    }) { Text("Delete Document", color = MaterialTheme.colorScheme.error) }
                }
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                if (title.isBlank()) { err = "Document title is required."; return@Button }
                if (ownerType != "COMPANY" && ownerId <= 0L) { err = "Add a $ownerType record first."; return@Button }
                if (issueDate.isNotBlank() && !HrmFmt.isIsoDate(issueDate)) { err = "Issue date must be YYYY-MM-DD."; return@Button }
                if (expiryDate.isNotBlank() && !HrmFmt.isIsoDate(expiryDate)) { err = "Expiry date must be YYYY-MM-DD."; return@Button }
                busy = true; err = null
                scope.launch {
                    val body = JSONObject()
                        .put("ownerType", ownerType)
                        .put("ownerId", if (ownerType == "COMPANY") 0L else ownerId)
                        .put("title", title.trim())
                        .put("documentNumber", docNo.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                        .put("issueDate", issueDate.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                        .put("expiryDate", expiryDate.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                        .put("notes", notes.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                    when (val r = CloudApi.saveDocument(token, existing?.id, body)) {
                        is ApiResult.Ok -> onSaved()
                        is ApiResult.Err -> err = r.message
                    }
                    busy = false
                }
            }) { Text(if (busy) "Saving..." else "Save") }
        }
    )
}
