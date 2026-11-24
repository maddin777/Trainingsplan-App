package de.martin.trainingsplan.domain.diag

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isLessThanOrEqualTo
import assertk.assertions.isTrue
import de.martin.trainingsplan.domain.time.FakeClock
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.Duration
import java.time.Instant

/** /PF3070/ Fehlerprotokoll: Format, Rotation bei 256 KB, Lesen/Leeren. */
class ErrorLogTest {
    @TempDir lateinit var tmp: File
    private val clock = FakeClock(Instant.parse("2026-11-22T10:15:00Z"))

    @Test
    fun `entry contains timestamp, kind, thread, message and stack trace`() {
        val log = ErrorLog(File(tmp, "logs"), clock)
        log.log(ErrorLog.KIND_CRASH, IllegalStateException("kaputt"), "Pipeline", thread = "main")
        val text = log.read()
        assertThat(text).contains("===== 2026-11-22 11:15:00 +01:00 · ABSTURZ · Thread main")
        assertThat(text).contains("Pipeline")
        assertThat(text).contains("java.lang.IllegalStateException: kaputt")
        assertThat(text).contains("ErrorLogTest")
        assertThat(log.entryCount()).isEqualTo(1)
        assertThat(log.file.exists()).isTrue()
    }

    @Test
    fun `rotates to crash_1 when the limit is exceeded and keeps at most two files`() {
        val log = ErrorLog(File(tmp, "logs"), clock, maxBytes = 1_000)
        repeat(30) { i ->
            clock.advanceBy(Duration.ofSeconds(1))
            log.log(ErrorLog.KIND_ERROR, null, "Eintrag $i " + "x".repeat(100))
        }
        assertThat(log.rotated.exists()).isTrue()
        assertThat(log.file.length()).isLessThanOrEqualTo(1_000L)
        assertThat(log.rotated.length()).isLessThanOrEqualTo(1_000L)
        val text = log.read()
        assertThat(text).contains("Eintrag 29 ")
        assertThat(text).doesNotContain("Eintrag 0 ")
        assertThat(File(tmp, "logs").listFiles()!!.size).isEqualTo(2)
    }

    @Test
    fun `oversized entry is truncated and never exceeds the limit`() {
        val log = ErrorLog(File(tmp, "logs"), clock, maxBytes = 2_000)
        log.log(ErrorLog.KIND_ERROR, null, "y".repeat(50_000))
        assertThat(log.file.length()).isLessThanOrEqualTo(2_000L)
    }

    @Test
    fun `default limit is 256 KB`() {
        assertThat(ErrorLog.MAX_BYTES).isEqualTo(262_144L)
    }

    @Test
    fun `clear removes both files, read of empty log is empty`() {
        val log = ErrorLog(File(tmp, "logs"), clock, maxBytes = 500)
        repeat(10) { log.log(ErrorLog.KIND_ERROR, RuntimeException("e$it")) }
        log.clear()
        assertThat(log.file.exists()).isFalse()
        assertThat(log.rotated.exists()).isFalse()
        assertThat(log.read()).isEqualTo("")
        assertThat(log.sizeBytes()).isEqualTo(0L)
    }

    @Test
    fun `parallel writers do not lose entries`() {
        val log = ErrorLog(File(tmp, "logs"), clock)
        val threads = (1..8).map { t -> Thread { repeat(20) { log.log(ErrorLog.KIND_ERROR, null, "t$t-$it") } } }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertThat(log.entryCount()).isEqualTo(160)
    }
}
