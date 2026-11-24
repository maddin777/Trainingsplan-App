package de.martin.trainingsplan.ui.components

import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import de.martin.trainingsplan.R

/** /PF6330/ Abschnitte der Hilfe (Reihenfolge = Anzeige). */
enum class HelpTopic(val title: Int, val text: Int) {
    RULE(R.string.help_rule_title, R.string.help_rule),
    GTG(R.string.help_gtg_title, R.string.help_gtg),
    TECH_CHECK(R.string.help_techcheck_title, R.string.help_techcheck),
    LADDER(R.string.help_ladder_title, R.string.help_ladder),
    DENSITY(R.string.help_density_title, R.string.help_density),
    WAVES(R.string.help_waves_title, R.string.help_waves),
    SHOCK(R.string.help_shock_title, R.string.help_shock),
    DELOAD(R.string.help_deload_title, R.string.help_deload),
    SWAP(R.string.help_swap_title, R.string.help_swap),
    ACTIVITIES(R.string.help_activities_title, R.string.help_activities),
    REMINDERS(R.string.help_reminders_title, R.string.help_reminders),
    TECHNIQUE(R.string.help_technique_title, R.string.help_technique),
    GLOSSARY(R.string.help_glossary_title, R.string.help_glossary),
    DATA(R.string.help_data_title, R.string.help_data),
    DISCLAIMER(R.string.help_disclaimer_title, R.string.help_disclaimer),
}

/** Sprung in die Hilfe; in [de.martin.trainingsplan.ui.nav.AppNavHost] bereitgestellt (außerhalb: ohne Wirkung). */
val LocalOpenHelp = staticCompositionLocalOf<(HelpTopic) -> Unit> { {} }

/** /PF6330/ Kontextbezogenes „?" in der Titelleiste – springt zum passenden Abschnitt der Hilfe. */
@Composable
fun HelpButton(topic: HelpTopic, modifier: Modifier = Modifier) {
    val open = LocalOpenHelp.current
    val label = stringResource(R.string.help_open_a11y, stringResource(topic.title))
    IconButton(onClick = { open(topic) }, modifier = modifier.semantics { contentDescription = label }) {
        Text(stringResource(R.string.help_symbol), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}
