package com.example.cleanoutfridge.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ExpiryNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notificationId = intent.getIntExtra(
            ExpiryNotificationScheduler.EXTRA_NOTIFICATION_ID,
            System.currentTimeMillis().toInt(),
        )
        val title = intent.getStringExtra(ExpiryNotificationScheduler.EXTRA_TITLE) ?: "유통기한 임박"
        val content = intent.getStringExtra(ExpiryNotificationScheduler.EXTRA_CONTENT)
            ?: "냉장고 식재료의 유통기한을 확인해주세요."

        ExpiryNotificationScheduler.showNotificationNow(
            context = context,
            notificationId = notificationId,
            title = title,
            content = content,
        )
    }
}
