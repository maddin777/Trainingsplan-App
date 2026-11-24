package de.martin.trainingsplan.platform.timer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import de.martin.trainingsplan.domain.settings.RestEndSignal
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.settings.VibrationMode
import javax.inject.Inject
import javax.inject.Singleton

/**
 * /PF6440/ Signale: Pausen-/Blockende nach /LE962/ (Ton und/oder Vibration), Lautstärke /LE954/,
 * Vibrationsmuster /LE952/ (kurz-lang: 200 an, 100 aus, 600 an); Vorwarnung als einfacher kurzer Ton.
 * Ton über `AudioAttributes.USAGE_ALARM` (Kanal `timer_alert` ist stumm, /PF6410/).
 */
@Singleton
class SignalPlayer @Inject constructor(@ApplicationContext private val context: Context) {

    fun end(s: Settings) {
        val mode = s[SettingsCatalog.signalRestEnd]
        if ((mode == RestEndSignal.SOUND || mode == RestEndSignal.BOTH) && s[SettingsCatalog.signalSound]) playSound(s)
        if ((mode == RestEndSignal.VIBRATION || mode == RestEndSignal.BOTH)) vibrate(s[SettingsCatalog.signalVibration])
    }

    fun preWarning(s: Settings) {
        if (s[SettingsCatalog.signalRestEnd] == RestEndSignal.NONE) return
        runCatching {
            val volume = (s[SettingsCatalog.signalVolume] ?: DEFAULT_VOLUME) * 10
            val tg = ToneGenerator(AudioManager.STREAM_ALARM, volume.coerceIn(10, 100))
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
            // M8: native Ressourcen nach dem Ton freigeben (vorher nie freigegeben).
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { tg.release() } }, 500)
        }
    }

    private fun playSound(s: Settings) = runCatching {
        val uri = s[SettingsCatalog.signalSoundUri]?.let(Uri::parse)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val ringtone = RingtoneManager.getRingtone(context, uri) ?: return@runCatching
        ringtone.audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val v = s[SettingsCatalog.signalVolume]
        if (v != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ringtone.volume = v / 10f
        ringtone.play()
    }

    private fun vibrate(mode: VibrationMode) = runCatching {
        if (mode == VibrationMode.OFF) return@runCatching
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        val pattern = if (mode == VibrationMode.SHORT_LONG) longArrayOf(0, 200, 100, 600) else longArrayOf(0, 500)
        vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    companion object {
        const val DEFAULT_VOLUME = 8
    }
}
