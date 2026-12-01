package com.example.pawberry

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.pawberry.notifications.ReminderScheduler
import com.example.pawberry.ui.theme.PawBerryTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val openedReminderId = MutableStateFlow<String?>(null)
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Notifications stay silent if the user declines. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        publishOpenedReminder(intent)
        requestNotificationPermission()
        requestExactAlarmAccess()
        enableEdgeToEdge()
        setContent {
            PawBerryTheme {
                PawBerryApp(pendingReminderId = openedReminderId)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        publishOpenedReminder(intent)
    }

    private fun publishOpenedReminder(intent: Intent?) {
        openedReminderId.value = intent?.getStringExtra(ReminderScheduler.EXTRA_OPEN_REMINDER)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestExactAlarmAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val alarms = getSystemService(AlarmManager::class.java) ?: return
        if (alarms.canScheduleExactAlarms()) return
        val settings = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:$packageName")
        }
        try {
            startActivity(settings)
        } catch (_: Exception) {
            // The inexact alarm fallback still schedules the reminder.
        }
    }
}
