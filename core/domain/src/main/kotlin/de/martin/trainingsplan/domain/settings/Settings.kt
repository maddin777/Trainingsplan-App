package de.martin.trainingsplan.domain.settings

/**
 * Unveränderlicher Schnappschuss aller skalaren Einstellungen (Rohwerte aus `app_setting`).
 * /PF7001/: `get` liefert immer einen gültigen Wert – fehlend/ungültig → Default.
 */
class Settings(private val raw: Map<String, String> = emptyMap()) {

    operator fun <T> get(key: SettingKey<T>): T = key.decode(raw[key.key])

    /** true, wenn für den Schlüssel ein gültiger, vom Default abweichender Wert gespeichert ist. */
    fun isCustomized(key: SettingKey<*>): Boolean = key.decodeOrNull(raw[key.key]) != null

    fun rawValues(): Map<String, String> = raw

    fun with(key: SettingKey<*>, value: Any?): Settings = Settings(raw + (key.key to key.encodeAny(value)))

    // ---- abgeleitete Werte mit feldübergreifenden Regeln ----

    /** /PF7325/: Mindestanzahl „Tag erfüllt" ist nie größer als das Satzziel. */
    val gtgMinSetsFulfilledEffective: Int
        get() = minOf(this[SettingsCatalog.gtgMinSetsFulfilled], this[SettingsCatalog.gtgTargetSets])

    /** /PF7420/: oberste Sprosse Ziehen im zulässigen Bereich der Variante. */
    val ladderPullTopRungEffective: Int
        get() {
            val variant = this[SettingsCatalog.ladderPullVariant]
            val v = this[SettingsCatalog.ladderPullTopRung]
            return if (v in SettingsCatalog.pullTopRungRange(variant)) v else SettingsCatalog.pullTopRungDefault(variant)
        }

    companion object {
        val DEFAULTS = Settings()
    }
}
