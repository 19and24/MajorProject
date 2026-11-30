package com.example.cleanoutfridge.notifications

import android.content.Context

object NotificationSettings {
    private const val PREFS_NAME = "cleanout_notification_prefs"
    private const val KEY_NOTIFY_HOUR = "notify_hour"
    private const val KEY_PROMPT_SHOWN = "permission_prompt_shown"
    private const val KEY_SCHEDULED_CODES = "scheduled_request_codes"

    const val DEFAULT_NOTIFY_HOUR = 9
    val NOTIFY_HOUR_PRESETS = listOf(8, 9, 12, 18, 21)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getNotifyHour(context: Context): Int =
        prefs(context).getInt(KEY_NOTIFY_HOUR, DEFAULT_NOTIFY_HOUR).coerceIn(0, 23)

    fun setNotifyHour(context: Context, hour: Int) {
        prefs(context).edit().putInt(KEY_NOTIFY_HOUR, hour.coerceIn(0, 23)).apply()
    }

    fun wasPermissionPromptShown(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PROMPT_SHOWN, false)

    fun markPermissionPromptShown(context: Context) {
        prefs(context).edit().putBoolean(KEY_PROMPT_SHOWN, true).apply()
    }

    fun getScheduledRequestCodes(context: Context): Set<Int> =
        prefs(context).getStringSet(KEY_SCHEDULED_CODES, emptySet())
            ?.mapNotNull { it.toIntOrNull() }
            ?.toSet()
            ?: emptySet()

    fun setScheduledRequestCodes(context: Context, codes: Set<Int>) {
        prefs(context).edit()
            .putStringSet(KEY_SCHEDULED_CODES, codes.map { it.toString() }.toSet())
            .apply()
    }

    fun formatNotifyHour(hour: Int): String {
        val h = hour.coerceIn(0, 23)
        return when {
            h == 0 -> "오전 12시"
            h < 12 -> "오전 ${h}시"
            h == 12 -> "오후 12시"
            else -> "오후 ${h - 12}시"
        }
    }
}
