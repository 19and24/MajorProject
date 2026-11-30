package com.example.cleanoutfridge

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.example.cleanoutfridge.notifications.ExpiryNotificationScheduler
import com.example.cleanoutfridge.ui.CleanOutFridgeApp
import com.example.cleanoutfridge.ui.theme.CleanOutFridgeTheme

class MainActivity : ComponentActivity() {
    private var openNotificationsSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        handleNotificationIntent(intent)
        setContent {
            CleanOutFridgeTheme {
                CleanOutFridgeApp(openNotificationsSignal = openNotificationsSignal)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(ExpiryNotificationScheduler.EXTRA_OPEN_NOTIFICATIONS, false) == true) {
            intent.removeExtra(ExpiryNotificationScheduler.EXTRA_OPEN_NOTIFICATIONS)
            openNotificationsSignal++
        }
    }
}
