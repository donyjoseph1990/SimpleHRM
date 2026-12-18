package com.simplehrm.local.worker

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
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.simplehrm.local.MainActivity
import com.simplehrm.local.R
import com.simplehrm.local.data.local.AppDatabase
import com.simplehrm.local.data.local.DocumentEntity
import com.simplehrm.local.data.local.DocumentOwnerType
import com.simplehrm.local.data.local.NotificationStage
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

class ExpiryNotificationWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        createNotificationChannel(applicationContext)

        if (!canPostNotifications(applicationContext)) {
            return Result.success()
        }

        return try {
            val db = AppDatabase.getInstance(applicationContext)
            val today = LocalDate.now()
            val dueDocs = db.documentDao().getDocumentsDueForCheck(today.plusDays(7))

            for (doc in dueDocs) {
                val expiryDate = doc.expiryDate ?: continue
                val ownerLabel = resolveActiveOwnerLabel(db, doc) ?: continue

                val daysLeft = ChronoUnit.DAYS.between(today, expiryDate)
                val sameExpiry = doc.lastNotifiedExpiryDate == expiryDate
                val currentStage = if (sameExpiry) doc.lastNotifiedStage else NotificationStage.NONE

                when {
                    daysLeft <= 0L && currentStage != NotificationStage.ON_EXPIRY -> {
                        val title = if (daysLeft == 0L) {
                            "Document Expires Today"
                        } else {
                            "Document Expired"
                        }
                        val body = if (daysLeft == 0L) {
                            "$ownerLabel • ${doc.title} expires today ($expiryDate)."
                        } else {
                            val overdueDays = -daysLeft
                            "$ownerLabel • ${doc.title} expired $overdueDays day(s) ago ($expiryDate)."
                        }
                        if (postNotification(doc.id, NotificationStage.ON_EXPIRY, title, body)) {
                            db.documentDao().markNotified(
                                id = doc.id,
                                stage = NotificationStage.ON_EXPIRY,
                                expiryDate = expiryDate
                            )
                        }
                    }

                    daysLeft in 1L..7L && currentStage == NotificationStage.NONE -> {
                        val dayText = if (daysLeft == 1L) "1 day" else "$daysLeft days"
                        val title = "Document Expiring Soon"
                        val body = "$ownerLabel • ${doc.title} expires in $dayText ($expiryDate)."
                        if (postNotification(doc.id, NotificationStage.WEEK_BEFORE, title, body)) {
                            db.documentDao().markNotified(
                                id = doc.id,
                                stage = NotificationStage.WEEK_BEFORE,
                                expiryDate = expiryDate
                            )
                        }
                    }
                }
            }

            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private suspend fun resolveActiveOwnerLabel(
        db: AppDatabase,
        doc: DocumentEntity
    ): String? {
        return when (doc.ownerType) {
            DocumentOwnerType.COMPANY -> "Company"
            DocumentOwnerType.VEHICLE -> {
                val vehicle = db.vehicleDao().getById(doc.ownerId) ?: return null
                if (vehicle.isArchived) return null
                "Vehicle: ${vehicle.vehicleName} (${vehicle.plateNumber})"
            }
            DocumentOwnerType.STAFF -> {
                val staff = db.staffDao().getById(doc.ownerId) ?: return null
                if (staff.isArchived) return null
                "Staff: ${staff.fullName}"
            }
        }
    }

    private fun postNotification(
        documentId: Long,
        stage: NotificationStage,
        title: String,
        body: String
    ): Boolean {
        if (!canPostNotifications(applicationContext)) return false

        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "docs")
        }
        val stageOffset = if (stage == NotificationStage.ON_EXPIRY) 1L else 0L
        val rawId = ((documentId * 2L) + stageOffset).toInt()
        val notificationId = if (rawId == 0) 1 else (rawId and 0x7FFFFFFF)

        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_doc)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(applicationContext).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    companion object {
        const val CHANNEL_ID = "document_expiry_alerts"
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        private const val UNIQUE_PERIODIC_WORK = "simple_hrm_daily_expiry_check"
        private const val UNIQUE_ONE_TIME_WORK = "simple_hrm_immediate_expiry_check"

        fun createNotificationChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Document Expiry Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts 7 days before expiry and on the expiry date for company, vehicle, and staff documents."
            }
            manager.createNotificationChannel(channel)
        }

        fun canPostNotifications(context: Context): Boolean {
            val hasRuntimePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            return hasRuntimePermission && NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        fun scheduleDailyCheck(context: Context, hour: Int = 9, minute: Int = 0) {
            val now = ZonedDateTime.now()
            var nextRun = now
                .withHour(hour.coerceIn(0, 23))
                .withMinute(minute.coerceIn(0, 59))
                .withSecond(0)
                .withNano(0)
            if (!nextRun.isAfter(now)) {
                nextRun = nextRun.plusDays(1)
            }
            val initialDelayMillis = Duration.between(now, nextRun).toMillis().coerceAtLeast(60_000L)

            val request = PeriodicWorkRequestBuilder<ExpiryNotificationWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(initialDelayMillis, TimeUnit.MILLISECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun runImmediateCheck(context: Context) {
            val request = OneTimeWorkRequestBuilder<ExpiryNotificationWorker>().build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_ONE_TIME_WORK,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
