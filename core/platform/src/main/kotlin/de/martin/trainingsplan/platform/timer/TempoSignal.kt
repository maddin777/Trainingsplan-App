package de.martin.trainingsplan.platform.timer

import android.media.AudioManager
import android.media.ToneGenerator
import de.martin.trainingsplan.domain.density.TempoCue
import de.martin.trainingsplan.domain.settings.Settings
import de.martin.trainingsplan.domain.settings.SettingsCatalog

/**
 * M8 /LE540/ Tempo-Signal per Ton: „runter" kurzer Ton, „unten" Doppelton, „hoch" langer Ton (Alarm-Lautstärke /LE954/).
 * Ein einziger, wiederverwendeter [ToneGenerator] (alle paar Sekunden über 15 Minuten – neue Instanzen würden die
 * nativen Audiospuren erschöpfen); [release] beim Beenden des Timer-Dienstes.
 */
class TempoSignal {
    private var tone: ToneGenerator? = null
    private var volume: Int = -1

    fun play(cue: TempoCue, s: Settings) {
        val v = ((s[SettingsCatalog.signalVolume] ?: SignalPlayer.DEFAULT_VOLUME) * 10).coerceIn(10, 100)
        if (tone == null || v != volume) {
            release()
            tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, v) }.getOrNull()
            volume = v
        }
        val g = tone ?: return
        runCatching {
            when (cue) {
                TempoCue.DOWN -> g.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
                TempoCue.BOTTOM -> g.startTone(ToneGenerator.TONE_PROP_BEEP2, 250)
                TempoCue.UP -> g.startTone(ToneGenerator.TONE_PROP_ACK, 400)
            }
        }
    }

    fun release() {
        runCatching { tone?.release() }
        tone = null
    }
}
