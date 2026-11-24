package de.martin.trainingsplan.ui.components

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.settings.SettingGroup
import de.martin.trainingsplan.domain.settings.SettingKey
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * /PF2150/ /PF4140/ Textauflösung: Eingebaute Texte stehen in der DB als `res:<name>` und werden hier
 * aus den Ressourcen gelesen; vom Nutzer angelegte Texte erscheinen als Klartext.
 * Ressourcen, die nur dynamisch gelesen werden, sind in res/raw/keep.xml vor dem Shrinker geschützt.
 */
object TextResolver {
    private const val PREFIX = "res:"
    val GERMAN: Locale = Locale.GERMANY

    @SuppressLint("DiscouragedApi")
    fun byName(context: Context, name: String): String? {
        val id = context.resources.getIdentifier(name, "string", context.packageName)
        return if (id != 0) context.getString(id) else null
    }

    fun resolve(context: Context, raw: String?): String {
        if (raw == null) return ""
        if (!raw.startsWith(PREFIX)) return raw
        return byName(context, raw.removePrefix(PREFIX)) ?: raw.removePrefix(PREFIX)
    }

    fun settingResName(key: SettingKey<*>) = "setting_" + key.key.lowercase(Locale.ROOT).replace('.', '_')

    fun optionResName(value: Enum<*>) =
        "opt_" + value.declaringJavaClass.simpleName.lowercase(Locale.ROOT) + "_" + value.name.lowercase(Locale.ROOT)

    fun groupResName(group: SettingGroup) = "group_" + group.name.lowercase(Locale.ROOT)
}

@Composable
fun builtinText(raw: String?): String = TextResolver.resolve(LocalContext.current, raw)

@Composable
fun settingLabel(key: SettingKey<*>): String =
    TextResolver.byName(LocalContext.current, TextResolver.settingResName(key)) ?: key.key

@Composable
fun optionLabel(value: Enum<*>): String =
    TextResolver.byName(LocalContext.current, TextResolver.optionResName(value)) ?: value.name

@Composable
fun groupLabel(group: SettingGroup): String =
    TextResolver.byName(LocalContext.current, TextResolver.groupResName(group)) ?: group.name

/** Tagestyp immer zusätzlich als Text (/PF6020/). */
@Composable
fun dayTypeLabel(type: DayType): String = stringResource(
    when (type) {
        DayType.HEAVY -> R.string.daytype_heavy
        DayType.MEDIUM -> R.string.daytype_medium
        DayType.LIGHT -> R.string.daytype_light
        DayType.REST -> R.string.daytype_rest
    },
)

@Composable
fun weekdayLabel(dow: DayOfWeek): String = stringResource(
    when (dow) {
        DayOfWeek.MONDAY -> R.string.weekday_mon
        DayOfWeek.TUESDAY -> R.string.weekday_tue
        DayOfWeek.WEDNESDAY -> R.string.weekday_wed
        DayOfWeek.THURSDAY -> R.string.weekday_thu
        DayOfWeek.FRIDAY -> R.string.weekday_fri
        DayOfWeek.SATURDAY -> R.string.weekday_sat
        DayOfWeek.SUNDAY -> R.string.weekday_sun
    },
)

object Formats {
    val date: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", TextResolver.GERMAN)
    val shortDate: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.", TextResolver.GERMAN)
    val time: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", TextResolver.GERMAN)

    fun date(d: LocalDate): String = date.format(d)
    fun shortDate(d: LocalDate): String = shortDate.format(d)
    fun time(i: Instant, zone: ZoneId): String = time.format(i.atZone(zone))
    fun minutes(m: Int): String = "%02d:%02d".format(m / 60, m % 60)
    fun countdown(seconds: Long): String = "%02d:%02d".format(seconds / 60, seconds % 60)
}
