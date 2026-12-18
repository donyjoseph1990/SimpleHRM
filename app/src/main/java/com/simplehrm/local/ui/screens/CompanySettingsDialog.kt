package com.simplehrm.local.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.simplehrm.local.data.local.CompanyProfileEntity
import com.simplehrm.local.data.local.DailyWageBasis
import java.time.DayOfWeek
import java.util.Locale

private val QUICK_CURRENCIES = listOf("SAR", "AED", "INR", "USD", "QAR", "OMR")

@Composable
fun CompanySettingsDialog(
    currentProfile: CompanyProfileEntity,
    onDismiss: () -> Unit,
    onSave: (CompanyProfileEntity) -> Unit
) {
    var companyName by remember(currentProfile) { mutableStateOf(currentProfile.companyName) }
    var currencyCode by remember(currentProfile) { mutableStateOf(currentProfile.currencyCode) }
    var weeklyOffDay by remember(currentProfile) { mutableStateOf(currentProfile.weeklyOffDay) }
    var dailyWageBasis by remember(currentProfile) { mutableStateOf(currentProfile.dailyWageBasis) }
    var otEnabled by remember(currentProfile) { mutableStateOf(currentProfile.otEnabled) }
    var notifyHour by remember(currentProfile) { mutableIntStateOf(currentProfile.notificationHour.coerceIn(0, 23)) }
    var notifyMinute by remember(currentProfile) { mutableIntStateOf(currentProfile.notificationMinute.coerceIn(0, 59)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Company Settings") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedTextField(
                    value = companyName,
                    onValueChange = { companyName = it.take(60) },
                    label = { Text("Company Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = currencyCode,
                        onValueChange = { input ->
                            currencyCode = input.filter { it.isLetter() }.uppercase(Locale.ROOT).take(5)
                        },
                        label = { Text("Currency Code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QUICK_CURRENCIES.forEach { code ->
                            SelectPill(
                                label = code,
                                selected = currencyCode.equals(code, ignoreCase = true),
                                onClick = { currencyCode = code }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Weekly Off Day",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DayOfWeek.entries.forEach { day ->
                            val shortLabel = day.name.lowercase(Locale.ROOT)
                                .replaceFirstChar { it.uppercase(Locale.ROOT) }
                                .take(3)
                            SelectPill(
                                label = shortLabel,
                                selected = weeklyOffDay == day,
                                onClick = { weeklyOffDay = day }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Daily Wage Basis",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    DailyWageBasis.entries.forEach { basis ->
                        val (title, subtitle) = when (basis) {
                            DailyWageBasis.FIXED_30_DAYS -> "Fixed 30 Days" to "Monthly salary ÷ 30"
                            DailyWageBasis.ACTUAL_MONTH_DAYS -> "Actual Month Days" to "Monthly salary ÷ 28/29/30/31"
                            DailyWageBasis.WORKING_DAYS_ONLY -> "Working Days Only" to "Excludes weekly off day"
                        }
                        val selected = dailyWageBasis == basis
                        Surface(
                            onClick = { dailyWageBasis = basis },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Daily Expiry Alert Time",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { notifyHour = (notifyHour + 23) % 24 }
                        ) { Text("-1h") }
                        Text(
                            text = String.format(Locale.ROOT, "%02d:%02d", notifyHour, notifyMinute),
                            style = MaterialTheme.typography.titleLarge
                        )
                        OutlinedButton(
                            onClick = { notifyHour = (notifyHour + 1) % 24 }
                        ) { Text("+1h") }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(0, 15, 30, 45).forEach { minute ->
                            SelectPill(
                                label = String.format(Locale.ROOT, ":%02d", minute),
                                selected = notifyMinute == minute,
                                onClick = { notifyMinute = minute }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Overtime (OT)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (otEnabled) "Enabled in payroll" else "Off (enable when needed)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = otEnabled,
                        onCheckedChange = { otEnabled = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = companyName.trim().ifEmpty { "My Company" }
                    val trimmedCurrency = currencyCode.trim().uppercase(Locale.ROOT).ifEmpty { "SAR" }
                    onSave(
                        currentProfile.copy(
                            companyName = trimmedName,
                            currencyCode = trimmedCurrency,
                            weeklyOffDay = weeklyOffDay,
                            dailyWageBasis = dailyWageBasis,
                            otEnabled = otEnabled,
                            notificationHour = notifyHour,
                            notificationMinute = notifyMinute,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun SelectPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}
