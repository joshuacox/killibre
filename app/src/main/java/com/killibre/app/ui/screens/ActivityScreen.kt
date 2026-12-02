package com.killibre.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.killibre.app.data.AlertActionOutcome
import com.killibre.app.data.AlertLogEntry
import com.killibre.app.ui.KillibreUiState
import com.killibre.app.ui.theme.LocalSemanticColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityScreen(
    state: KillibreUiState,
    onSimulate: (title: String, body: String, channelId: String, isOngoing: Boolean) -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    var simulatorExpanded by rememberSaveable { mutableStateOf(state.logs.isEmpty()) }
    var simTitle by rememberSaveable { mutableStateOf("Low Glucose Alarm") }
    var simBody by rememberSaveable { mutableStateOf("Glucose is 68 mg/dL") }
    var simChannel by rememberSaveable { mutableStateOf("low_glucose_alarm") }
    var simOngoing by rememberSaveable { mutableStateOf(false) }
    var expandedEntryId by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "simulator") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { simulatorExpanded = !simulatorExpanded },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Science,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "Notification Simulator",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Test classification, TTS parsing, cooldowns & playback end-to-end.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = if (simulatorExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (simulatorExpanded) "Collapse simulator" else "Expand simulator"
                        )
                    }

                    AnimatedVisibility(visible = simulatorExpanded) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SimulationPresetChip("Urgent Low 52") {
                                    simTitle = "Urgent Low Glucose Alarm"
                                    simBody = "Glucose is 52 mg/dL (below 55 mg/dL)"
                                    simChannel = "urgent_low_alarm"
                                    simOngoing = false
                                }
                                SimulationPresetChip("Low 68") {
                                    simTitle = "Low Glucose Alarm"
                                    simBody = "Glucose is 68 mg/dL"
                                    simChannel = "low_glucose_alarm"
                                    simOngoing = false
                                }
                                SimulationPresetChip("High 242") {
                                    simTitle = "High Glucose Alarm"
                                    simBody = "Glucose is 242 mg/dL"
                                    simChannel = "high_glucose_alarm"
                                    simOngoing = false
                                }
                                SimulationPresetChip("Signal Loss") {
                                    simTitle = "Signal Loss"
                                    simBody = "Sensor signal lost for 20 minutes"
                                    simChannel = "signal_loss"
                                    simOngoing = false
                                }
                                SimulationPresetChip("Ongoing 118") {
                                    simTitle = "FreeStyle Libre 3"
                                    simBody = "Monitoring active · 118 mg/dL"
                                    simChannel = "ongoing_status"
                                    simOngoing = true
                                }
                            }

                            OutlinedTextField(
                                value = simTitle,
                                onValueChange = { simTitle = it },
                                label = { Text("Notification Title") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = simBody,
                                onValueChange = { simBody = it },
                                label = { Text("Notification Body") },
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = simChannel,
                                onValueChange = { simChannel = it },
                                label = { Text("Notification Channel ID (optional)") },
                                placeholder = { Text("e.g. glucose_alarms_and_system_alarms") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { simOngoing = !simOngoing },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Ongoing status flag",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Switch(
                                    checked = simOngoing,
                                    onCheckedChange = { simOngoing = it }
                                )
                            }

                            Button(
                                onClick = {
                                    onSimulate(simTitle, simBody, simChannel, simOngoing)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                            ) {
                                Text("Run Simulated Alert")
                            }
                        }
                    }
                }
            }
        }

        item(key = "diagnostics") {
            ListenerDiagnosticsCard(
                state = state,
                onRefresh = onRefreshDiagnostics
            )
        }

        state.lastIgnoredOngoing?.let { snapshot ->
            item(key = "ongoing_snapshot") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Last routine ongoing notification ignored at ${formatTimestamp(snapshot.timestampMs)}: ${snapshot.title} — ${snapshot.text}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        item(key = "inspector_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Alert Inspector",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (state.logs.isNotEmpty()) {
                    TextButton(
                        onClick = onClearLogs,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear")
                    }
                }
            }
        }

        if (state.logs.isEmpty()) {
            item(key = "empty_logs") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsNone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "No Intercepted Alerts Yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Once Notification Access is enabled, every FreeStyle Libre 3 notification—plus your simulated tests—will appear here with its matched category, parsed glucose reading, and playback outcome.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            itemsIndexed(state.logs, key = { _, item -> item.id }) { index, entry ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                AlertLogRow(
                    entry = entry,
                    expanded = expandedEntryId == entry.id,
                    onClick = {
                        expandedEntryId = if (expandedEntryId == entry.id) null else entry.id
                    }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun SimulationPresetChip(
    label: String,
    onClick: () -> Unit
) {
    FilterChip(
        selected = false,
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.heightIn(min = 48.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertLogRow(
    entry: AlertLogEntry,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val categoryColor = semantic.colorFor(entry.category)
    val outcomeColor = when (entry.outcome) {
        AlertActionOutcome.PLAYED -> semantic.blockedSuccess
        AlertActionOutcome.IGNORED_ONGOING,
        AlertActionOutcome.IGNORED_DUPLICATE -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> semantic.warningAmber
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FlowRow(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(categoryColor)
                    )
                    Text(
                        text = entry.category.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!entry.glucoseReading.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = entry.glucoseReading,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (entry.isSimulated) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "SIM",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Text(
                text = formatTimestamp(entry.timestampMs),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = entry.title.ifBlank { "(No title)" },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        if (entry.text.isNotBlank()) {
            Text(
                text = entry.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = entry.outcome.label,
            style = MaterialTheme.typography.labelMedium,
            color = outcomeColor,
            fontWeight = FontWeight.Medium
        )

        AnimatedVisibility(visible = expanded) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = "Package: ${entry.packageName}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                    Text(
                        text = "Channel: ${entry.channelId ?: "(none)"}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                    if (!entry.detail.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Note: ${entry.detail}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ListenerDiagnosticsCard(
    state: KillibreUiState,
    onRefresh: () -> Unit
) {
    val diag = state.listenerDiagnostics
    val semantic = LocalSemanticColors.current

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Radar,
                        contentDescription = null,
                        tint = if (diag.isConnected) semantic.blockedSuccess else semantic.warningAmber
                    )
                    Column {
                        Text(
                            text = "Live Listener Diagnostics",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (diag.isConnected) {
                                "Connected · ${diag.totalActiveNotifications} active system notifications"
                            } else {
                                "Listener disconnected"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onRefresh,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Scan", maxLines = 1, softWrap = false)
                }
            }

            if (diag.targetActiveNotifications.isEmpty()) {
                Text(
                    text = "No active notifications visible from ${state.settings.targetPackageName}. If Libre is actively posting alerts and nothing appears, verify its channels are ON and grant RECEIVE_SENSITIVE_NOTIFICATIONS via ADB.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                diag.targetActiveNotifications.forEach { active ->
                    val redacted = active.title.isBlank() && active.text.isBlank()
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "${active.packageName} · channel=${active.channelId ?: "(none)"} · ongoing=${active.isOngoing}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (redacted) {
                                    "Redacted or empty text (run RECEIVE_SENSITIVE_NOTIFICATIONS allow via ADB)"
                                } else {
                                    "${active.title.ifBlank { "(no title)" }} — ${active.text.ifBlank { "(no body)" }}"
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}

private val logTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, h:mm:ss a")

private fun formatTimestamp(timestampMs: Long): String {
    return Instant.ofEpochMilli(timestampMs)
        .atZone(ZoneId.systemDefault())
        .format(logTimeFormatter.withLocale(Locale.getDefault()))
}
