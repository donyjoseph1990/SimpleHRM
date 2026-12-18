package com.simplehrm.local.data.local

import androidx.room.TypeConverter
import java.time.DayOfWeek
import java.time.LocalDate

enum class DocumentOwnerType { COMPANY, VEHICLE, STAFF }
enum class NotificationStage { NONE, WEEK_BEFORE, ON_EXPIRY }
enum class DailyWageBasis { FIXED_30_DAYS, ACTUAL_MONTH_DAYS, WORKING_DAYS_ONLY }
enum class OtCalculationMode { MULTIPLIER, FIXED_HOURLY_RATE }

class DbConverters {

    @TypeConverter
    fun fromLocalDate(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun toLocalDate(value: String?): LocalDate? =
        value?.takeIf { it.isNotBlank() }?.let(LocalDate::parse)

    @TypeConverter
    fun fromDayOfWeek(value: DayOfWeek?): String? = value?.name

    @TypeConverter
    fun toDayOfWeek(value: String?): DayOfWeek? =
        value?.takeIf { it.isNotBlank() }?.let(DayOfWeek::valueOf)

    @TypeConverter
    fun fromOwnerType(value: DocumentOwnerType?): String? = value?.name

    @TypeConverter
    fun toOwnerType(value: String?): DocumentOwnerType? =
        value?.takeIf { it.isNotBlank() }?.let(DocumentOwnerType::valueOf)

    @TypeConverter
    fun fromNotificationStage(value: NotificationStage?): String? = value?.name

    @TypeConverter
    fun toNotificationStage(value: String?): NotificationStage? =
        value?.takeIf { it.isNotBlank() }?.let(NotificationStage::valueOf)

    @TypeConverter
    fun fromDailyWageBasis(value: DailyWageBasis?): String? = value?.name

    @TypeConverter
    fun toDailyWageBasis(value: String?): DailyWageBasis? =
        value?.takeIf { it.isNotBlank() }?.let(DailyWageBasis::valueOf)

    @TypeConverter
    fun fromOtMode(value: OtCalculationMode?): String? = value?.name

    @TypeConverter
    fun toOtMode(value: String?): OtCalculationMode? =
        value?.takeIf { it.isNotBlank() }?.let(OtCalculationMode::valueOf)
}
