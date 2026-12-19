package com.simplehrm.local.cloud

import android.content.Context

class SessionStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("simplehrm_cloud_session", Context.MODE_PRIVATE)

    fun save(s: CloudSession) {
        prefs.edit()
            .putString("token", s.token)
            .putString("companyCode", s.companyCode)
            .putLong("userId", s.userId)
            .putString("role", s.role)
            .putString("identifier", s.identifier)
            .putString("displayName", s.displayName)
            .putLong("staffId", s.staffId ?: -1L)
            .apply()
    }

    fun load(): CloudSession? {
        val token = prefs.getString("token", null)?.takeIf { it.isNotBlank() } ?: return null
        val code = prefs.getString("companyCode", null) ?: return null
        val role = prefs.getString("role", null) ?: return null
        val sid = prefs.getLong("staffId", -1L)
        return CloudSession(
            token, code, prefs.getLong("userId", 0L), role,
            prefs.getString("identifier", "") ?: "",
            prefs.getString("displayName", "") ?: "",
            if (sid > 0L) sid else null
        )
    }

    fun saveCache(raw: String) { prefs.edit().putString("syncCache", raw).apply() }
    fun loadCache(): String? = prefs.getString("syncCache", null)
    fun clear() { prefs.edit().clear().apply() }
}
