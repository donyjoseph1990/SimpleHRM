package com.simplehrm.local.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.DayOfWeek
import java.time.LocalDate

@Entity(tableName = "company_profile")
data class CompanyProfileEntity(
    @PrimaryKey val id: Long = SINGLETON_ID,
    val companyName: String = "My Company",
    val currencyCode: String = "SAR",
    val weeklyOffDay: DayOfWeek = DayOfWeek.FRIDAY,
    val dailyWageBasis: DailyWageBasis = DailyWageBasis.FIXED_30_DAYS,
    // OT is kept off until you configure and enable it later
    val otEnabled: Boolean = false,
    val otMode: OtCalculationMode = OtCalculationMode.MULTIPLIER,
    val standardDailyHours: String = "8",
    val otMultiplier: String = "1.5",
    val fixedOtHourlyMinor: Long = 0L,
    val notificationHour: Int = 9,
    val notificationMinute: Int = 0,
    val adminPinHash: String? = null,
    val adminPinSalt: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    companion object {
        const val SINGLETON_ID = 1L
    }
}

@Entity(
    tableName = "staff",
    indices = [
        Index(value = ["isArchived"]),
        Index(value = ["employeeCode"])
    ]
)
data class StaffEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fullName: String,
    val designation: String,
    val employeeCode: String? = null,
    val phone: String? = null,
    val joiningDate: LocalDate,
    val exitDate: LocalDate? = null,
    val monthlySalaryMinor: Long,
    val selfViewPinHash: String? = null,
    val selfViewPinSalt: String? = null,
    val isArchived: Boolean = false,
    val notes: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "vehicles",
    foreignKeys = [
        ForeignKey(
            entity = StaffEntity::class,
            parentColumns = ["id"],
            childColumns = ["assignedStaffId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["plateNumber"], unique = true),
        Index(value = ["assignedStaffId"]),
        Index(value = ["isArchived"])
    ]
)
data class VehicleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val vehicleName: String,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val plateNumber: String,
    val modelYear: Int? = null,
    val assignedStaffId: Long? = null,
    val isArchived: Boolean = false,
    val notes: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "documents",
    indices = [
        Index(value = ["ownerType", "ownerId"]),
        Index(value = ["expiryDate"])
    ]
)
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ownerType: DocumentOwnerType,
    val ownerId: Long,
    val title: String,
    val documentNumber: String? = null,
    // Relative path inside filesDir/documents/ for portable ZIP backups
    val localFilePath: String? = null,
    val originalFileName: String? = null,
    val mimeType: String? = null,
    val issueDate: LocalDate? = null,
    val expiryDate: LocalDate? = null,
    val lastNotifiedStage: NotificationStage = NotificationStage.NONE,
    val lastNotifiedExpiryDate: LocalDate? = null,
    val notes: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "vacation_periods",
    foreignKeys = [
        ForeignKey(
            entity = StaffEntity::class,
            parentColumns = ["id"],
            childColumns = ["staffId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["staffId"]),
        Index(value = ["startDate", "rejoinDate"])
    ]
)
data class VacationPeriodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val staffId: Long,
    val startDate: LocalDate,
    val rejoinDate: LocalDate? = null,
    val notes: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "advance_entries",
    foreignKeys = [
        ForeignKey(
            entity = StaffEntity::class,
            parentColumns = ["id"],
            childColumns = ["staffId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["staffId", "date"])
    ]
)
data class AdvanceEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val staffId: Long,
    val date: LocalDate,
    val amountMinor: Long,
    val notes: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "overtime_entries",
    foreignKeys = [
        ForeignKey(
            entity = StaffEntity::class,
            parentColumns = ["id"],
            childColumns = ["staffId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["staffId", "date"])
    ]
)
data class OvertimeEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val staffId: Long,
    val date: LocalDate,
    val otMinutes: Int,
    val notes: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)
