package com.killibre.app.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.NotificationsPaused
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.killibre.app.data.AlertCategory
import com.killibre.app.data.AlertCategoryConfig
import com.killibre.app.data.QuietHoursConfig
import com.killibre.app.data.SoundMode
import com.killibre.app.ui.KillibreUiState
import com.killibre.app.ui.theme.LocalSemanticColors
import java.util.Locale

@Composable
fun AlertsScreen(
    state: KillibreUiState,
    onOpenCategory: (AlertCategory) -> Unit,
    onToggleCategoryEnabled: (AlertCategory, Boolean) -> Unit,
    onTestCategory: (AlertCategory) -> Unit,
    onStopActiveAlert: () -> Unit,
    onUpdateQuietHours: ((QuietHoursConfig) -> QuietHoursConfig) -> Unit,
    onSnoozeAll: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var editingStartTime by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "categories_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Alert Profiles",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FilledTonalButton(
                    onClick = { onSnoozeAll(30) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.NotificationsPaused,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Snooze 30m")
                }
            }
        }

        items(AlertCategory.entries, key = { it.name }) { category ->
            val config = state.settings.configFor(category)
            val isThisPlaying = state.activeAlert?.category == category
            CategoryRowCard(
                config = config,
                isPlaying = isThisPlaying,
                onClick = { onOpenCategory(category) },
                onToggleEnabled = { enabled -> onToggleCategoryEnabled(category, enabled) },
                onTestOrStop = {
                    if (isThisPlaying) onStopActiveAlert() else onTestCategory(category)
                }
            )
        }

        item(key = "quiet_hours") {
            Spacer(modifier = Modifier.height(4.dp))
            QuietHoursCard(
                quietHours = state.settings.quietHours,
                is24Hour = is24Hour,
                onUpdate = onUpdateQuietHours,
                onEditStart = { editingStartTime = true },
                onEditEnd = { editingStartTime = false }
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    editingStartTime?.let { isStart ->
        val qh = state.settings.quietHours
        QuietHoursTimeDialog(
            title = if (isStart) "Quiet Hours Start" else "Quiet Hours End",
            initialHour = if (isStart) qh.startHour else qh.endHour,
            initialMinute = if (isStart) qh.startMinute else qh.endMinute,
            is24Hour = is24Hour,
            onDismiss = { editingStartTime = null },
            onConfirm = { hour, minute ->
                editingStartTime = null
                onUpdateQuietHours { current ->
                    if (isStart) {
                        current.copy(startHour = hour, startMinute = minute)
                    } else {
                        current.copy(endHour = hour, endMinute = minute)
                    }
                }
            }
        )
    }
}

@Composable
private fun CategoryRowCard(
    config: AlertCategoryConfig,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onTestOrStop: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val categoryColor = semantic.colorFor(config.category)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(categoryColor)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = config.category.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildCategorySummary(config),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onTestOrStop,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) {
                        "Stop ${config.category.displayName} test"
                    } else {
                        "Test ${config.category.displayName}"
                    },
                    tint = if (isPlaying) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }

            Switch(
                checked = config.enabled,
                onCheckedChange = onToggleEnabled
            )
        }
    }
}

@Composable
private fun QuietHoursCard(
    quietHours: QuietHoursConfig,
    is24Hour: Boolean,
    onUpdate: ((QuietHoursConfig) -> QuietHoursConfig) -> Unit,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bedtime,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Quiet Hours",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Suppress non-urgent alerts overnight without missing severe lows.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = quietHours.enabled,
                    onCheckedChange = { enabled -> onUpdate { it.copy(enabled = enabled) } }
                )
            }

            if (quietHours.enabled) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onEditStart,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Start ${formatTime(quietHours.startHour, quietHours.startMinute, is24Hour)}",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                    OutlinedButton(
                        onClick = onEditEnd,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "End ${formatTime(quietHours.endHour, quietHours.endMinute, is24Hour)}",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable {
                            onUpdate {
                                it.copy(urgentLowAlwaysOverrides = !it.urgentLowAlwaysOverrides)
                            }
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Urgent Low always overrides",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = quietHours.urgentLowAlwaysOverrides,
                        onCheckedChange = { checked ->
                            onUpdate { it.copy(urgentLowAlwaysOverrides = checked) }
                        }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable {
                            onUpdate { it.copy(lowAlwaysOverrides = !it.lowAlwaysOverrides) }
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Low Glucose always overrides",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = quietHours.lowAlwaysOverrides,
                        onCheckedChange = { checked ->
                            onUpdate { it.copy(lowAlwaysOverrides = checked) }
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuietHoursTimeDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    is24Hour: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    val pickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = is24Hour
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            TimePicker(state = pickerState)
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(pickerState.hour, pickerState.minute) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun buildCategorySummary(config: AlertCategoryConfig): String {
    if (!config.enabled) return "Disabled"

    val soundName = when (config.soundMode) {
        SoundMode.CUSTOM_URI -> config.soundTitle?.takeIf { it.isNotBlank() } ?: "Custom Sound"
        else -> config.soundMode.displayName
    }
    val volumePart = if (config.soundMode == SoundMode.SILENT) {
        null
    } else if (config.escalating) {
        "${config.escalationStartPercent}%->${config.volumePercent}%"
    } else {
        "${config.volumePercent}%"
    }
    val parts = buildList {
        add(soundName)
        if (volumePart != null) add(volumePart)
        if (config.ttsEnabled) add("TTS")
        if (config.bypassDnd) add("Bypasses DND")
        if (config.cooldownMinutes > 0) add("${config.cooldownMinutes}m cooldown")
    }
    return parts.joinToString(" · ")
}

private fun formatTime(hour24: Int, minute: Int, is24Hour: Boolean): String {
    if (is24Hour) {
        return String.format(Locale.getDefault(), "%02d:%02d", hour24, minute)
    }
    val period = if (hour24 >= 12) "PM" else "AM"
    val hour12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    return String.format(Locale.US, "%d:%02d %s", hour12, minute, period)
}
