package de.martin.trainingsplan.platform

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.platform.alarm.AlarmCoordinator
import de.martin.trainingsplan.platform.notify.NotificationChannels
import javax.inject.Inject
import javax.inject.Singleton

/** /PF2420/ Ampelstatus für den Zuverlässigkeits-Screen und die Banner in Heute (/PF2330/). */
data class Reliability(
    val notificationsEnabled: Boolean,
    val exactAlarmsAllowed: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val setsChannelEnabled: Boolean,
    val manufacturer: String,
    val needsNotificationPermission: Boolean,
)

@Singleton
class ReliabilityChecker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val alarms: AlarmCoordinator,
) {
    fun check(): Reliability {
        val nm = NotificationManagerCompat.from(context)
        val channelOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(NotificationChannels.SETS)
                ?.importance != NotificationManager.IMPORTANCE_NONE
        } else {
            true
        }
        val pm = context.getSystemService(PowerManager::class.java)
        return Reliability(
            notificationsEnabled = nm.areNotificationsEnabled(),
            exactAlarmsAllowed = alarms.canScheduleExact(),
            batteryOptimizationIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false,
            setsChannelEnabled = channelOk,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            needsNotificationPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        )
    }

    // Sprünge in die System-Einstellungen (kein Internet, nur Systemdialoge).
    fun notificationSettingsIntent(): Intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        appDetailsIntent()
    }

    fun exactAlarmIntent(): Intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
    } else {
        appDetailsIntent()
    }

    /** /PF2410/ ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS (Sideload, /PF2610/). */
    @android.annotation.SuppressLint("BatteryLife")
    fun batteryIntent(): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))

    fun appDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
}
