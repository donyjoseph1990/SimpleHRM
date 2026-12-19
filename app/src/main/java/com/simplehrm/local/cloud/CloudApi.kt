package com.simplehrm.local.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

object CloudApi {
    const val BASE_URL = "https://simplehrm-api.brieftoday.workers.dev"

    @Volatile
    var lastLatencyMs: Long = 0L

    suspend fun registerCompany(
        companyName: String, adminName: String, identifier: String,
        password: String, currencyCode: String = "SAR"
    ) = req("POST", "/api/auth/register-company", null, JSONObject()
        .put("companyName", companyName.trim())
        .put("adminName", adminName.trim().ifBlank { "Admin" })
        .put("identifier", identifier.trim())
        .put("password", password)
        .put("currencyCode", currencyCode), CloudParsers::auth)

    suspend fun login(companyCode: String, identifier: String, password: String) =
        req("POST", "/api/auth/login", null, JSONObject()
            .put("companyCode", companyCode.trim())
            .put("identifier", identifier.trim())
            .put("password", password), CloudParsers::auth)

    suspend fun logout(token: String) =
        req("POST", "/api/auth/logout", token, JSONObject()) { Unit }

    suspend fun deleteAccount(token: String) =
        req("DELETE", "/api/account", token, null) { Unit }

    suspend fun sync(session: CloudSession) =
        req("GET", "/api/sync", session.token, null) { j ->
            CloudParsers.sync(j, session) to j.toString()
        }

    suspend fun updateCompany(token: String, body: JSONObject) =
        req("PUT", "/api/company", token, body) { CloudParsers.company(it.getJSONObject("company")) }

    suspend fun saveStaff(token: String, id: Long?, body: JSONObject) =
        req(if (id == null) "POST" else "PUT", if (id == null) "/api/staff" else "/api/staff/$id",
            token, body) { CloudParsers.staff(it.getJSONObject("staff")) }

    suspend fun setStaffLogin(token: String, staffId: Long, identifier: String, pin: String?, active: Boolean) =
        req("POST", "/api/staff/$staffId/login", token, JSONObject().apply {
            put("identifier", identifier.trim())
            put("active", active)
            if (!pin.isNullOrBlank()) put("pin", pin)
        }) { Unit }

    suspend fun saveVehicle(token: String, id: Long?, body: JSONObject) =
        req(if (id == null) "POST" else "PUT", if (id == null) "/api/vehicles" else "/api/vehicles/$id",
            token, body) { CloudParsers.vehicle(it.getJSONObject("vehicle")) }

    suspend fun saveDocument(token: String, id: Long?, body: JSONObject) =
        req(if (id == null) "POST" else "PUT", if (id == null) "/api/documents" else "/api/documents/$id",
            token, body) { CloudParsers.document(it.getJSONObject("document")) }

    suspend fun deleteDocument(token: String, id: Long) =
        req("DELETE", "/api/documents/$id", token, null) { Unit }

    suspend fun addVacation(token: String, body: JSONObject) =
        req("POST", "/api/vacations", token, body) { CloudParsers.vacation(it.getJSONObject("vacation")) }

    suspend fun addAdvance(token: String, body: JSONObject) =
        req("POST", "/api/advances", token, body) { CloudParsers.advance(it.getJSONObject("advance")) }

    suspend fun addOvertime(token: String, body: JSONObject) =
        req("POST", "/api/overtime", token, body) { CloudParsers.overtime(it.getJSONObject("overtime")) }

    suspend fun submitLeave(token: String, startDate: String, rejoinDate: String?, notes: String?) =
        req("POST", "/api/leave-requests", token, JSONObject()
            .put("startDate", startDate.trim())
            .put("rejoinDate", rejoinDate?.trim()?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("notes", notes?.trim()?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        ) { CloudParsers.leave(it.getJSONObject("leaveRequest")) }

    suspend fun decideLeave(token: String, id: Long, status: String, adminNote: String?) =
        req("POST", "/api/leave-requests/$id/decision", token, JSONObject()
            .put("status", status)
            .put("adminNote", adminNote?.trim()?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        ) { CloudParsers.leave(it.getJSONObject("leaveRequest")) }

    suspend fun changePin(token: String, currentPin: String, newPin: String) =
        req("POST", "/api/staff/change-pin", token, JSONObject()
            .put("currentPin", currentPin).put("newPin", newPin)) { Unit }

    fun parseCachedSync(raw: String, base: CloudSession): CloudSyncData? =
        try { CloudParsers.sync(JSONObject(raw), base) } catch (_: Exception) { null }

    private suspend fun <T> req(
        method: String, path: String, token: String?, body: JSONObject?, parse: (JSONObject) -> T
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(BASE_URL + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10000
                readTimeout = 15000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Connection", "keep-alive")
                if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
                if (body != null && (method == "POST" || method == "PUT")) {
                    val bytes = body.toString().toByteArray(Charsets.UTF_8)
                    doOutput = true
                    setFixedLengthStreamingMode(bytes.size)
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    outputStream.use { it.write(bytes) }
                }
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = if (text.isNotBlank()) JSONObject(text) else JSONObject()
            if (code in 200..299 && json.optBoolean("ok", true)) ApiResult.Ok(parse(json))
            else ApiResult.Err(if (json.has("error") && !json.isNull("error")) json.optString("error") else "HTTP $code", code)
        } catch (_: SocketTimeoutException) {
            ApiResult.Err("Request timed out. Check internet & retry.")
        } catch (e: Exception) {
            ApiResult.Err(e.message ?: "Network error")
        } finally {
            lastLatencyMs = System.currentTimeMillis() - startMs
            conn?.disconnect()
        }
    }
}
