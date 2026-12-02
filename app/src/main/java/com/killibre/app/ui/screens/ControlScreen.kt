package com.killibre.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.killibre.app.data.AlertCategory
import com.killibre.app.data.AppOpsMode
import com.killibre.app.data.DetectedPackage
import com.killibre.app.data.ExecutionBackend
import com.killibre.app.domain.AppOpsParser
import com.killibre.app.ui.KillibreUiState
import com.killibre.app.ui.theme.LocalSemanticColors
import kotlinx.coroutines.delay

@Composable
fun ControlScreen(
    state: KillibreUiState,
    onRefresh: () -> Unit,
    onTogglePlayAudio: () -> Unit,
    onSetBlockVibrate: (Boolean) -> Unit,
    onSelectPackage: (String) -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onDismissSafetyBanner: () -> Unit,
    onSetReplacementEnabled: (Boolean) -> Unit,
    onOpenLibreNotificationChannels: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onClearSnoozes: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showPackageDialog by rememberSaveable { mutableStateOf(false) }
    var showAdbCommands by rememberSaveable(state.backend) {
        mutableStateOf(state.backend == ExecutionBackend.PC_ADB_ONLY)
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val globalSnoozeUntil = state.settings.globalSnoozeUntilMs
    val categorySnoozeMap = state.settings.categorySnoozeUntilMs

    LaunchedEffect(globalSnoozeUntil, categorySnoozeMap) {
        val current = System.currentTimeMillis()
        nowMs = current
        var active = globalSnoozeUntil > current || categorySnoozeMap.values.any { it > current }
        while (active) {
            delay(15_000L)
            val next = System.currentTimeMillis()
            nowMs = next
            active = globalSnoozeUntil > next || categorySnoozeMap.values.any { it > next }
        }
    }

    val hasActiveSnooze = globalSnoozeUntil > nowMs ||
        categorySnoozeMap.values.any { it > nowMs }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!state.settings.safetyBannerDismissed) {
            item(key = "safety_banner") {
                SafetyNoticeBanner(onDismiss = onDismissSafetyBanner)
            }
        }

        if (hasActiveSnooze) {
            item(key = "active_snooze") {
                ActiveSnoozeBanner(
                    globalSnoozeUntilMs = state.settings.globalSnoozeUntilMs,
                    categorySnoozeMap = state.settings.categorySnoozeUntilMs,
                    nowMs = nowMs,
                    onResumeAll = onClearSnoozes
                )
            }
        }

        item(key = "audio_block_hero") {
            AudioBlockCard(
                state = state,
                onRefresh = onRefresh,
                onTogglePlayAudio = onTogglePlayAudio,
                onSetBlockVibrate = onSetBlockVibrate,
                onOpenPackagePicker = { showPackageDialog = true }
            )
        }

        item(key = "privilege_backend") {
            PrivilegeBackendCard(
                state = state,
                showAdbCommands = showAdbCommands,
                onToggleAdbCommands = { showAdbCommands = !showAdbCommands },
                onRequestShizukuPermission = onRequestShizukuPermission,
                onOpenShizukuApp = onOpenShizukuApp,
                onCopyCommand = { label, command ->
                    clipboard.setText(AnnotatedString(command))
                    onCopyFeedback("Copied $label command")
                }
            )
        }

        item(key = "replacement_readiness") {
            ReplacementReadinessCard(
                state = state,
                onSetReplacementEnabled = onSetReplacementEnabled,
                onOpenNotificationListenerSettings = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                onRequestPostNotifications = {
                    if (state.isPostNotificationsGranted) {
                        val notifIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(notifIntent) }.onFailure {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        }
                    } else {
                        onRequestPostNotifications()
                    }
                },
                onRequestBatteryUnrestricted = {
                    if (state.isBatteryOptimizationIgnored) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    } else {
                        runCatching {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }.onFailure {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    }
                },
                onOpenLibreNotificationChannels = onOpenLibreNotificationChannels
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    if (showPackageDialog) {
        PackageSelectorDialog(
            currentPackage = state.settings.targetPackageName,
            detectedPackages = state.detectedPackages,
            onDismiss = { showPackageDialog = false },
            onConfirm = { pkg ->
                showPackageDialog = false
                onSelectPackage(pkg)
            }
        )
    }
}

@Composable
private fun SafetyNoticeBanner(onDismiss: () -> Unit) {
    val semantic = LocalSemanticColors.current
    Surface(
        color = semantic.warningContainer,
        contentColor = semantic.onWarningContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                modifier = Modifier.padding(top = 2.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Medical CGM Safety",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Blocking PLAY_AUDIO silences FreeStyle Libre 3's direct media siren. Always verify replacement alerts with a test alarm and keep Notification Access + Unrestricted Battery active.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Got it", color = semantic.onWarningContainer)
                }
            }
        }
    }
}

@Composable
private fun ActiveSnoozeBanner(
    globalSnoozeUntilMs: Long,
    categorySnoozeMap: Map<com.killibre.app.data.AlertCategory, Long>,
    nowMs: Long,
    onResumeAll: () -> Unit
) {
    val activeCategoryCount = categorySnoozeMap.count { it.value > nowMs }
    val summary = when {
        globalSnoozeUntilMs > nowMs -> {
            val mins = ((globalSnoozeUntilMs - nowMs + 59_999L) / 60_000L).coerceAtLeast(1L)
            "All replacement alerts snoozed (${mins}m remaining)"
        }
        else -> "$activeCategoryCount alert ${if (activeCategoryCount == 1) "category" else "categories"} currently snoozed"
    }

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(imageVector = Icons.Filled.NotificationsOff, contentDescription = null)
                Text(text = summary, style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(
                onClick = onResumeAll,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Resume All")
            }
        }
    }
}

@Composable
private fun AudioBlockCard(
    state: KillibreUiState,
    onRefresh: () -> Unit,
    onTogglePlayAudio: () -> Unit,
    onSetBlockVibrate: (Boolean) -> Unit,
    onOpenPackagePicker: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val isBlocked = state.playAudioMode == AppOpsMode.DENIED
    val canExecuteLocally = state.backend != ExecutionBackend.PC_ADB_ONLY

    val (statusTitle, statusSubtitle, containerColor, contentColor) = when {
        isBlocked -> Quad(
            "Direct Audio Blocked",
            "PLAY_AUDIO is denied. Libre 3 can no longer play its unmuted media siren.",
            semantic.blockedContainer,
            semantic.onBlockedContainer
        )
        state.playAudioMode == AppOpsMode.ALLOWED || state.playAudioMode == AppOpsMode.DEFAULT -> Quad(
            "Libre 3 Audio Active",
            "PLAY_AUDIO is currently ${state.playAudioMode.label.lowercase()}. Tap below to enforce the permanent block.",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        else -> Quad(
            "Status Unverified",
            "Connect Shizuku on-device or run the PC ADB command below to block PLAY_AUDIO.",
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurface
        )
    }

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
                Text(
                    text = "Direct Audio Override",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = onRefresh,
                    enabled = !state.isBusy,
                    modifier = Modifier.size(48.dp)
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(imageVector = Icons.Filled.Refresh, contentDescription = "Refresh status")
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Status strip
            Surface(
                color = containerColor,
                contentColor = contentColor,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (isBlocked) {
                            Icons.AutoMirrored.Filled.VolumeOff
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = null,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = statusTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = statusSubtitle,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Target package & backend chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = onOpenPackagePicker,
                    label = {
                        Text(
                            text = state.settings.targetPackageName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                )

                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = state.backend.label,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            if (!state.isTargetInstalled) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Package not currently detected on this device. Tap the package chip to choose another regional ID or enter one manually.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (canExecuteLocally) {
                if (isBlocked) {
                    OutlinedButton(
                        onClick = onTogglePlayAudio,
                        enabled = !state.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Restore Libre 3 PLAY_AUDIO")
                    }
                } else {
                    Button(
                        onClick = onTogglePlayAudio,
                        enabled = !state.isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Force Block PLAY_AUDIO (Deny)")
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Optional VIBRATE op toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(enabled = !state.isBusy) {
                        onSetBlockVibrate(!state.settings.blockVibrateOp)
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Also Block Libre 3 Direct Vibration",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "AppOps VIBRATE: ${state.vibrateMode.label}. Lets Killibre own vibration patterns cleanly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.settings.blockVibrateOp,
                    onCheckedChange = onSetBlockVibrate,
                    enabled = !state.isBusy
                )
            }
        }
    }
}

@Composable
private fun PrivilegeBackendCard(
    state: KillibreUiState,
    showAdbCommands: Boolean,
    onToggleAdbCommands: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onCopyCommand: (String, String) -> Unit
) {
    val pkg = state.settings.targetPackageName
    val blockCmd = AppOpsParser.buildAdbBlockCommand(pkg, AppOpsParser.OP_PLAY_AUDIO)
    val restoreCmd = AppOpsParser.buildAdbRestoreCommand(pkg, AppOpsParser.OP_PLAY_AUDIO)
    val statusCmd = AppOpsParser.buildAdbStatusCommand(pkg, AppOpsParser.OP_PLAY_AUDIO)
    val vibrateCmd = AppOpsParser.buildAdbBlockCommand(pkg, AppOpsParser.OP_VIBRATE)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = "Execution Bridge",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))

            val shizuku = state.shizukuState
            when {
                state.backend == ExecutionBackend.SHIZUKU -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = LocalSemanticColors.current.blockedSuccess,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Shizuku active (UID ${shizuku.uid}). Killibre can enforce and verify AppOps directly on-device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                state.backend == ExecutionBackend.ROOT -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = LocalSemanticColors.current.blockedSuccess,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Root shell (su) active. AppOps overrides execute directly on-device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                shizuku.isBinderAlive && !shizuku.hasPermission -> {
                    Text(
                        text = "Shizuku is running. Grant Killibre permission so it can set PLAY_AUDIO without a PC.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = onRequestShizukuPermission,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Grant Shizuku Permission")
                    }
                }
                shizuku.isInstalled -> {
                    Text(
                        text = "Shizuku is installed but not running. Start Shizuku via Wireless Debugging on your Pixel 7, or run the PC ADB commands below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = onOpenShizukuApp,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Open Shizuku")
                    }
                }
                else -> {
                    Text(
                        text = "Install Shizuku (with Wireless Debugging) for 1-tap on-device AppOps enforcement, or run the PC ADB command once via USB/Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!shizuku.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = shizuku.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onToggleAdbCommands)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Terminal,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "PC ADB Fallback Commands",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                Icon(
                    imageVector = if (showAdbCommands) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (showAdbCommands) "Collapse" else "Expand"
                )
            }

            AnimatedVisibility(visible = showAdbCommands) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdbCommandRow(
                        label = "Block PLAY_AUDIO",
                        command = blockCmd,
                        onCopy = { onCopyCommand("block", blockCmd) }
                    )
                    AdbCommandRow(
                        label = "Verify status",
                        command = statusCmd,
                        onCopy = { onCopyCommand("status", statusCmd) }
                    )
                    AdbCommandRow(
                        label = "Restore audio",
                        command = restoreCmd,
                        onCopy = { onCopyCommand("restore", restoreCmd) }
                    )
                    if (state.settings.blockVibrateOp) {
                        AdbCommandRow(
                            label = "Block VIBRATE",
                            command = vibrateCmd,
                            onCopy = { onCopyCommand("block vibrate", vibrateCmd) }
                        )
                    }
                    val sensitiveCmd = "adb shell appops set com.killibre.app RECEIVE_SENSITIVE_NOTIFICATIONS allow"
                    AdbCommandRow(
                        label = "Allow Sensitive Notifications (Android 15+)",
                        command = sensitiveCmd,
                        onCopy = { onCopyCommand("sensitive notifications", sensitiveCmd) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AdbCommandRow(
    label: String,
    command: String,
    onCopy: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = command,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Copy $label command",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ReplacementReadinessCard(
    state: KillibreUiState,
    onSetReplacementEnabled: (Boolean) -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit,
    onOpenLibreNotificationChannels: () -> Unit
) {
    val semantic = LocalSemanticColors.current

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
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Alert Replacement Engine",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Intercepts Libre 3 alerts and plays your custom chimes, escalating ramps, and spoken glucose.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.settings.replacementEnabled,
                    onCheckedChange = onSetReplacementEnabled
                )
            }

            if (state.isAlarmVolumeZero) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = semantic.warningContainer,
                    contentColor = semantic.onWarningContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(imageVector = Icons.Filled.WarningAmber, contentDescription = null)
                        Text(
                            text = "Device Alarm volume is 0. Categories with Bypass DND enabled use the Alarm stream—raise Alarm volume so Urgent Low alarms stay audible.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            if (state.isDndActive) {
                val hasDndMutedCategories = AlertCategory.entries.any { category ->
                    val cfg = state.settings.configFor(category)
                    cfg.enabled && !cfg.bypassDnd
                }
                if (hasDndMutedCategories) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = semantic.warningContainer,
                        contentColor = semantic.onWarningContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(imageVector = Icons.Filled.WarningAmber, contentDescription = null)
                            Text(
                                text = "Device Do Not Disturb is active. Categories without Bypass DND enabled will post silently without audio.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            ReadinessRow(
                icon = Icons.Filled.NotificationsActive,
                title = "Notification Access",
                subtitle = when {
                    state.isNotificationListenerEnabled && state.isListenerServiceConnected ->
                        "Granted & listener connected"
                    state.isNotificationListenerEnabled ->
                        "Granted (reconnecting service)"
                    else ->
                        "Required to intercept Libre 3 alerts"
                },
                isReady = state.isNotificationListenerEnabled,
                onClick = onOpenNotificationListenerSettings
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ReadinessRow(
                    icon = Icons.Filled.NotificationsActive,
                    title = "Notification Permission",
                    subtitle = if (state.isPostNotificationsGranted) {
                        "Granted for Dismiss & Snooze controls (tap to open settings)"
                    } else {
                        "Tap to grant notification controls"
                    },
                    isReady = state.isPostNotificationsGranted,
                    onClick = onRequestPostNotifications
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ReadinessRow(
                icon = Icons.Filled.BatteryAlert,
                title = "Unrestricted Battery",
                subtitle = if (state.isBatteryOptimizationIgnored) {
                    "Unrestricted so alerts play reliably overnight"
                } else {
                    "Tap to exempt Killibre from Doze throttling"
                },
                isReady = state.isBatteryOptimizationIgnored,
                onClick = onRequestBatteryUnrestricted
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ReadinessRow(
                icon = Icons.Filled.Tune,
                title = "Silence Libre 3 Channels",
                subtitle = "Keep Libre notification channels turned ON and set their Sound to None (turning channels OFF prevents Killibre from intercepting them).",
                isReady = null,
                onClick = onOpenLibreNotificationChannels
            )
        }
    }
}

@Composable
private fun ReadinessRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isReady: Boolean?,
    onClick: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = when (isReady) {
                true -> Icons.Filled.CheckCircle
                false -> Icons.Filled.WarningAmber
                null -> icon
            },
            contentDescription = null,
            tint = when (isReady) {
                true -> semantic.blockedSuccess
                false -> semantic.warningAmber
                null -> MaterialTheme.colorScheme.primary
            },
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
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
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PackageSelectorDialog(
    currentPackage: String,
    detectedPackages: List<DetectedPackage>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val context = LocalContext.current
    var customInput by rememberSaveable { mutableStateOf(currentPackage) }
    val trimmedInput = customInput.trim()
    val isSelfPackage = trimmedInput.equals(context.packageName, ignoreCase = true)
    val isValid = !isSelfPackage && AppOpsParser.isValidPackageName(trimmedInput)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Target Libre Package") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Select a detected package or enter your regional FreeStyle Libre package name.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = customInput,
                    onValueChange = { customInput = it },
                    label = { Text("Package Name") },
                    singleLine = true,
                    isError = !isValid,
                    supportingText = when {
                        isSelfPackage -> {
                            { Text("Cannot target Killibre itself") }
                        }
                        !isValid -> {
                            { Text("Example: com.freestylelibre3.app.us") }
                        }
                        else -> null
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                ) {
                    items(detectedPackages, key = { it.packageName }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { customInput = item.packageName }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = customInput.trim() == item.packageName,
                                onClick = { customInput = item.packageName }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.packageName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (item.isInstalled) {
                                        "${item.appLabel} · Installed"
                                    } else {
                                        "${item.appLabel} · Preset"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(customInput.trim()) },
                enabled = isValid
            ) {
                Text("Use Package")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
