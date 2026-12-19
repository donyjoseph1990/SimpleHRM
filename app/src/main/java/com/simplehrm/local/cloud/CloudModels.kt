package com.simplehrm.local.cloud

data class CloudSession(
    val token: String,
    val companyCode: String,
    val userId: Long,
    val role: String,
    val identifier: String,
    val displayName: String,
    val staffId: Long?
) {
    val isAdmin: Boolean get() = role.equals("ADMIN", ignoreCase = true)
}

data class CloudCompany(
    val id: Long, val companyCode: String, val companyName: String,
    val currencyCode: String, val weeklyOffDay: String, val dailyWageBasis: String,
    val otEnabled: Boolean, val otMode: String, val standardDailyHours: String,
    val otMultiplier: String, val fixedOtHourlyMinor: Long,
    val notificationHour: Int, val notificationMinute: Int, val updatedAtMillis: Long
)

data class CloudStaff(
    val id: Long, val fullName: String, val designation: String,
    val employeeCode: String?, val phone: String?, val joiningDate: String,
    val exitDate: String?, val monthlySalaryMinor: Long, val isArchived: Boolean,
    val notes: String?, val loginIdentifier: String?, val loginActive: Boolean,
    val createdAtMillis: Long
)

data class CloudVehicle(
    val id: Long, val vehicleName: String, val plateNumber: String,
    val modelYear: Int?, val assignedStaffId: Long?, val isArchived: Boolean,
    val notes: String?, val createdAtMillis: Long
)

data class CloudDocument(
    val id: Long, val ownerType: String, val ownerId: Long, val title: String,
    val documentNumber: String?, val originalFileName: String?, val mimeType: String?,
    val issueDate: String?, val expiryDate: String?, val notes: String?,
    val createdAtMillis: Long, val updatedAtMillis: Long
)

data class CloudVacation(
    val id: Long, val staffId: Long, val startDate: String,
    val rejoinDate: String?, val notes: String?, val createdAtMillis: Long
)

data class CloudAdvance(
    val id: Long, val staffId: Long, val date: String,
    val amountMinor: Long, val notes: String?, val createdAtMillis: Long
)

data class CloudOvertime(
    val id: Long, val staffId: Long, val date: String,
    val otMinutes: Int, val notes: String?, val createdAtMillis: Long
)

data class CloudLeaveRequest(
    val id: Long, val staffId: Long, val startDate: String,
    val rejoinDate: String?, val notes: String?, val status: String,
    val adminNote: String?, val createdAtMillis: Long, val updatedAtMillis: Long
)

data class CloudSyncData(
    val serverTime: Long, val user: CloudSession, val company: CloudCompany,
    val staff: List<CloudStaff>, val vehicles: List<CloudVehicle>,
    val documents: List<CloudDocument>, val vacations: List<CloudVacation>,
    val advances: List<CloudAdvance>, val overtime: List<CloudOvertime>,
    val leaveRequests: List<CloudLeaveRequest>
)

sealed class ApiResult<out T> {
    data class Ok<T>(val data: T) : ApiResult<T>()
    data class Err(val message: String, val code: Int = 0) : ApiResult<Nothing>()
}
