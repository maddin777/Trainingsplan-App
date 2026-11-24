package de.martin.trainingsplan.feature.help

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.martin.trainingsplan.R
import de.martin.trainingsplan.ui.components.AppTopBar
import de.martin.trainingsplan.ui.components.HelpTopic

/**
 * /PF6330/ Hilfe/Glossar: Methodenerklärungen (Grease the Groove, Leiter, Dichteblock, Wellen, Schockmethode, Deload),
 * Grundregel, Glossar, Technikhinweise, Hinweis „keine medizinische Beratung". Offline, nur Ressourcen-Texte.
 * M7: kontextbezogene „?"-Sprünge – `topic` scrollt zum Abschnitt und hebt ihn hervor. Erfüllt /LB130/, /LF502/, /LF504/.
 */
@Composable
fun HelpScreen(onBack: () -> Unit, topic: String? = null) {
    val target = HelpTopic.entries.firstOrNull { it.name == topic }
    val listState = rememberLazyListState()
    LaunchedEffect(target) { if (target != null) listState.scrollToItem(target.ordinal) }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.title_help), onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(HelpTopic.entries, key = { _, t -> t.name }) { _, t ->
                val highlighted = t == target
                Card(
                    Modifier.fillMaxWidth(),
                    border = if (highlighted) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(t.title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                        Text(stringResource(t.text))
                    }
                }
            }
        }
    }
}
