package de.martin.trainingsplan.ui.theme

import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.settings.DayColorPalette
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * /PF6020/ Tagestypfarben als Design-Tokens (dayHeavy, dayMedium, dayLight, dayRest) in drei Paletten (/LE900/),
 * je helles und dunkles Schema (dunkel = aufgehellte Varianten). Werte als ARGB-Int, damit sie ohne Android
 * per JVM-Test geprüft werden können (/PF8150/). Text auf der Fläche: Schwarz oder Weiß, je nach höherem Kontrast.
 * Hinweis: make_plan.py lag nicht vor – Standardwerte aus dem Pflichtenheft übernommen.
 */
object DayColors {
    data class Palette(val heavy: Long, val medium: Long, val light: Long, val rest: Long) {
        fun of(type: DayType): Long = when (type) {
            DayType.HEAVY -> heavy
            DayType.MEDIUM -> medium
            DayType.LIGHT -> light
            DayType.REST -> rest
        }
        val all: List<Long> get() = listOf(heavy, medium, light, rest)
    }

    private val standardLight = Palette(0xFFD32F2F, 0xFFF57C00, 0xFF388E3C, 0xFF607D8B)
    private val standardDark = Palette(0xFFEF5350, 0xFFFFA726, 0xFF66BB6A, 0xFF90A4AE)
    private val colorblindLight = Palette(0xFFD55E00, 0xFFE69F00, 0xFF009E73, 0xFF56B4E9)
    private val colorblindDark = Palette(0xFFE8743B, 0xFFF0B840, 0xFF2EC4A0, 0xFF7DC8F0)
    private val contrastLight = Palette(0xFFB71C1C, 0xFFBF360C, 0xFF1B5E20, 0xFF37474F)
    private val contrastDark = Palette(0xFFFF8A80, 0xFFFFB74D, 0xFF81C784, 0xFFB0BEC5)

    fun palette(p: DayColorPalette, dark: Boolean): Palette = when (p) {
        DayColorPalette.STANDARD -> if (dark) standardDark else standardLight
        DayColorPalette.COLORBLIND -> if (dark) colorblindDark else colorblindLight
        DayColorPalette.HIGH_CONTRAST -> if (dark) contrastDark else contrastLight
    }

    const val WHITE = 0xFFFFFFFF
    const val BLACK = 0xFF000000

    /** Textfarbe mit dem höheren Kontrast (Weiß/Schwarz) auf `bg`. */
    fun onColor(bg: Long): Long = if (contrast(bg, WHITE) >= contrast(bg, BLACK)) WHITE else BLACK

    /** WCAG-Kontrastverhältnis zweier Farben. */
    fun contrast(a: Long, b: Long): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    fun luminance(argb: Long): Double {
        fun ch(shift: Int): Double {
            val c = ((argb shr shift) and 0xFF).toDouble() / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }
}
