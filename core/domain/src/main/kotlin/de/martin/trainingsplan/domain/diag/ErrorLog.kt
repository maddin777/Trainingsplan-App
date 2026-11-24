package de.martin.trainingsplan.domain.diag

import de.martin.trainingsplan.domain.time.AppClock
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * /PF3070/ Lokales Fehlerprotokoll `logs/crash.txt` – kein Versand, keine Netzwerkzugriffe.
 *
 * - Höchstens [maxBytes] (Standard 256 KB) je Datei, rotierend: Wird die Grenze überschritten, wird `crash.txt` zu
 *   `crash.1.txt` (die vorherige Rotation wird ersetzt). Gesamtumfang damit ≤ 2 × 256 KB (Annahme, s. BAU-STATUS 56).
 * - Ein einzelner Eintrag wird auf [MAX_ENTRY_CHARS] Zeichen gekürzt (Stacktrace).
 * - Alle Zugriffe sind synchronisiert (Receiver, Pipeline, Hauptthread und Absturz-Handler schreiben parallel).
 * - Schreibfehler werden verschluckt: das Protokoll darf nie selbst einen Absturz auslösen.
 */
class ErrorLog(
    private val dir: File,
    private val clock: AppClock,
    private val maxBytes: Long = MAX_BYTES,
) {
    val file: File get() = File(dir, FILE_NAME)
    val rotated: File get() = File(dir, ROTATED_NAME)

    /** Schreibt einen Eintrag (Zeitpunkt, Art, Thread, Nachricht, Stacktrace). */
    fun log(kind: String, error: Throwable?, message: String? = null, thread: String? = null) {
        val entry = format(kind, error, message, thread)
        synchronized(LOCK) {
            runCatching {
                dir.mkdirs()
                val bytes = entry.toByteArray(Charsets.UTF_8).let { if (it.size > maxBytes) it.copyOf(maxBytes.toInt()) else it }
                val f = file
                if (f.exists() && f.length() + bytes.size > maxBytes) {
                    rotated.delete()
                    if (!f.renameTo(rotated)) f.delete()
                }
                f.appendBytes(bytes)
            }
        }
    }

    /** Inhalt beider Dateien (ältere zuerst) für Anzeige und Export. Leer, wenn nichts protokolliert wurde. */
    fun read(): String = synchronized(LOCK) {
        buildString {
            runCatching { if (rotated.exists()) append(rotated.readText(Charsets.UTF_8)) }
            runCatching { if (file.exists()) append(file.readText(Charsets.UTF_8)) }
        }
    }

    /** Anzahl Einträge (Zeilen, die mit dem Eintragskopf beginnen) über beide Dateien. */
    fun entryCount(): Int = read().lineSequence().count { it.startsWith(ENTRY_MARK) }

    fun sizeBytes(): Long = synchronized(LOCK) { (if (file.exists()) file.length() else 0L) + (if (rotated.exists()) rotated.length() else 0L) }

    fun clear() = synchronized(LOCK) {
        runCatching { file.delete() }
        runCatching { rotated.delete() }
        Unit
    }

    internal fun format(kind: String, error: Throwable?, message: String?, thread: String?): String {
        val ts = ZonedDateTime.ofInstant(clock.now(), clock.zone()).format(TS)
        val sb = StringBuilder()
        sb.append(ENTRY_MARK).append(' ').append(ts).append(" · ").append(kind)
        if (thread != null) sb.append(" · Thread ").append(thread)
        sb.append('\n')
        if (!message.isNullOrBlank()) sb.append(message).append('\n')
        if (error != null) {
            val sw = StringWriter()
            error.printStackTrace(PrintWriter(sw))
            sb.append(sw.toString())
        }
        var text = sb.toString()
        if (text.length > MAX_ENTRY_CHARS) text = text.take(MAX_ENTRY_CHARS) + "\n… (gekürzt)\n"
        return text + "\n"
    }

    companion object {
        const val FILE_NAME = "crash.txt"
        const val ROTATED_NAME = "crash.1.txt"
        const val DIR_NAME = "logs"
        const val MAX_BYTES = 256L * 1024L
        const val MAX_ENTRY_CHARS = 16_000
        const val ENTRY_MARK = "====="
        const val KIND_CRASH = "ABSTURZ"
        const val KIND_ERROR = "FEHLER"
        private val LOCK = Any()
        private val TS: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XXX")
    }
}
