package de.martin.trainingsplan.domain.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Einstellungsgruppen G01–G14 = Lastenheft 7.1–7.14 (/PF7002/), plus interne Werte. */
enum class SettingGroup(val code: String) {
    WEEK_PLAN("G01"),
    APPOINTMENTS("G02"),
    SET_SIZE("G03"),
    GTG("G04"),
    LADDER("G05"),
    DENSITY("G06"),
    SHOCK("G07"),
    PROGRESSION("G08"),
    DELOAD("G09"),
    ASSESSMENT_WARNINGS("G10"),
    DISPLAY("G11"),
    DATA("G12"),
    REMINDERS("G13"),
    ACTIVITIES("G14"),
    INTERNAL("--"),
}

/** Ergebnis einer Dekodierung; trennt „Wert ist null" von „nicht dekodierbar". */
class Decoded<out T>(val value: T)

/**
 * /PF7001/ Typisierter Einstellungsschlüssel: Schlüssel, Gruppe, Default, Validierung, Suchbegriffe.
 * Werte werden JSON-kodiert in `app_setting.value` gespeichert. Lesen liefert immer einen gültigen Wert
 * (fehlend/ungültig → Default).
 */
sealed class SettingKey<T>(
    val key: String,
    val group: SettingGroup,
    val default: T,
    /** Lastenheft-ID, z. B. "LE210" (leer bei internen Werten). */
    val leId: String,
    val searchTerms: List<String> = emptyList(),
) {
    val internal: Boolean get() = group == SettingGroup.INTERNAL

    abstract fun validate(value: T): Boolean
    abstract fun encode(value: T): JsonElement
    protected abstract fun decodeElement(element: JsonElement): Decoded<T>?

    fun encodeToString(value: T): String = encode(value).toString()

    /** Dekodiert und validiert; `null` = fehlend oder ungültig (Aufrufer fällt auf Default zurück). */
    fun decodeOrNull(raw: String?): Decoded<T>? {
        if (raw == null) return null
        val parsed = runCatching { decodeElement(Json.parseToJsonElement(raw)) }.getOrNull() ?: return null
        return parsed.takeIf { validate(it.value) }
    }

    fun decode(raw: String?): T {
        val decoded = decodeOrNull(raw)
        return if (decoded != null) decoded.value else default
    }

    /** Wert aus beliebigem Objekt prüfen (für generische UI-Editoren). */
    @Suppress("UNCHECKED_CAST")
    fun validateAny(value: Any?): Boolean = runCatching { validate(value as T) }.getOrDefault(false)

    @Suppress("UNCHECKED_CAST")
    fun encodeAny(value: Any?): String = encodeToString(value as T)

    override fun toString(): String = key
}

class BoolKey(key: String, group: SettingGroup, default: Boolean, leId: String, search: List<String> = emptyList()) :
    SettingKey<Boolean>(key, group, default, leId, search) {
    override fun validate(value: Boolean) = true
    override fun encode(value: Boolean): JsonElement = JsonPrimitive(value)
    override fun decodeElement(element: JsonElement) = element.jsonPrimitive.booleanOrNull?.let { Decoded(it) }
}

class IntKey(
    key: String,
    group: SettingGroup,
    default: Int,
    leId: String,
    val range: IntRange,
    val step: Int = 1,
    /** Einheit für die Anzeige: "min", "s", "%", "cm", "d" oder leer. */
    val unit: String = "",
    search: List<String> = emptyList(),
) : SettingKey<Int>(key, group, default, leId, search) {
    override fun validate(value: Int) = value in range && (value - range.first) % step == 0
    override fun encode(value: Int): JsonElement = JsonPrimitive(value)
    override fun decodeElement(element: JsonElement) = element.jsonPrimitive.intOrNull?.let { Decoded(it) }
}

/** Ganzzahl oder NULL (= „aus" bzw. „berechnet"/„System"). */
class NullableIntKey(
    key: String,
    group: SettingGroup,
    default: Int?,
    leId: String,
    val range: IntRange,
    val step: Int = 1,
    val unit: String = "",
    search: List<String> = emptyList(),
) : SettingKey<Int?>(key, group, default, leId, search) {
    override fun validate(value: Int?) = value == null || (value in range && (value - range.first) % step == 0)
    override fun encode(value: Int?): JsonElement = value?.let { JsonPrimitive(it) } ?: JsonNull
    override fun decodeElement(element: JsonElement): Decoded<Int?>? =
        if (element is JsonNull) Decoded(null) else element.jsonPrimitive.intOrNull?.let { Decoded(it) }
}

/** Uhrzeit als Minuten seit Mitternacht (0–1439). */
class TimeKey(key: String, group: SettingGroup, default: Int, leId: String, search: List<String> = emptyList()) :
    SettingKey<Int>(key, group, default, leId, search) {
    override fun validate(value: Int) = value in 0..1439
    override fun encode(value: Int): JsonElement = JsonPrimitive(value)
    override fun decodeElement(element: JsonElement) = element.jsonPrimitive.intOrNull?.let { Decoded(it) }
}

class EnumKey<E : Enum<E>>(
    key: String,
    group: SettingGroup,
    default: E,
    leId: String,
    val options: List<E>,
    search: List<String> = emptyList(),
) : SettingKey<E>(key, group, default, leId, search) {
    override fun validate(value: E) = value in options
    override fun encode(value: E): JsonElement = JsonPrimitive(value.name)
    override fun decodeElement(element: JsonElement) =
        element.jsonPrimitive.contentOrNull?.let { name -> options.firstOrNull { it.name == name } }?.let { Decoded(it) }
}

class EnumSetKey<E : Enum<E>>(
    key: String,
    group: SettingGroup,
    default: Set<E>,
    leId: String,
    val options: List<E>,
    search: List<String> = emptyList(),
) : SettingKey<Set<E>>(key, group, default, leId, search) {
    override fun validate(value: Set<E>) = options.containsAll(value)
    override fun encode(value: Set<E>): JsonElement =
        JsonArray(options.filter { it in value }.map { JsonPrimitive(it.name) })

    override fun decodeElement(element: JsonElement): Decoded<Set<E>>? {
        val arr = element as? JsonArray ?: return null
        val values = arr.map { el ->
            val n = el.jsonPrimitive.contentOrNull ?: return null
            options.firstOrNull { it.name == n } ?: return null
        }
        return Decoded(values.toSet())
    }
}

class StringKey(
    key: String, group: SettingGroup, default: String?, leId: String, search: List<String> = emptyList(), val maxLength: Int = 2000,
) : SettingKey<String?>(key, group, default, leId, search) {
    override fun validate(value: String?) = value == null || value.length <= maxLength
    override fun encode(value: String?): JsonElement = value?.let { JsonPrimitive(it) } ?: JsonNull
    override fun decodeElement(element: JsonElement): Decoded<String?>? =
        if (element is JsonNull) Decoded(null) else element.jsonPrimitive.contentOrNull?.let { Decoded(it) }
}

/** Zeitpunkt (Epoch-ms) oder null – nur für interne Werte. */
class InstantKey(key: String, group: SettingGroup = SettingGroup.INTERNAL) :
    SettingKey<Long?>(key, group, null, "") {
    override fun validate(value: Long?) = value == null || value >= 0
    override fun encode(value: Long?): JsonElement = value?.let { JsonPrimitive(it) } ?: JsonNull
    override fun decodeElement(element: JsonElement): Decoded<Long?>? =
        if (element is JsonNull) Decoded(null) else element.jsonPrimitive.longOrNull?.let { Decoded(it) }
}

/** /PF7995/ Wiedereinstiegs-Stufe. */
@Serializable
data class ReentryTier(val maxDays: Int?, val pct: Int, val maxTest: Boolean)

class ReentryTiersKey(key: String, group: SettingGroup, default: List<ReentryTier>, leId: String) :
    SettingKey<List<ReentryTier>>(key, group, default, leId) {
    private val serializer = ListSerializer(ReentryTier.serializer())

    override fun validate(value: List<ReentryTier>): Boolean {
        if (value.isEmpty() || value.last().maxDays != null) return false
        if (value.any { it.pct !in 25..100 }) return false
        val thresholds = value.dropLast(1).map { it.maxDays ?: return false }
        return thresholds.zipWithNext().all { (a, b) -> a < b } && thresholds.all { it >= 0 }
    }

    override fun encode(value: List<ReentryTier>): JsonElement = Json.encodeToJsonElement(serializer, value)
    override fun decodeElement(element: JsonElement) = Decoded(Json.decodeFromJsonElement(serializer, element))
}
