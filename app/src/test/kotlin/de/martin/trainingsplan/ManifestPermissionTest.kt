package de.martin.trainingsplan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * /PF2130/ /PF8090/ Prüft das ZUSAMMENGEFÜHRTE Manifest (inkl. Bibliotheken): keine INTERNET-
 * oder ACCESS_NETWORK_STATE-Berechtigung. /PF2140/: allowBackup=false und dataExtractionRules gesetzt.
 * Der Pfad wird von app/build.gradle.kts als System-Property übergeben; fehlt er, schlägt der Test fehl.
 */
class ManifestPermissionTest {

    private val androidNs = "http://schemas.android.com/apk/res/android"

    private fun mergedManifest(): File {
        val path = System.getProperty("mergedManifest")
        assertNotNull("System-Property mergedManifest fehlt (Gradle-Konfiguration prüfen)", path)
        val file = File(path!!)
        assertTrue("Zusammengeführtes Manifest nicht gefunden: $path", file.exists())
        return file
    }

    private fun parse(file: File) = DocumentBuilderFactory.newInstance()
        .apply { isNamespaceAware = true }
        .newDocumentBuilder()
        .parse(file)

    @Test
    fun noNetworkPermissions() {
        val doc = parse(mergedManifest())
        val forbidden = setOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE")
        val tags = listOf("uses-permission", "uses-permission-sdk-23")
        val found = tags.flatMap { tag ->
            val nodes = doc.getElementsByTagName(tag)
            (0 until nodes.length).map { (nodes.item(it) as Element).getAttributeNS(androidNs, "name") }
        }
        assertFalse("Verbotene Berechtigung im Manifest: ${found.filter { it in forbidden }}", found.any { it in forbidden })
    }

    /** /PF2310/ vollständige Berechtigungsliste (App-eigene; Bibliotheken dürfen nur interne Signatur-Berechtigungen ergänzen). */
    @Test
    fun requiredPermissionsDeclared() {
        val doc = parse(mergedManifest())
        val nodes = doc.getElementsByTagName("uses-permission")
        val found = (0 until nodes.length).map { nodes.item(it) as Element }
        val names = found.map { it.getAttributeNS(androidNs, "name") }.toSet()
        val required = setOf(
            "android.permission.POST_NOTIFICATIONS", "android.permission.USE_EXACT_ALARM", "android.permission.SCHEDULE_EXACT_ALARM",
            "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE", "android.permission.WAKE_LOCK", "android.permission.VIBRATE",
            "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
        )
        assertTrue("Fehlend: ${required - names}", names.containsAll(required))
        val unexpected = names.filter { it.startsWith("android.permission.") } - required
        assertTrue("Unerwartete Berechtigungen: $unexpected", unexpected.isEmpty())
        val exact = found.first { it.getAttributeNS(androidNs, "name") == "android.permission.SCHEDULE_EXACT_ALARM" }
        assertEquals("32", exact.getAttributeNS(androidNs, "maxSdkVersion"))
    }

    /** /PF2230/ Timer-Dienst als Vordergrunddienst vom Typ specialUse mit Unterart. */
    @Test
    fun timerServiceIsSpecialUse() {
        val doc = parse(mergedManifest())
        val services = doc.getElementsByTagName("service")
        val timer = (0 until services.length).map { services.item(it) as Element }
            .first { it.getAttributeNS(androidNs, "name").endsWith("WorkoutTimerService") }
        assertEquals("specialUse", timer.getAttributeNS(androidNs, "foregroundServiceType"))
        assertEquals("false", timer.getAttributeNS(androidNs, "exported"))
        val props = timer.getElementsByTagName("property")
        assertEquals("workout_interval_timer", (props.item(0) as Element).getAttributeNS(androidNs, "value"))
    }

    @Test
    fun cloudBackupDisabled() {
        val doc = parse(mergedManifest())
        val app = doc.getElementsByTagName("application").item(0) as Element
        assertEquals("false", app.getAttributeNS(androidNs, "allowBackup"))
        assertTrue(app.getAttributeNS(androidNs, "dataExtractionRules").isNotEmpty())
    }
}
