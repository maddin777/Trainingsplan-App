package de.martin.trainingsplan.feature.gtg

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import de.martin.trainingsplan.domain.usecase.LogGtgResult

/** Einmalige UI-Ereignisse beim Abhaken (/PF5320/). */
sealed interface GtgEvent {
    data class Logged(val result: LogGtgResult) : GtgEvent
    data object SaveFailed : GtgEvent
}

/**
 * Zeigt die Snackbar nach dem Abhaken: Rückgängig 5 s (/PF5320/), bei Mindestabstand-Unterschreitung mit Hinweis
 * (/LF260/). Gibt true zurück, wenn „Rückgängig" gewählt wurde.
 */
suspend fun SnackbarHostState.showUndo(message: String, actionLabel: String): Boolean {
    // Material-Snackbar kennt keine 5-s-Dauer; SHORT ≈ 4 s, daher Indefinite + eigener Abbruch nach 5 s.
    return kotlinx.coroutines.withTimeoutOrNull(5_000) {
        showSnackbar(message, actionLabel = actionLabel, duration = SnackbarDuration.Indefinite) == SnackbarResult.ActionPerformed
    }.also { if (it == null) currentSnackbarData?.dismiss() } ?: false
}
