package de.martin.trainingsplan.feature.placeholder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.martin.trainingsplan.R
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.nav.PlaceholderKind

/** Leerer Screen mit Titel für noch nicht umgesetzte Navigationsziele (TODO je Meilenstein). */
@Composable
fun PlaceholderScreen(kind: PlaceholderKind?, onBack: (() -> Unit)?) {
    val title = stringResource(kind?.titleRes() ?: R.string.app_name)
    Scaffold(topBar = { AppTopBar(title, onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.placeholder_text, kind?.milestone ?: "–"), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

fun PlaceholderKind.titleRes(): Int = when (this) {
    PlaceholderKind.REST_DAY -> R.string.title_rest_day
    PlaceholderKind.WEEK_REVIEW -> R.string.title_week_review
    PlaceholderKind.ACTIVITY -> R.string.title_activity
    PlaceholderKind.ACTIVITY_TYPES -> R.string.title_activity_types
    PlaceholderKind.PAUSE -> R.string.title_pause
    PlaceholderKind.DATA -> R.string.title_data
    PlaceholderKind.HELP -> R.string.title_help
    PlaceholderKind.HISTORY_PLACEHOLDER -> R.string.nav_history
}
