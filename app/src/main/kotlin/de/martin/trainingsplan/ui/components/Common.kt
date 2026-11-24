package de.martin.trainingsplan.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.martin.trainingsplan.R
import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.ui.theme.LocalDayTypeColors
import de.martin.trainingsplan.ui.theme.LocalLargeButtons

/** /PF6030/ Hauptaktion mindestens 96 dp hoch (bei /LE890/ = aus 64 dp). */
@Composable
fun BigActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
) {
    val minHeight = if (LocalLargeButtons.current) 96.dp else 64.dp
    val m = modifier.fillMaxWidth().heightIn(min = minHeight)
    if (outlined) {
        OutlinedButton(onClick = onClick, modifier = m, enabled = enabled) {
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    } else {
        Button(onClick = onClick, modifier = m, enabled = enabled) {
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Tagestyp als farbiges Band mit Text (/PF6210/, /PF6020/). */
@Composable
fun DayTypeBand(type: DayType?, modifier: Modifier = Modifier, subtitle: String? = null) {
    val colors = LocalDayTypeColors.current
    val bg = type?.let { colors.container(it) } ?: MaterialTheme.colorScheme.surfaceVariant
    val fg = type?.let { colors.content(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant
    val label = type?.let { dayTypeLabel(it) } ?: stringResource(R.string.today_paused_label)
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = listOfNotNull(label, subtitle).joinToString(", ") },
    ) {
        Text(label, color = fg, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (subtitle != null) Text(subtitle, color = fg, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Kleines Tagestyp-Kennzeichen (Farbe + Text) für Listen. */
@Composable
fun DayTypeChip(type: DayType?, modifier: Modifier = Modifier) {
    val colors = LocalDayTypeColors.current
    val bg = type?.let { colors.container(it) } ?: MaterialTheme.colorScheme.surfaceVariant
    val fg = type?.let { colors.content(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(type?.let { dayTypeLabel(it) } ?: stringResource(R.string.today_paused_label), color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SectionCard(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            }
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            }
        },
        actions = { actions() },
    )
}

@Composable
fun LoadingBox() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun InfoRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(8.dp))
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}
