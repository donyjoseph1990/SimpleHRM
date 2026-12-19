package com.simplehrm.local.cloud

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

data class PayrollRow(
    val staff: CloudStaff,
    val basisDays: Int,
    val totalMonthDays: Int,
    val presentDays: Int,
    val weeklyOffDays: Int,
    val vacationDays: Int,
    val payableDays: Int,
    val baseEarnedMinor: Long,
    val otMinutes: Int,
    val otPayMinor: Long,
    val advanceMinor: Long,
    val netPayMinor: Long
)

data class PayrollMonthSummary(
    val month: YearMonth,
    val currencyCode: String,
    val basisLabel: String,
    val rows: List<PayrollRow>,
    val totalBaseMinor: Long,
    val totalOtMinor: Long,
    val totalAdvanceMinor: Long,
    val totalNetMinor: Long
)

object CloudPayroll {
    fun monthTitle(month: YearMonth): String =
        "${month.month.getDisplayName(TextStyle.FULL, Locale.US)}${month.year}"

    fun parseDate(raw: String?): LocalDate? =
        raw?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private fun parseOffDay(raw: String?): DayOfWeek =
        runCatching { DayOfWeek.valueOf(raw?.trim()?.uppercase(Locale.US).orEmpty()) }.getOrDefault(DayOfWeek.FRIDAY)

    private fun fmtMoney(minor: Long, currency: String): String =
        String.format(Locale.US, "%s %.2f", currency, minor / 100.0)

    private fun fmtPlain(minor: Long): String =
        String.format(Locale.US, "%.2f", minor / 100.0)

    fun computeMonth(data: CloudSyncData, month: YearMonth, includeArchived: Boolean = false): PayrollMonthSummary {
        val c = data.company
        val offDay = parseOffDay(c.weeklyOffDay)
        val firstDay = month.atDay(1)
        val lastDay = month.atEndOfMonth()
        val totalDays = month.lengthOfMonth()
        val workingDaysInMonth = (1..totalDays).count { month.atDay(it).dayOfWeek != offDay }.coerceAtLeast(1)
        val basisDays = when (c.dailyWageBasis) {
            "FIXED_30_DAYS" -> 30
            "WORKING_DAYS_ONLY" -> workingDaysInMonth
            else -> totalDays
        }
        val basisLabel = when (c.dailyWageBasis) {
            "FIXED_30_DAYS" -> "Fixed 30 days"
            "WORKING_DAYS_ONLY" -> "Working days ($workingDaysInMonth)"
            else -> "Actual ($totalDays days)"
        }
        val members = data.staff.filter { s ->
            if (includeArchived || !s.isArchived) true
            else parseDate(s.exitDate)?.let { !it.isBefore(firstDay) } == true
        }
        val rows = members.map { s ->
            computeStaffRow(s, c, month, firstDay, lastDay, totalDays, basisDays, workingDaysInMonth, offDay, data.vacations, data.advances, data.overtime)
        }
        return PayrollMonthSummary(
            month = month, currencyCode = c.currencyCode, basisLabel = basisLabel, rows = rows,
            totalBaseMinor = rows.sumOf { it.baseEarnedMinor },
            totalOtMinor = rows.sumOf { it.otPayMinor },
            totalAdvanceMinor = rows.sumOf { it.advanceMinor },
            totalNetMinor = rows.sumOf { it.netPayMinor }
        )
    }

    private fun computeStaffRow(
        s: CloudStaff, c: CloudCompany, month: YearMonth, firstDay: LocalDate, lastDay: LocalDate,
        totalDays: Int, basisDays: Int, workingDaysInMonth: Int, offDay: DayOfWeek,
        vacations: List<CloudVacation>, advances: List<CloudAdvance>, overtime: List<CloudOvertime>
    ): PayrollRow {
        val join = parseDate(s.joiningDate) ?: firstDay
        val exit = parseDate(s.exitDate)
        val ranges = vacations.filter { it.staffId == s.id }.mapNotNull { v ->
            val st = parseDate(v.startDate) ?: return@mapNotNull null
            val endEx = parseDate(v.rejoinDate) ?: LocalDate.MAX
            st to endEx
        }
        var present = 0; var off = 0; var vac = 0; var nonEmployed = 0
        for (d in 1..totalDays) {
            val day = month.atDay(d)
            when {
                day.isBefore(join) || (exit != null && day.isAfter(exit)) -> nonEmployed++
                ranges.any { (st, en) -> !day.isBefore(st) && day.isBefore(en) } -> vac++
                day.dayOfWeek == offDay -> off++
                else -> present++
            }
        }
        val payable = if (c.dailyWageBasis == "WORKING_DAYS_ONLY") present else present + off
        val fullMonth = nonEmployed == 0 && vac == 0
        val dailyRate = BigDecimal(s.monthlySalaryMinor).divide(BigDecimal(basisDays.coerceAtLeast(1)), 6, RoundingMode.HALF_UP)
        val baseMinor = when {
            fullMonth && (c.dailyWageBasis != "WORKING_DAYS_ONLY" || present == workingDaysInMonth) -> s.monthlySalaryMinor
            payable <= 0 -> 0L
            else -> dailyRate.multiply(BigDecimal(payable)).setScale(0, RoundingMode.HALF_UP).longValueExact()
        }
        val otMins = overtime.filter { o -> o.staffId == s.id && parseDate(o.date)?.let { !it.isBefore(firstDay) && !it.isAfter(lastDay) } == true }.sumOf { it.otMinutes }
        val otPay = if (c.otEnabled && otMins > 0) {
            val hours = BigDecimal(otMins).divide(BigDecimal(60), 6, RoundingMode.HALF_UP)
            val raw = if (c.otMode == "FIXED_HOURLY_RATE") {
                hours.multiply(BigDecimal(c.fixedOtHourlyMinor))
            } else {
                val std = c.standardDailyHours.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO } ?: BigDecimal(8)
                val mult = c.otMultiplier.toBigDecimalOrNull()?.takeIf { it >= BigDecimal.ZERO } ?: BigDecimal("1.5")
                dailyRate.divide(std, 6, RoundingMode.HALF_UP).multiply(mult).multiply(hours)
            }
            raw.setScale(0, RoundingMode.HALF_UP).longValueExact()
        } else 0L
        val advMinor = advances.filter { a -> a.staffId == s.id && parseDate(a.date)?.let { !it.isBefore(firstDay) && !it.isAfter(lastDay) } == true }.sumOf { it.amountMinor }
        return PayrollRow(s, basisDays, totalDays, present, off, vac, payable, baseMinor, otMins, otPay, advMinor, baseMinor + otPay - advMinor)
    }

    fun buildPayslipText(row: PayrollRow, companyName: String, currency: String, month: YearMonth): String = buildString {
        appendLine("$companyName — Payslip (${monthTitle(month)})")
        appendLine("${row.staff.fullName} | ${row.staff.designation} \vert{} Code:${row.staff.employeeCode ?: "-"}")
        appendLine("Monthly Salary: ${fmtMoney(row.staff.monthlySalaryMinor, currency)}")
        appendLine("Days: Present ${row.presentDays}, Off ${row.weeklyOffDays}, Vac${row.vacationDays}, Payable ${row.payableDays}/${row.basisDays}")
        appendLine("Earned Salary: ${fmtMoney(row.baseEarnedMinor, currency)}")
        if (row.otMinutes > 0 || row.otPayMinor > 0L) appendLine("Overtime (${row.otMinutes} min): +${fmtMoney(row.otPayMinor, currency)}")
        if (row.advanceMinor > 0L) appendLine("Advances: -${fmtMoney(row.advanceMinor, currency)}")
        append("Net Payable: ${fmtMoney(row.netPayMinor, currency)}")
    }

    fun buildSheetText(summary: PayrollMonthSummary, companyName: String): String = buildString {
        val cur = summary.currencyCode
        appendLine("$companyName — Salary Sheet (${monthTitle(summary.month)})")
        appendLine("Basis: ${summary.basisLabel}")
        appendLine()
        summary.rows.forEach { r ->
            appendLine("${r.staff.employeeCode ?: "-"} ${r.staff.fullName}: Earned ${fmtMoney(r.baseEarnedMinor, cur)}, OT${fmtMoney(r.otPayMinor, cur)}, Adv ${fmtMoney(r.advanceMinor, cur)} => Net${fmtMoney(r.netPayMinor, cur)}")
        }
        appendLine()
        append("TOTAL NET: ${fmtMoney(summary.totalNetMinor, cur)} (Earned${fmtMoney(summary.totalBaseMinor, cur)} | OT ${fmtMoney(summary.totalOtMinor, cur)} \vert{} Adv${fmtMoney(summary.totalAdvanceMinor, cur)})")
    }

    private fun csvText(raw: String): String {
        val safe = if (raw.isNotEmpty() && (raw[0] == '=' || raw[0] == '+' || raw[0] == '-' || raw[0] == '@')) "'$raw" else raw
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }

    fun buildCsv(summary: PayrollMonthSummary): String = buildString {
        appendLine("Emp Code,Name,Designation,Monthly Salary,Payable Days,Basis Days,Present,Weekly Off,Vacation,Earned Salary,OT Minutes,OT Pay,Advances,Net Payable")
        summary.rows.forEach { r ->
            appendLine(listOf(
                csvText(r.staff.employeeCode.orEmpty()), csvText(r.staff.fullName), csvText(r.staff.designation),
                fmtPlain(r.staff.monthlySalaryMinor), r.payableDays.toString(), r.basisDays.toString(),
                r.presentDays.toString(), r.weeklyOffDays.toString(), r.vacationDays.toString(),
                fmtPlain(r.baseEarnedMinor), r.otMinutes.toString(), fmtPlain(r.otPayMinor),
                fmtPlain(r.advanceMinor), fmtPlain(r.netPayMinor)
            ).joinToString(","))
        }
        appendLine(",TOTAL,,,,,,,,${fmtPlain(summary.totalBaseMinor)},,${fmtPlain(summary.totalOtMinor)},${fmtPlain(summary.totalAdvanceMinor)},${fmtPlain(summary.totalNetMinor)}")
    }
}
