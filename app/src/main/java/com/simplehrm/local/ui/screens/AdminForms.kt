package com.simplehrm.local.ui.screens

import android.app.Activity
import android.content.Intent
import android.provider.ContactsContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.text.input.KeyboardCapitalization
import java.util.Locale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.simplehrm.local.cloud.ApiResult
import com.simplehrm.local.cloud.CloudApi
import com.simplehrm.local.cloud.CloudDocument
import com.simplehrm.local.cloud.CloudStaff
import com.simplehrm.local.cloud.CloudVehicle
import com.simplehrm.local.cloud.SessionStore
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun StaffFormDialog(
    existing: CloudStaff?, existingStaff: List<CloudStaff>, store: SessionStore,
    currency: String, token: String, onDismiss: () -> Unit, onSaved: (CloudStaff) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val defaultDesignations = remember {
        listOf("Technical Head", "Manager", "Sales Executive", "Engineer", "Technician", "Driver", "Supervisor", "Accountant", "Helper", "Team Member")
    }
    var savedDesignations by remember { mutableStateOf(store.loadDesignations()) }
    val allDesignations = remember(existingStaff, savedDesignations) {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<String>()
        fun add(raw: String?) { val t = raw?.trim().orEmpty(); if (t.isNotEmpty() && seen.add(t.lowercase())) out.add(t) }
        existingStaff.forEach { add(it.designation) }
        savedDesignations.forEach { add(it) }
        defaultDesignations.forEach { add(it) }
        out
    }

    var fullName by remember { mutableStateOf(existing?.fullName ?: "") }
    var designation by remember { mutableStateOf(existing?.designation ?: "Team Member") }
    var empCode by remember { mutableStateOf(existing?.employeeCode ?: HrmFmt.nextEmployeeCode(existingStaff)) }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var joiningDate by remember { mutableStateOf(existing?.joiningDate ?: HrmFmt.todayIso()) }
    var salary by remember { mutableStateOf(HrmFmt.minorToInput(existing?.monthlySalaryMinor ?: 0L)) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var archived by remember { mutableStateOf(existing?.isArchived ?: false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    val contactLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data ?: return@rememberLauncherForActivityResult
            try {
                val cols = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                context.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val ni = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                        val di = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                        if (ni >= 0) c.getString(ni)?.let { HrmFmt.cleanPhone(it) }?.takeIf { it.isNotBlank() }?.let { phone = it }
                        if (di >= 0 && fullName.isBlank()) c.getString(di)?.trim()?.takeIf { it.isNotBlank() }?.let { fullName = it }
                    }
                }
            } catch (_: SecurityException) { err = "Could not read selected contact." }
            catch (_: Exception) { err = "Failed to pick contact." }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (existing == null) "Add Team Member" else "Edit Team Member") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(fullName, { fullName = it }, label = { Text("Full Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(designation, { designation = it }, label = { Text("Designation") }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        val clean = designation.trim()
                        if (clean.isNotEmpty()) { store.addDesignation(clean); savedDesignations = store.loadDesignations() }
                    }) { Text("+ Save") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    allDesignations.forEach { d -> PillOption(d, designation.equals(d, ignoreCase = true)) { designation = d } }
                }
                OutlinedTextField(
                    empCode, { empCode = it.filter(Char::isDigit).take(12) },
                    label = { Text("Employee Code (from 151020) *") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        phone, { phone = it }, label = { Text("Phone") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = {
                        try { contactLauncher.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
                        catch (_: Exception) { err = "No contacts app available." }
                    }) { Text("Contacts") }
                }
                DatePickerField("Joining Date *", joiningDate, { joiningDate = it }, Modifier.fillMaxWidth())
                OutlinedTextField(
                    salary, { salary = it }, label = { Text("Monthly Salary ($currency)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                if (existing != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Archived"); Switch(archived, { archived = it })
                    }
                }
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                val minor = HrmFmt.parseMinor(salary)
                val codeClean = empCode.trim()
                val codeNum = codeClean.toLongOrNull()
                if (fullName.isBlank()) { err = "Full name is required."; return@Button }
                if (codeNum == null || codeNum < HrmFmt.MIN_EMP_CODE) { err = "Employee code must start from 151020."; return@Button }
                if (existingStaff.any { it.id != existing?.id && it.employeeCode?.trim()?.toLongOrNull() == codeNum }) {
                    err = "Employee code $codeClean is already used."; return@Button
                }
                if (!HrmFmt.isIsoDate(joiningDate)) { err = "Select a valid joining date."; return@Button }
                if (minor == null) { err = "Enter a valid salary amount."; return@Button }
                val finalDesig = designation.trim().ifBlank { "Team Member" }
                busy = true; err = null
                scope.launch {
                    val body = JSONObject()
                        .put("fullName", fullName.trim()).put("designation", finalDesig)
                        .put("employeeCode", codeClean)
                        .put("phone", phone.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                        .put("joiningDate", joiningDate.trim()).put("monthlySalaryMinor", minor)
                        .put("isArchived", archived)
                        .put("notes", notes.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                    when (val r = CloudApi.saveStaff(token, existing?.id, body)) {
                        is ApiResult.Ok -> { store.addDesignation(finalDesig); onSaved(r.data) }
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
    onDismiss: () -> Unit, onSaved: (Long, String, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var loginId by remember { mutableStateOf(staff.loginIdentifier ?: staff.employeeCode ?: staff.phone ?: "") }
    var pin by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(if (staff.loginIdentifier != null) staff.loginActive else true) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Team Login: ${staff.fullName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Company Code: $companyCode", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(loginId, { loginId = it }, label = { Text("Login ID (Code/Phone/User) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                PasswordTextField(
                    pin, { pin = it },
                    if (staff.loginIdentifier == null) "PIN / Password (min 4) *" else "New PIN (leave blank to keep)",
                    Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Login Active"); Switch(active, { active = it })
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
                        is ApiResult.Ok -> onSaved(staff.id, loginId.trim().lowercase(), active)
                        is ApiResult.Err -> err = r.message
                    }
                    busy = false
                }
            }) { Text(if (busy) "Saving..." else "Save Login") }
        }
    )
}


@Composable
private fun SelectDropdownField(
    label: String, value: String, options: List<String>, onSelected: (String) -> Unit, modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value = value, onValueChange = {}, readOnly = true, singleLine = true, label = { Text(label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.matchParentSize().clickable { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 280.dp)) {
            options.forEach { opt -> DropdownMenuItem(text = { Text(opt) }, onClick = { expanded = false; onSelected(opt) }) }
        }
    }
}

@Composable
fun VehicleFormDialog(
    existing: CloudVehicle?, staffList: List<CloudStaff>, token: String,
    onDismiss: () -> Unit, onSaved: (CloudVehicle) -> Unit
) {
    val scope = rememberCoroutineScope()
    val activeStaff = remember(staffList) { staffList.filter { !it.isArchived } }
    val parsed = remember(existing?.id, existing?.vehicleName) { VehicleCatalog.parseExisting(existing?.vehicleName) }
    var brand by remember { mutableStateOf(parsed.brand) }
    var model by remember { mutableStateOf(parsed.model) }
    var customBrand by remember { mutableStateOf(parsed.customBrand) }
    var customModel by remember { mutableStateOf(parsed.customModel) }
    var plate by remember { mutableStateOf((existing?.plateNumber ?: "").uppercase(Locale.US)) }
    var year by remember { mutableStateOf(existing?.modelYear?.toString() ?: "") }
    var assignedId by remember { mutableStateOf<Long?>(existing?.assignedStaffId) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var archived by remember { mutableStateOf(existing?.isArchived ?: false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val modelOptions = remember(brand) { VehicleCatalog.modelsByBrand[brand] ?: listOf("Other") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (existing == null) "Add Vehicle" else "Edit Vehicle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectDropdownField("Vehicle Brand *", brand, VehicleCatalog.brands, { picked ->
                    brand = picked
                    model = (VehicleCatalog.modelsByBrand[picked] ?: listOf("Other")).firstOrNull() ?: "Other"
                    if (picked != "Other") customBrand = ""
                    if (model != "Other") customModel = ""
                }, Modifier.fillMaxWidth())
                if (brand == "Other") {
                    OutlinedTextField(customBrand, { customBrand = it }, label = { Text("Enter Brand Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                } else {
                    SelectDropdownField("Model *", model, modelOptions, { picked ->
                        model = picked
                        if (picked != "Other") customModel = ""
                    }, Modifier.fillMaxWidth())
                }
                if (model == "Other") {
                    OutlinedTextField(customModel, { customModel = it }, label = { Text(if (brand == "Other") "Model (optional)" else "Enter Model Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(
                    value = plate,
                    onValueChange = { raw -> plate = raw.uppercase(Locale.US).filter { ch -> ch.isLetterOrDigit() || ch == ' ' || ch == '-' }.take(20) },
                    label = { Text("Plate Number *") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("Model Year") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Text("Assign to Team Member", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillOption("None", assignedId == null) { assignedId = null }
                    activeStaff.forEach { s -> PillOption(s.fullName, assignedId == s.id) { assignedId = s.id } }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                if (existing != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Archived"); Switch(archived, { archived = it })
                    }
                }
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                val finalName = if (brand == "Other") listOf(customBrand.trim(), customModel.trim()).filter { it.isNotEmpty() }.joinToString(" ")
                else if (model == "Other") (if (customModel.trim().isEmpty()) "" else "$brand ${customModel.trim()}")
                else "$brand $model"
                val finalPlate = plate.trim().uppercase(Locale.US)
                if (finalName.isBlank()) { err = "Select vehicle brand and model."; return@Button }
                if (finalPlate.isBlank()) { err = "Plate number is required."; return@Button }
                busy = true; err = null
                scope.launch {
                    val body = JSONObject()
                        .put("vehicleName", finalName).put("plateNumber", finalPlate)
                        .put("modelYear", year.toIntOrNull() ?: JSONObject.NULL)
                        .put("assignedStaffId", assignedId ?: JSONObject.NULL)
                        .put("isArchived", archived)
                        .put("notes", notes.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                    when (val r = CloudApi.saveVehicle(token, existing?.id, body)) {
                        is ApiResult.Ok -> onSaved(r.data)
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
    onDismiss: () -> Unit, onSaved: (CloudDocument?, Long?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeStaff = remember(staffList) { staffList.filter { !it.isArchived } }
    val activeVehicles = remember(vehicleList) { vehicleList.filter { !it.isArchived } }
    var savedDocId by remember { mutableStateOf(existing?.id) }
    var ownerType by remember { mutableStateOf(existing?.ownerType ?: "COMPANY") }
    var ownerId by remember { mutableStateOf(existing?.ownerId ?: 0L) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var docNo by remember { mutableStateOf(existing?.documentNumber ?: "") }
    var issueDate by remember { mutableStateOf(existing?.issueDate ?: "") }
    var expiryDate by remember { mutableStateOf(existing?.expiryDate ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var pickedPdf by remember { mutableStateOf<DocPdfHelper.PickedPdf?>(null) }
    var existingFileName by remember { mutableStateOf(existing?.originalFileName) }
    var removeFile by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var busyText by remember { mutableStateOf("Saving...") }
    var err by remember { mutableStateOf<String?>(null) }

    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        DocPdfHelper.validatePdf(context, uri)
            .onSuccess { pdf -> pickedPdf = pdf; removeFile = false; err = null }
            .onFailure { e -> err = e.message ?: "Invalid PDF file." }
    }
    val titleLabel = when (ownerType) {
        "COMPANY" -> "e.g., CR, VAT, License"
        "VEHICLE" -> "e.g., Istimara, Insurance, MVPI"
        else -> "e.g., Iqama, Passport, Driver's License, National Address"
    }
    val shownFile = pickedPdf?.let { "${it.name} (${DocPdfHelper.formatSize(it.sizeBytes)})" }
        ?: if (!removeFile) existingFileName else null

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (existing == null && savedDocId == null) "Add Document" else "Edit Document") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("COMPANY" to "COMPANY", "STAFF" to "TEAM", "VEHICLE" to "VEHICLE").forEach { (code, label) ->
                        PillOption(label, ownerType == code) {
                            ownerType = code
                            ownerId = when (code) {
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
                OutlinedTextField(title, { title = it }, label = { Text("Title *") }, supportingText = { Text(titleLabel) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(docNo, { docNo = it }, label = { Text("Document Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DatePickerField("Issue Date", issueDate, { issueDate = it }, Modifier.fillMaxWidth(), allowClear = true)
                DatePickerField("Expiry Date", expiryDate, { expiryDate = it }, Modifier.fillMaxWidth(), allowClear = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                Text("Attachment (PDF only • Max 5 MB)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, onClick = {
                        try { pdfLauncher.launch(arrayOf("application/pdf")) } catch (_: Exception) { err = "No file picker available." }
                    }) { Text(if (shownFile == null) "Upload PDF" else "Change PDF") }
                    if (shownFile != null) {
                        TextButton(enabled = !busy, onClick = { pickedPdf = null; existingFileName = null; removeFile = true }) {
                            Text("Remove", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (shownFile != null) {
                    Text(shownFile, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        if (pickedPdf != null) "PDF will upload to cloud on Save." else "PDF stored in cloud (all devices & team).",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (savedDocId != null) {
                    TextButton(enabled = !busy, onClick = {
                        val idDel = savedDocId ?: return@TextButton
                        busy = true; busyText = "Deleting..."; err = null
                        scope.launch {
                            com.simplehrm.local.cloud.CloudPdfApi.deletePdf(token, idDel)
                            when (val r = CloudApi.deleteDocument(token, idDel)) {
                                is ApiResult.Ok -> { DocPdfHelper.removeCache(context, idDel); DocPdfHelper.removeUri(context, idDel); onSaved(null, idDel) }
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
                if (ownerType != "COMPANY" && ownerId <= 0L) {
                    err = if (ownerType == "STAFF") "Add a team member first." else "Add a vehicle first."; return@Button
                }
                busy = true; busyText = "Saving..."; err = null
                scope.launch {
                    val pdfSel = pickedPdf
                    val pdfBytes = if (pdfSel != null) {
                        DocPdfHelper.readPdfBytes(context, pdfSel.uri).getOrElse {
                            err = it.message ?: "Failed to read PDF."; busy = false; return@launch
                        }
                    } else null
                    val body = JSONObject()
                        .put("ownerType", ownerType).put("ownerId", if (ownerType == "COMPANY") 0L else ownerId)
                        .put("title", title.trim())
                        .put("documentNumber", docNo.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                        .put("issueDate", issueDate.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                        .put("expiryDate", expiryDate.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                        .put("notes", notes.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                        .put("originalFileName", if (removeFile) JSONObject.NULL else (existingFileName ?: JSONObject.NULL))
                        .put("mimeType", if (removeFile) JSONObject.NULL else (existing?.mimeType ?: JSONObject.NULL))
                    when (val r = CloudApi.saveDocument(token, savedDocId, body)) {
                        is ApiResult.Ok -> {
                            val meta = r.data; savedDocId = meta.id
                            when {
                                pdfSel != null && pdfBytes != null -> {
                                    busyText = "Uploading PDF..."
                                    when (val up = com.simplehrm.local.cloud.CloudPdfApi.uploadPdf(token, meta.id, pdfSel.name, pdfBytes)) {
                                        is ApiResult.Ok -> {
                                            DocPdfHelper.saveBytesToCache(context, up.data, pdfBytes)
                                            DocPdfHelper.saveUri(context, up.data.id, pdfSel.uri)
                                            onSaved(up.data, null)
                                        }
                                        is ApiResult.Err -> err = "Details saved, but PDF upload failed: ${up.message}. Tap Save to retry."
                                    }
                                }
                                removeFile -> {
                                    busyText = "Removing PDF..."
                                    com.simplehrm.local.cloud.CloudPdfApi.deletePdf(token, meta.id)
                                    DocPdfHelper.removeCache(context, meta.id); DocPdfHelper.removeUri(context, meta.id)
                                    onSaved(meta, null)
                                }
                                else -> onSaved(meta, null)
                            }
                        }
                        is ApiResult.Err -> err = r.message
                    }
                    busy = false
                }
            }) { Text(if (busy) busyText else "Save") }
        }
    )
}
