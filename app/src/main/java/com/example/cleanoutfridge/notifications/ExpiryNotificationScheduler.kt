package com.example.cleanoutfridge.notifications

import android.Manifest
import android.app.AlarmManager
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
import com.example.cleanoutfridge.MainActivity
import com.example.cleanoutfridge.R
import com.example.cleanoutfridge.model.FoodItem
import com.example.cleanoutfridge.model.normalizeIsoDate
import java.time.LocalDate
import java.time.ZoneId

data class ScheduledTrigger(
    val requestCode: Int,
    val triggerAtMillis: Long,
    val title: String,
    val content: String,
)

object ExpiryNotificationScheduler {
    const val CHANNEL_ID = "expiry_alerts"
    const val EXTRA_NOTIFICATION_ID = "notification_id"
    const val EXTRA_TITLE = "title"
    const val EXTRA_CONTENT = "content"
    const val EXTRA_OPEN_NOTIFICATIONS = "open_notifications"

    /** Pure calculation for future D-3 / D-1 / D-0 notification triggers, testable on the JVM. */
    fun computeItemTriggers(
        itemId: String,
        itemName: String,
        expiryIso: String,
        notifyHour: Int,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        daysBeforeList: List<Int> = listOf(3, 1, 0),
    ): List<ScheduledTrigger> {
        val normalized = normalizeIsoDate(expiryIso) ?: return emptyList()
        val expiryDate = runCatching { LocalDate.parse(normalized) }.getOrNull() ?: return emptyList()
        val hour = notifyHour.coerceIn(0, 23)
        val displayName = itemName.ifBlank { "식재료" }

        return daysBeforeList.mapNotNull { daysBefore ->
            val triggerAtMillis = expiryDate
                .minusDays(daysBefore.toLong())
                .atTime(hour, 0)
                .atZone(zoneId)
                .toInstant()
                .toEpochMilli()
            if (triggerAtMillis <= nowMillis) return@mapNotNull null

            val title = if (daysBefore == 0) "$displayName 오늘 유통기한 만료" else "$displayName 유통기한 임박"
            val content = if (daysBefore == 0) {
                "${displayName}의 유통기한이 오늘까지예요."
            } else {
                "${displayName}의 유통기한이 ${daysBefore}일 남았습니다."
            }
            val requestCode = ((itemId.hashCode() * 31) + daysBefore) and 0x7FFFFFFF
            ScheduledTrigger(
                requestCode = requestCode,
                triggerAtMillis = triggerAtMillis,
                title = title,
                content = content,
            )
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "유통기한 알림",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "냉장고 식재료 유통기한 임박 및 만료 알림"
        }
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun syncForItems(context: Context, items: List<FoodItem>) {
        val appContext = context.applicationContext
        ensureChannel(appContext)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        // Cancel previously scheduled alarms before writing the current set so deleted/edited items don't linger.
        val previousCodes = NotificationSettings.getScheduledRequestCodes(appContext)
        previousCodes.forEach { code ->
            val cancelIntent = Intent(appContext, ExpiryNotificationReceiver::class.java)
            val existing = PendingIntent.getBroadcast(
                appContext,
                code,
                cancelIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (existing != null) {
                alarmManager.cancel(existing)
                existing.cancel()
            }
        }

        val notifyHour = NotificationSettings.getNotifyHour(appContext)
        val nowMillis = System.currentTimeMillis()
        val newCodes = mutableSetOf<Int>()

        items.forEach { item ->
            val triggers = computeItemTriggers(
                itemId = item.id,
                itemName = item.name,
                expiryIso = item.expiryDate,
                notifyHour = notifyHour,
                nowMillis = nowMillis,
            )
            triggers.forEach { trigger ->
                val intent = Intent(appContext, ExpiryNotificationReceiver::class.java).apply {
                    putExtra(EXTRA_NOTIFICATION_ID, trigger.requestCode)
                    putExtra(EXTRA_TITLE, trigger.title)
                    putExtra(EXTRA_CONTENT, trigger.content)
                }
                val pending = PendingIntent.getBroadcast(
                    appContext,
                    trigger.requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                runCatching {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        trigger.triggerAtMillis,
                        pending,
                    )
                    newCodes.add(trigger.requestCode)
                }
            }
        }

        NotificationSettings.setScheduledRequestCodes(appContext, newCodes)
    }

    fun showNotificationNow(
        context: Context,
        notificationId: Int,
        title: String,
        content: String,
    ) {
        val appContext = context.applicationContext
        ensureChannel(appContext)
        if (!hasNotificationPermission(appContext)) return

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_NOTIFICATIONS, true)
        }
        val contentPending = PendingIntent.getActivity(
            appContext,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(content)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(contentPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext).notify(notificationId, notification)
        }
    }
}
