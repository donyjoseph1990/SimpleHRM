package com.simplehrm.local.domain

import com.simplehrm.local.data.local.DailyWageBasis
import com.simplehrm.local.data.local.OtCalculationMode
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

enum class DayStatus { PRESENT, WEEKLY_OFF, VACATION, NOT_JOINED, EXITED }

data class VacationPeriod(
    val startDate: LocalDate,
    val rejoinDate: LocalDate? // null = still on vacation; exclusive when set
)

data class PayrollConfig(
    val weeklyOffDay: DayOfWeek = DayOfWeek.FRIDAY,
    val dailyWageBasis: DailyWageBasis = DailyWageBasis.FIXED_30_DAYS,
    val otEnabled: Boolean = false,
    val otMode: OtCalculationMode = OtCalculationMode.MULTIPLIER,
    val standardDailyHours: BigDecimal = BigDecimal("8"),
    val otMultiplier: BigDecimal = BigDecimal("1.5"),
    val fixedOtHourlyMinor: Long = 0L
)

data class PayrollInput(
    val yearMonth: YearMonth,
    val monthlySalaryMinor: Long,
    val joiningDate: LocalDate,
    val exitDate: LocalDate? = null,
    val vacations: List<VacationPeriod>,
    val totalOtMinutes: Int = 0,
    val totalAdvancesMinor: Long = 0L,
    val config: PayrollConfig = PayrollConfig()
)

data class PayrollResult(
    val yearMonth: YearMonth,
    val totalDaysInMonth: Int,
    val totalWorkingDaysInMonth: Int,
    val presentDays: Int,
    val weeklyOffDays: Int,
    val vacationCalendarDays: Int,
    val vacationWorkingDays: Int,
    val paidDays: Int,
    val dailyWageMinor: Long,
    val basePayMinor: Long,
    val totalOtMinutes: Int,
    val otWageMinor: Long,
    val grossPayMinor: Long,
    val totalAdvancesMinor: Long,
    val netPayableMinor: Long, // Negative = advance exceeds earned pay
    val dayStatuses: Map<LocalDate, DayStatus>
)

object PayrollCalculator {

    private val ZERO = BigDecimal.ZERO
    private val THIRTY = BigDecimal(30)
    private val SIXTY = BigDecimal(60)

    private fun Long.toMajor(): BigDecimal = BigDecimal.valueOf(this, 2)
    private fun BigDecimal.toMinor(): Long =
        this.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()

    fun calculate(input: PayrollInput): PayrollResult {
        val ym = input.yearMonth
        val daysInMonth = ym.lengthOfMonth()
        val salary = input.monthlySalaryMinor.coerceAtLeast(0L).toMajor()
        val advancesMinor = input.totalAdvancesMinor.coerceAtLeast(0L)
        val offDay = input.config.weeklyOffDay

        val statuses = linkedMapOf<LocalDate, DayStatus>()
        var totalWorkingDaysInMonth = 0
        var presentDays = 0
        var weeklyOffDays = 0
        var vacationCalendarDays = 0
        var vacationWorkingDays = 0
        var notJoinedDays = 0
        var exitedDays = 0

        for (day in 1..daysInMonth) {
            val date = ym.atDay(day)
            val isOffDay = date.dayOfWeek == offDay
            if (!isOffDay) totalWorkingDaysInMonth++

            val onVacation = input.vacations.any { v ->
                !date.isBefore(v.startDate) &&
                    (v.rejoinDate == null || date.isBefore(v.rejoinDate))
            }

            val status = when {
                date.isBefore(input.joiningDate) -> {
                    notJoinedDays++
                    DayStatus.NOT_JOINED
                }
                input.exitDate != null && date.isAfter(input.exitDate) -> {
                    exitedDays++
                    DayStatus.EXITED
                }
                onVacation -> {
                    vacationCalendarDays++
                    if (!isOffDay) vacationWorkingDays++
                    DayStatus.VACATION
                }
                isOffDay -> {
                    weeklyOffDays++
                    DayStatus.WEEKLY_OFF
                }
                else -> {
                    presentDays++
                    DayStatus.PRESENT
                }
            }
            statuses[date] = status
        }

        val paidDays = when (input.config.dailyWageBasis) {
            DailyWageBasis.WORKING_DAYS_ONLY -> presentDays
            DailyWageBasis.FIXED_30_DAYS,
            DailyWageBasis.ACTUAL_MONTH_DAYS -> presentDays + weeklyOffDays
        }

        val divisor = when (input.config.dailyWageBasis) {
            DailyWageBasis.FIXED_30_DAYS -> THIRTY
            DailyWageBasis.ACTUAL_MONTH_DAYS -> BigDecimal(daysInMonth)
            DailyWageBasis.WORKING_DAYS_ONLY -> BigDecimal(totalWorkingDaysInMonth)
        }
        val dailyWageExact = if (divisor > ZERO) {
            salary.divide(divisor, 8, RoundingMode.HALF_UP)
        } else {
            ZERO
        }

        val basePay = when (input.config.dailyWageBasis) {
            DailyWageBasis.FIXED_30_DAYS -> when {
                paidDays == 0 -> ZERO
                notJoinedDays == 0 && exitedDays == 0 && vacationCalendarDays == 0 -> salary
                notJoinedDays == 0 && exitedDays == 0 -> {
                    val deduction = salary.multiply(BigDecimal(vacationCalendarDays))
                        .divide(THIRTY, 2, RoundingMode.HALF_UP)
                    salary.subtract(deduction).coerceAtLeast(ZERO)
                }
                else -> salary.multiply(BigDecimal(paidDays))
                    .divide(THIRTY, 2, RoundingMode.HALF_UP)
                    .coerceAtMost(salary)
            }
            DailyWageBasis.ACTUAL_MONTH_DAYS -> when {
                paidDays == 0 -> ZERO
                paidDays == daysInMonth -> salary
                else -> salary.multiply(BigDecimal(paidDays))
                    .divide(BigDecimal(daysInMonth), 2, RoundingMode.HALF_UP)
            }
            DailyWageBasis.WORKING_DAYS_ONLY -> when {
                totalWorkingDaysInMonth == 0 || presentDays == 0 -> ZERO
                presentDays >= totalWorkingDaysInMonth -> salary
                else -> salary.multiply(BigDecimal(presentDays))
                    .divide(BigDecimal(totalWorkingDaysInMonth), 2, RoundingMode.HALF_UP)
            }
        }

        val effectiveOtMinutes = if (input.config.otEnabled) {
            input.totalOtMinutes.coerceAtLeast(0)
        } else {
            0
        }
        val otMinutesBd = BigDecimal.valueOf(effectiveOtMinutes.toLong())

        val otWage = when {
            otMinutesBd <= ZERO -> ZERO
            input.config.otMode == OtCalculationMode.FIXED_HOURLY_RATE ->
                input.config.fixedOtHourlyMinor.coerceAtLeast(0L).toMajor()
                    .multiply(otMinutesBd)
                    .divide(SIXTY, 2, RoundingMode.HALF_UP)
            input.config.standardDailyHours <= ZERO || input.config.otMultiplier <= ZERO -> ZERO
            else -> {
                val hourlyRate = dailyWageExact.divide(
                    input.config.standardDailyHours, 8, RoundingMode.HALF_UP
                )
                hourlyRate.multiply(input.config.otMultiplier)
                    .multiply(otMinutesBd)
                    .divide(SIXTY, 2, RoundingMode.HALF_UP)
            }
        }

        val basePayMinor = basePay.toMinor()
        val otWageMinor = otWage.toMinor()
        val grossPayMinor = basePayMinor + otWageMinor
        val netPayableMinor = grossPayMinor - advancesMinor

        return PayrollResult(
            yearMonth = ym,
            totalDaysInMonth = daysInMonth,
            totalWorkingDaysInMonth = totalWorkingDaysInMonth,
            presentDays = presentDays,
            weeklyOffDays = weeklyOffDays,
            vacationCalendarDays = vacationCalendarDays,
            vacationWorkingDays = vacationWorkingDays,
            paidDays = paidDays,
            dailyWageMinor = dailyWageExact.toMinor(),
            basePayMinor = basePayMinor,
            totalOtMinutes = effectiveOtMinutes,
            otWageMinor = otWageMinor,
            grossPayMinor = grossPayMinor,
            totalAdvancesMinor = advancesMinor,
            netPayableMinor = netPayableMinor,
            dayStatuses = statuses
        )
    }
}
