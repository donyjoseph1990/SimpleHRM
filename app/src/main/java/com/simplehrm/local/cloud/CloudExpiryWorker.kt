package com.simplehrm.local.cloud

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.simplehrm.local.MainActivity
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

object CloudExpiryNotifier {
    const val CHANNEL_ID = "simplehrm_cloud_doc_expiry"
    const val PREFS = "simplehrm_expiry_alerts"
    private const val WORK_NAME = "simplehrm_cloud_expiry_work"
    private const val NOTIF_ID = 7101

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Document Expiry Alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Alerts for expired and upcoming expiring documents"
                }
            )
        }
    }

    fun schedule(context: Context, replace: Boolean = false) {
        ensureChannel(context)
        val req = PeriodicWorkRequestBuilder<CloudExpiryWorker>(6L, TimeUnit.HOURS).build()
        val policy = if (replace) ExistingPeriodicWorkPolicy.REPLACE else ExistingPeriodicWorkPolicy.KEEP
        runCatching { WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(WORK_NAME, policy, req) }
    }

    suspend fun checkAndNotify(
        context: Context,
        force: Boolean = false,
        dataOverride: CloudSyncData? = null,
        sendSampleIfEmpty: Boolean = false
    ): String {
        ensureChannel(context)
        if (!hasPermission(context)) return "Notification permission is disabled."
        val data = dataOverride ?: run {
            val store = SessionStore(context)
            val ses = store.load() ?: return "Not signed in."
            when (val r = CloudApi.sync(ses)) {
                is ApiResult.Ok -> { store.saveCache(r.data.second); r.data.first }
                is ApiResult.Err -> store.loadCache()?.let { CloudApi.parseCachedSync(it, ses) } ?: return "No cached data to check."
            }
        }
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = LocalDate.now()
        val todayStr = today.toString()
        if (!force) {
            if (prefs.getString("last_daily_alert", null) == todayStr) return "Already alerted today."
            val target = LocalTime.of(data.company.notificationHour.coerceIn(0, 23), data.company.notificationMinute.coerceIn(0, 59))
            if (LocalTime.now().isBefore(target)) return "Scheduled for $target."
        }
        val urgent = data.documents.mapNotNull { doc ->
            val exp = CloudPayroll.parseDate(doc.expiryDate) ?: return@mapNotNull null
            val days = ChronoUnit.DAYS.between(today, exp)
            if (days <= 30L) doc to days else null
        }.sortedBy { it.second }

        if (urgent.isEmpty()) {
            if (force && sendSampleIfEmpty) {
                post(context, "Simple HRM Alerts Active", "No documents are expiring within 30 days. Daily checks are enabled.")
                return "Test alert sent (0 expiring docs)."
            }
            return "No documents expired or expiring within 30 days."
        }
        val title = if (urgent.size == 1) "1 Document Needs Attention" else "${urgent.size} Documents Need Attention"
        val body = buildString {
            urgent.take(8).forEach { (d, days) ->
                val owner = when (d.ownerType) {
                    "STAFF" -> data.staff.firstOrNull { it.id == d.ownerId }?.fullName ?: "Team"
                    "VEHICLE" -> data.vehicles.firstOrNull { it.id == d.ownerId }?.let { "${it.vehicleName}${it.plateNumber}" } ?: "Vehicle"
                    else -> data.company.companyName
                }
                val status = when {
                    days < 0L -> "Expired ${-days}d ago"
                    days == 0L -> "Expires today"
                    else -> "${days}d left"
                }
                appendLine("• ${d.title} ($owner):$status")
            }
            if (urgent.size > 8) append("+${urgent.size - 8} more")
        }.trim()
        post(context, title, body)
        if (!force) prefs.edit().putString("last_daily_alert", todayStr).apply()
        return "Alert sent for ${urgent.size} document(s)."
    }

    private fun post(context: Context, title: String, body: String) {
        if (!hasPermission(context)) return
        val pi = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try { NotificationManagerCompat.from(context).notify(NOTIF_ID, n) } catch (_: SecurityException) { }
    }
}

class CloudExpiryWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        CloudExpiryNotifier.checkAndNotify(applicationContext, force = false)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
