package de.martin.trainingsplan.platform.notify

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import de.martin.trainingsplan.platform.R

/**
 * /PF6410/ Kanäle, beim App-Start idempotent angelegt: `sets` (HIGH, Standardton), `timer_ongoing` (LOW, stumm),
 * `timer_alert` (HIGH, ohne Kanalton – Ton/Vibration spielt die App), `hints` (DEFAULT), `activities` (DEFAULT).
 */
object NotificationChannels {
    const val SETS = "sets"
    const val TIMER_ONGOING = "timer_ongoing"
    const val TIMER_ALERT = "timer_alert"
    const val HINTS = "hints"
    const val ACTIVITIES = "activities"

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        fun ch(id: String, name: Int, desc: Int, importance: Int, block: NotificationChannel.() -> Unit = {}) =
            NotificationChannel(id, context.getString(name), importance).apply {
                description = context.getString(desc)
                block()
            }
        nm.createNotificationChannels(
            listOf(
                ch(SETS, R.string.channel_sets, R.string.channel_sets_desc, NotificationManager.IMPORTANCE_HIGH),
                ch(TIMER_ONGOING, R.string.channel_timer_ongoing, R.string.channel_timer_ongoing_desc, NotificationManager.IMPORTANCE_LOW) {
                    setSound(null, null)
                    enableVibration(false)
                },
                ch(TIMER_ALERT, R.string.channel_timer_alert, R.string.channel_timer_alert_desc, NotificationManager.IMPORTANCE_HIGH) {
                    setSound(null, null)
                    enableVibration(false)
                },
                ch(HINTS, R.string.channel_hints, R.string.channel_hints_desc, NotificationManager.IMPORTANCE_DEFAULT),
                ch(ACTIVITIES, R.string.channel_activities, R.string.channel_activities_desc, NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }
}

/** Öffnet die App (Launcher-Activity) mit Sprungziel; die Plattform kennt die Activity-Klasse nicht. */
object AppIntents {
    const val EXTRA_OPEN = "de.martin.trainingsplan.OPEN"
    const val OPEN_GTG = "gtg"
    const val OPEN_TIMER = "timer"
    const val OPEN_TODAY = "today"
    const val OPEN_DATA = "data"

    // M7
    const val OPEN_REVIEW = "review"
    const val OPEN_MAXTEST = "maxtest"
    /** Mit Referenz: Fremdeinheit bearbeiten (`activity:<entryId>`). */
    const val OPEN_ACTIVITY = "activity"
    /** Mit Referenz: Technik-Check-Dialog in Verteilte Sätze (`techcheck:<exerciseId>`). */
    const val OPEN_TECHCHECK = "techcheck"

    // M8
    /** Mit Referenz: Schnellaktion „Heute: <Aktivitätsart>" aus einer dynamischen App-Verknüpfung (`quickactivity:<templateId>`). */
    const val OPEN_QUICK_ACTIVITY = "quickactivity"

    /** Ziel mit optionaler Referenz als „ziel:referenz". */
    fun target(target: String, ref: String?): String = if (ref == null) target else "$target:$ref"

    fun launch(context: Context, target: String): Intent =
        (context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent())
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_OPEN, target)

    fun pending(context: Context, target: String, requestCode: Int): PendingIntent = PendingIntent.getActivity(
        context, requestCode, launch(context, target), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Auflösung eingebauter Texte `res:<name>` aus den zusammengeführten App-Ressourcen (/PF4140/). */
object PlatformText {
    @SuppressLint("DiscouragedApi")
    fun resolve(context: Context, raw: String?): String {
        if (raw == null) return ""
        if (!raw.startsWith("res:")) return raw
        val name = raw.removePrefix("res:")
        val id = context.resources.getIdentifier(name, "string", context.packageName)
        return if (id != 0) context.getString(id) else name
    }
}
