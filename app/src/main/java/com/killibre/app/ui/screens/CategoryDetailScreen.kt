package com.killibre.app.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.killibre.app.data.AlertCategory
import com.killibre.app.data.AlertCategoryConfig
import com.killibre.app.data.SoundMode
import com.killibre.app.data.VibrationPattern
import com.killibre.app.domain.AlertClassifier
import com.killibre.app.ui.theme.LocalSemanticColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CategoryDetailScreen(
    config: AlertCategoryConfig,
    isPlaying: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onUpdate: ((AlertCategoryConfig) -> AlertCategoryConfig) -> Unit,
    onTestOrStop: () -> Unit,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnUpdate by rememberUpdatedState(onUpdate)
    val latestConfig by rememberUpdatedState(config)

    var targetVolDraft by rememberSaveable(config.category.name) {
        mutableIntStateOf(config.volumePercent)
    }
    LaunchedEffect(config.volumePercent) {
        targetVolDraft = config.volumePercent
    }

    var startVolDraft by rememberSaveable(config.category.name) {
        mutableIntStateOf(config.escalationStartPercent)
    }
    LaunchedEffect(config.escalationStartPercent) {
        startVolDraft = config.escalationStartPercent
    }

    var keywordsDraft by rememberSaveable(config.category.name) {
        mutableStateOf(config.customKeywords)
    }
    LaunchedEffect(config.category.name) {
        keywordsDraft = config.customKeywords
    }
    LaunchedEffect(keywordsDraft) {
        if (keywordsDraft != latestConfig.customKeywords) {
            delay(250L)
            latestOnUpdate { it.copy(customKeywords = keywordsDraft) }
        }
    }
    val flushKeywords = {
        if (keywordsDraft != latestConfig.customKeywords) {
            latestOnUpdate { it.copy(customKeywords = keywordsDraft) }
        }
    }
    DisposableEffect(config.category.name) {
        onDispose {
            if (keywordsDraft != latestConfig.customKeywords) {
                latestOnUpdate { it.copy(customKeywords = keywordsDraft) }
            }
        }
    }

    BackHandler {
        flushKeywords()
        onBack()
    }

    val context = LocalContext.current
    val semantic = LocalSemanticColors.current

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (uri != null) {
                val title = runCatching {
                    RingtoneManager.getRingtone(context, uri)?.getTitle(context)
                }.getOrNull() ?: "Custom Sound"
                onUpdate {
                    it.copy(
                        soundMode = SoundMode.CUSTOM_URI,
                        soundUri = uri.toString(),
                        soundTitle = title
                    )
                }
            }
        }
    }

    val sampleReading = when (config.category) {
        AlertCategory.URGENT_LOW -> "52 mg/dL"
        AlertCategory.LOW -> "68 mg/dL"
        AlertCategory.HIGH -> "242 mg/dL"
        AlertCategory.SIGNAL_LOSS -> null
        AlertCategory.SENSOR_OTHER -> null
    }
    val ttsPreview = AlertClassifier.buildSpokenPhrase(config.category, sampleReading)

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(config.category.displayName) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            flushKeywords()
                            onBack()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = onTestOrStop,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isPlaying) "Stop" else "Test")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "overview") {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Replace ${config.category.displayName}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = config.category.defaultDescription,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.enabled,
                            onCheckedChange = { enabled -> onUpdate { it.copy(enabled = enabled) } }
                        )
                    }
                }
            }

            item(key = "sound_mode") {
                SectionCard {
                    Text(
                        text = "Alert Sound",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    SoundMode.entries.forEachIndexed { index, mode ->
                        if (index > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        val label = if (mode == SoundMode.CUSTOM_URI && !config.soundTitle.isNullOrBlank()) {
                            "Custom: ${config.soundTitle}"
                        } else {
                            mode.displayName
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable {
                                    if (mode == SoundMode.CUSTOM_URI && config.soundUri == null) {
                                        launchRingtonePicker(
                                            launch = ringtonePickerLauncher::launch,
                                            currentUri = config.soundUri,
                                            onError = {
                                                onFeedback("No system sound picker found on this device.")
                                            }
                                        )
                                    } else {
                                        onUpdate { it.copy(soundMode = mode) }
                                    }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = config.soundMode == mode,
                                    onClick = {
                                        if (mode == SoundMode.CUSTOM_URI && config.soundUri == null) {
                                            launchRingtonePicker(
                                                launch = ringtonePickerLauncher::launch,
                                                currentUri = config.soundUri,
                                                onError = {
                                                    onFeedback("No system sound picker found on this device.")
                                                }
                                            )
                                        } else {
                                            onUpdate { it.copy(soundMode = mode) }
                                        }
                                    }
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            if (mode == SoundMode.CUSTOM_URI) {
                                OutlinedButton(
                                    onClick = {
                                        launchRingtonePicker(
                                            launch = ringtonePickerLauncher::launch,
                                            currentUri = config.soundUri,
                                            onError = {
                                                onFeedback("No system sound picker found on this device.")
                                            }
                                        )
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LibraryMusic,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Choose")
                                }
                            }
                        }
                    }
                }
            }

            if (config.soundMode != SoundMode.SILENT) {
                item(key = "volume_escalation") {
                    SectionCard {
                        Text(
                            text = "Volume & Escalation",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Target Volume", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${targetVolDraft}%",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = targetVolDraft.coerceIn(10, 100).toFloat(),
                            onValueChange = { raw ->
                                val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(10, 100)
                                targetVolDraft = snapped
                            },
                            onValueChangeFinished = {
                                val snapped = targetVolDraft.coerceIn(10, 100)
                                if (snapped != latestConfig.volumePercent) {
                                    latestOnUpdate { current ->
                                        current.copy(
                                            volumePercent = snapped,
                                            escalationStartPercent = current.escalationStartPercent.coerceAtMost(snapped)
                                        )
                                    }
                                }
                            },
                            valueRange = 10f..100f
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        SwitchRow(
                            title = "Gentle-to-Loud Escalation",
                            subtitle = "Starts softly and ramps up smoothly so you aren't startled awake.",
                            checked = config.escalating,
                            onCheckedChange = { esc -> onUpdate { it.copy(escalating = esc) } }
                        )

                        if (config.escalating) {
                            val maxStart = targetVolDraft.coerceIn(10, 100)
                            val clampedStart = startVolDraft.coerceIn(5, maxStart)

                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Start Volume", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${clampedStart}%",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Slider(
                                value = clampedStart.toFloat(),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 5f).roundToInt() * 5)
                                        .coerceIn(5, maxStart)
                                    startVolDraft = snapped
                                },
                                onValueChangeFinished = {
                                    val snapped = startVolDraft.coerceIn(5, maxStart)
                                    if (snapped != latestConfig.escalationStartPercent) {
                                        latestOnUpdate { current ->
                                            current.copy(
                                                escalationStartPercent = snapped.coerceAtMost(current.volumePercent)
                                            )
                                        }
                                    }
                                },
                                valueRange = 5f..maxStart.toFloat()
                            )

                            Text(
                                text = "Ramp Duration",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(10, 20, 30, 60).forEach { seconds ->
                                    FilterChip(
                                        selected = config.escalationDurationSeconds == seconds,
                                        onClick = {
                                            onUpdate { it.copy(escalationDurationSeconds = seconds) }
                                        },
                                        label = { Text("${seconds}s") },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }

                            if (!config.loopUntilDismissed) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Tip: Enable Loop Until Dismissed below for the full escalation ramp (a single chime lasts ~1.5s).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        SwitchRow(
                            title = "Loop Until Dismissed",
                            subtitle = "Repeats alert audio & TTS (up to 2 min safety cap) until dismissed or snoozed.",
                            checked = config.loopUntilDismissed,
                            onCheckedChange = { loop -> onUpdate { it.copy(loopUntilDismissed = loop) } }
                        )
                    }
                }
            }

            item(key = "tts_section") {
                SectionCard {
                    SwitchRow(
                        title = "Spoken Glucose Readout (TTS)",
                        subtitle = "Speaks the alert type and parsed glucose number after the opening chime.",
                        checked = config.ttsEnabled,
                        onCheckedChange = { tts -> onUpdate { it.copy(ttsEnabled = tts) } }
                    )
                    if (config.ttsEnabled) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Sample phrase: \"$ttsPreview\"",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            item(key = "vibration") {
                SectionCard {
                    Text(
                        text = "Vibration Pattern",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VibrationPattern.entries.forEach { pattern ->
                            FilterChip(
                                selected = config.vibrationPattern == pattern,
                                onClick = {
                                    onUpdate { it.copy(vibrationPattern = pattern) }
                                },
                                label = { Text(pattern.displayName) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }

            item(key = "dnd_cooldown") {
                SectionCard {
                    Text(
                        text = "Do Not Disturb & Cooldown",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    SwitchRow(
                        title = "Bypass Do Not Disturb",
                        subtitle = "Routes sound through Android's Alarm stream so it plays even during DND.",
                        checked = config.bypassDnd,
                        onCheckedChange = { bypass -> onUpdate { it.copy(bypassDnd = bypass) } }
                    )

                    if (config.category == AlertCategory.URGENT_LOW && !config.bypassDnd) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            color = semantic.warningContainer,
                            contentColor = semantic.onWarningContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(imageVector = Icons.Filled.WarningAmber, contentDescription = null)
                                Text(
                                    text = "Bypass DND is off for Urgent Low. Critical lows overnight will stay muted if DND is active.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Repeat Cooldown",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Suppresses back-to-back alerts in this category for the chosen window.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(0, 5, 15, 30, 60).forEach { mins ->
                            FilterChip(
                                selected = config.cooldownMinutes == mins,
                                onClick = { onUpdate { it.copy(cooldownMinutes = mins) } },
                                label = { Text(if (mins == 0) "Off" else "${mins}m") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    if (config.category == AlertCategory.URGENT_LOW && config.cooldownMinutes > 0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = semantic.warningContainer,
                            contentColor = semantic.onWarningContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(imageVector = Icons.Filled.WarningAmber, contentDescription = null)
                                Text(
                                    text = "Keeping Urgent Low cooldown Off ensures severe lows always notify immediately.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            item(key = "matching_advanced") {
                SectionCard {
                    Text(
                        text = "Notification Matching",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = keywordsDraft,
                        onValueChange = { kw -> keywordsDraft = kw },
                        label = { Text("Custom Keywords (comma-separated)") },
                        placeholder = { Text("e.g. critical hypo, night low") },
                        supportingText = {
                            Text("Optional overrides matched against Libre notification title, body, and channel.")
                        },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SwitchRow(
                        title = "Auto-Dismiss Source Notification",
                        subtitle = "Clears Libre 3's notification shade entry after Killibre handles it.",
                        checked = config.autoDismissSource,
                        onCheckedChange = { auto -> onUpdate { it.copy(autoDismissSource = auto) } }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun launchRingtonePicker(
    launch: (Intent) -> Unit,
    currentUri: String?,
    onError: () -> Unit
) {
    val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Select Replacement Alert Sound")
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        currentUri?.let {
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it))
        }
    }
    runCatching { launch(intent) }.onFailure { onError() }
}
