package com.simplehrm.local.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.simplehrm.local.cloud.ApiResult
import com.simplehrm.local.cloud.CloudApi
import com.simplehrm.local.cloud.CloudCompany
import com.simplehrm.local.cloud.CloudSession
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

internal object HrmFmt {
    fun formatMinor(minor: Long, currency: String): String =
        String.format(Locale.US, "%s %.2f", currency, minor / 100.0)

    fun parseMinor(text: String): Long? = try {
        val clean = text.trim().replace(",", "")
        if (clean.isEmpty()) 0L
        else BigDecimal(clean).multiply(BigDecimal(100))
            .setScale(0, RoundingMode.HALF_UP).longValueExact().takeIf { it >= 0L }
    } catch (_: Exception) { null }

    fun minorToInput(minor: Long): String =
        if (minor <= 0L) ""
        else BigDecimal(minor).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
            .stripTrailingZeros().toPlainString()

    fun isIsoDate(s: String): Boolean =
        try { LocalDate.parse(s.trim()); true } catch (_: Exception) { false }

    fun todayIso(): String = LocalDate.now().toString()

    fun daysLeft(expiryIso: String?): Long? = expiryIso?.let {
        try { ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(it.trim())) } catch (_: Exception) { null }
    }
}

@Composable
internal fun PillOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        )
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun AuthScreen(
    onAuthenticated: (CloudSession, CloudCompany) -> Unit
) {
    val scope = rememberCoroutineScope()
    var isRegister by remember { mutableStateOf(false) }
    var companyCode by remember { mutableStateOf("") }
    var companyName by remember { mutableStateOf("") }
    var adminName by remember { mutableStateOf("") }
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("SAR") }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Simple HRM", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Cloud Sync • Admin & Staff Roles",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillOption("Sign In", !isRegister) { isRegister = false; errorMsg = null }
            PillOption("Register Company", isRegister) { isRegister = true; errorMsg = null }
        }
        Spacer(Modifier.height(16.dp))

        if (isRegister) {
            OutlinedTextField(
                value = companyName, onValueChange = { companyName = it },
                label = { Text("Company Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = adminName, onValueChange = { adminName = it },
                label = { Text("Your Name (Admin)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Text("Currency", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("SAR", "AED", "INR", "USD", "QAR").forEach { c ->
                    PillOption(c, currency == c) { currency = c }
                }
            }
            Spacer(Modifier.height(10.dp))
        } else {
            OutlinedTextField(
                value = companyCode,
                onValueChange = { companyCode = it.uppercase(Locale.US).filter { ch -> ch.isLetterOrDigit() }.take(12) },
                label = { Text("Company Code *") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
        }

        OutlinedTextField(
            value = identifier, onValueChange = { identifier = it },
            label = { Text(if (isRegister) "Admin Login ID (Email / Phone / Username) *" else "Login ID (Admin ID / Staff Code / Phone) *") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it },
            label = { Text(if (isRegister) "Password (min 6 chars) *" else "Password / PIN *") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )

        if (errorMsg != null) {
            Spacer(Modifier.height(10.dp))
            Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                errorMsg = null
                if (isRegister) {
                    if (companyName.isBlank() || identifier.isBlank() || password.length < 6) {
                        errorMsg = "Enter company name, login ID, and password (6+ chars)."
                        return@Button
                    }
                    loading = true
                    scope.launch {
                        when (val res = CloudApi.registerCompany(companyName, adminName, identifier, password, currency)) {
                            is ApiResult.Ok -> onAuthenticated(res.data.first, res.data.second)
                            is ApiResult.Err -> errorMsg = res.message
                        }
                        loading = false
                    }
                } else {
                    if (companyCode.isBlank() || identifier.isBlank() || password.isBlank()) {
                        errorMsg = "Enter company code, login ID, and password/PIN."
                        return@Button
                    }
                    loading = true
                    scope.launch {
                        when (val res = CloudApi.login(companyCode, identifier, password)) {
                            is ApiResult.Ok -> onAuthenticated(res.data.first, res.data.second)
                            is ApiResult.Err -> errorMsg = res.message
                        }
                        loading = false
                    }
                }
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text(if (isRegister) "Create Company Account" else "Sign In")
        }
        Spacer(Modifier.height(12.dp))
        Text(
            if (isRegister) "You will receive a 6-character Company Code to share with staff."
            else "Admin sees the full company. Staff sees only their own profile, docs & leave.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}
