package com.simplehrm.local.cloud

import org.json.JSONArray
import org.json.JSONObject

internal object CloudParsers {
    fun auth(j: JSONObject): Pair<CloudSession, CloudCompany> {
        val u = j.getJSONObject("user")
        val c = company(j.getJSONObject("company"))
        val s = CloudSession(
            j.getString("token"), j.optString("companyCode", c.companyCode),
            u.optLong("id", 0L), u.optString("role", "STAFF"),
            u.optString("identifier", ""), u.optString("displayName", ""),
            u.longOrNull("staffId")
        )
        return s to c
    }

    fun sync(j: JSONObject, base: CloudSession): CloudSyncData {
        val u = j.optJSONObject("user")
        val c = company(j.getJSONObject("company"))
        val ses = if (u != null) CloudSession(
            base.token, c.companyCode, u.optLong("id", base.userId),
            u.optString("role", base.role), u.optString("identifier", base.identifier),
            u.optString("displayName", base.displayName), u.longOrNull("staffId")
        ) else base
        return CloudSyncData(
            j.optLong("serverTime", System.currentTimeMillis()), ses, c,
            j.optJSONArray("staff").mapObj(::staff),
            j.optJSONArray("vehicles").mapObj(::vehicle),
            j.optJSONArray("documents").mapObj(::document),
            j.optJSONArray("vacations").mapObj(::vacation),
            j.optJSONArray("advances").mapObj(::advance),
            j.optJSONArray("overtime").mapObj(::overtime),
            j.optJSONArray("leaveRequests").mapObj(::leave)
        )
    }

    fun company(j: JSONObject) = CloudCompany(
        j.optLong("id", 0L), j.optString("companyCode", ""),
        j.optString("companyName", "Simple HRM"), j.optString("currencyCode", "SAR"),
        j.optString("weeklyOffDay", "FRIDAY"), j.optString("dailyWageBasis", "ACTUAL_MONTH_DAYS"),
        j.optBoolean("otEnabled", false), j.optString("otMode", "MULTIPLIER"),
        j.optString("standardDailyHours", "8"), j.optString("otMultiplier", "1.5"),
        j.optLong("fixedOtHourlyMinor", 0L), j.optInt("notificationHour", 9),
        j.optInt("notificationMinute", 0), j.optLong("updatedAtMillis", 0L)
    )

    fun staff(j: JSONObject) = CloudStaff(
        j.optLong("id", 0L), j.optString("fullName", ""), j.optString("designation", "Staff"),
        j.strOrNull("employeeCode"), j.strOrNull("phone"), j.optString("joiningDate", ""),
        j.strOrNull("exitDate"), j.optLong("monthlySalaryMinor", 0L),
        j.optBoolean("isArchived", false), j.strOrNull("notes"),
        j.strOrNull("loginIdentifier"), j.optBoolean("loginActive", false),
        j.optLong("createdAtMillis", 0L)
    )

    fun vehicle(j: JSONObject) = CloudVehicle(
        j.optLong("id", 0L), j.optString("vehicleName", ""), j.optString("plateNumber", ""),
        j.intOrNull("modelYear"), j.longOrNull("assignedStaffId"),
        j.optBoolean("isArchived", false), j.strOrNull("notes"), j.optLong("createdAtMillis", 0L)
    )

    fun document(j: JSONObject) = CloudDocument(
        j.optLong("id", 0L), j.optString("ownerType", "STAFF"), j.optLong("ownerId", 0L),
        j.optString("title", ""), j.strOrNull("documentNumber"),
        j.strOrNull("originalFileName"), j.strOrNull("mimeType"),
        j.strOrNull("issueDate"), j.strOrNull("expiryDate"), j.strOrNull("notes"),
        j.optLong("createdAtMillis", 0L), j.optLong("updatedAtMillis", 0L)
    )

    fun vacation(j: JSONObject) = CloudVacation(
        j.optLong("id", 0L), j.optLong("staffId", 0L), j.optString("startDate", ""),
        j.strOrNull("rejoinDate"), j.strOrNull("notes"), j.optLong("createdAtMillis", 0L)
    )

    fun advance(j: JSONObject) = CloudAdvance(
        j.optLong("id", 0L), j.optLong("staffId", 0L), j.optString("date", ""),
        j.optLong("amountMinor", 0L), j.strOrNull("notes"), j.optLong("createdAtMillis", 0L)
    )

    fun overtime(j: JSONObject) = CloudOvertime(
        j.optLong("id", 0L), j.optLong("staffId", 0L), j.optString("date", ""),
        j.optInt("otMinutes", 0), j.strOrNull("notes"), j.optLong("createdAtMillis", 0L)
    )

    fun leave(j: JSONObject) = CloudLeaveRequest(
        j.optLong("id", 0L), j.optLong("staffId", 0L), j.optString("startDate", ""),
        j.strOrNull("rejoinDate"), j.strOrNull("notes"), j.optString("status", "PENDING"),
        j.strOrNull("adminNote"), j.optLong("createdAtMillis", 0L), j.optLong("updatedAtMillis", 0L)
    )

    private fun JSONObject.strOrNull(k: String): String? =
        if (!has(k) || isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
    private fun JSONObject.longOrNull(k: String): Long? =
        if (!has(k) || isNull(k)) null else optLong(k)
    private fun JSONObject.intOrNull(k: String): Int? =
        if (!has(k) || isNull(k)) null else optInt(k)
    private inline fun <T> JSONArray?.mapObj(fn: (JSONObject) -> T): List<T> {
        if (this == null) return emptyList()
        return List(length()) { i -> optJSONObject(i)?.let(fn) }.filterNotNull()
    }
}
