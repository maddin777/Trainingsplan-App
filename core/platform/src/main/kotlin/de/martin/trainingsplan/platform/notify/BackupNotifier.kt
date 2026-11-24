package de.martin.trainingsplan.platform.notify

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.platform.R
import javax.inject.Inject
import javax.inject.Singleton

/** /PF6460/ /LE920/ Backup-Erinnerung (Kanal `hints`): „Zeit für ein Backup" · „Letzte Sicherung vor N Tagen." */
@Singleton
class BackupNotifier @Inject constructor(@ApplicationContext private val context: Context) {

    @SuppressLint("MissingPermission")
    fun post(daysSinceExport: Long?) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val text = if (daysSinceExport == null) {
            context.getString(R.string.notif_backup_never)
        } else {
            context.resources.getQuantityString(R.plurals.notif_backup_days, daysSinceExport.toInt(), daysSinceExport.toInt())
        }
        val open = AppIntents.pending(context, AppIntents.OPEN_DATA, REQUEST_CODE)
        val n = NotificationCompat.Builder(context, NotificationChannels.HINTS)
            .setSmallIcon(R.drawable.ic_stat_training)
            .setContentTitle(context.getString(R.string.notif_backup_title))
            .setContentText(text)
            .setContentIntent(open)
            .addAction(0, context.getString(R.string.notif_backup_action), open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        nm.notify(NOTIFICATION_ID, n)
    }

    companion object {
        const val NOTIFICATION_ID = 4001
        const val REQUEST_CODE = 4001
    }
}
