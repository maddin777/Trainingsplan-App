package de.martin.trainingsplan.ui.theme

import de.martin.trainingsplan.domain.settings.DayColorPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** /PF8150/ WCAG-Kontrast aller Tagestypfarben/Textfarben-Paare in allen Paletten und beiden Schemata. */
class DayColorsContrastTest {

    @Test
    fun textOnDayColorsReachesAA() {
        DayColorPalette.entries.forEach { p ->
            listOf(false, true).forEach { dark ->
                DayColors.palette(p, dark).all.forEach { bg ->
                    val c = DayColors.contrast(bg, DayColors.onColor(bg))
                    assertTrue("$p dark=$dark ${java.lang.Long.toHexString(bg)} Kontrast $c", c >= 4.5)
                }
            }
        }
    }

    @Test
    fun standardPaletteMatchesSpecification() {
        val p = DayColors.palette(DayColorPalette.STANDARD, false)
        assertEquals(listOf(0xFFD32F2F, 0xFFF57C00, 0xFF388E3C, 0xFF607D8B), p.all)
        val cb = DayColors.palette(DayColorPalette.COLORBLIND, false)
        assertEquals(listOf(0xFFD55E00, 0xFFE69F00, 0xFF009E73, 0xFF56B4E9), cb.all)
    }

    @Test
    fun contrastMath() {
        assertEquals(21.0, DayColors.contrast(DayColors.WHITE, DayColors.BLACK), 0.01)
        assertEquals(1.0, DayColors.contrast(0xFF777777, 0xFF777777), 0.0001)
    }
}
