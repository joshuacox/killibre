package com.killibre.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.killibre.app.alerts.ActiveAlertState
import com.killibre.app.data.AlertCategory
import com.killibre.app.ui.screens.ActivityScreen
import com.killibre.app.ui.screens.AlertsScreen
import com.killibre.app.ui.screens.CategoryDetailScreen
import com.killibre.app.ui.screens.ControlScreen

enum class KillibreTab(
    val label: String,
    val icon: ImageVector
) {
    CONTROL("Control", Icons.Filled.Shield),
    ALERTS("Alerts", Icons.Filled.NotificationsActive),
    ACTIVITY("Activity", Icons.Filled.History)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KillibreAppUi(viewModel: KillibreViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableStateOf(KillibreTab.CONTROL) }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }

    val selectedCategory = selectedCategoryName?.let { name ->
        AlertCategory.entries.firstOrNull { it.name == name }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissionsOnly()
        viewModel.emitFeedback(
            if (granted) "Notification permission granted."
            else "Notification permission denied. Grant it in Android App Info for alarm controls."
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    if (selectedCategory != null) {
        val config = state.settings.configFor(selectedCategory)
        val isPlaying = state.activeAlert?.category == selectedCategory
        CategoryDetailScreen(
            config = config,
            isPlaying = isPlaying,
            snackbarHostState = snackbarHostState,
            onBack = { selectedCategoryName = null },
            onUpdate = { transform -> viewModel.updateCategoryConfig(selectedCategory, transform) },
            onTestOrStop = {
                if (isPlaying) viewModel.stopActiveAlert()
                else viewModel.testCategoryAlert(selectedCategory)
            },
            onFeedback = { viewModel.emitFeedback(it) }
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Killibre",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                )
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar {
                        KillibreTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = { Icon(imageVector = tab.icon, contentDescription = null) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail {
                        KillibreTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = { Icon(imageVector = tab.icon, contentDescription = null) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    AnimatedVisibility(visible = state.activeAlert != null) {
                        state.activeAlert?.let { active ->
                            ActiveAlertBanner(
                                activeAlert = active,
                                onStop = { viewModel.stopActiveAlert() }
                            )
                        }
                    }

                    when (selectedTab) {
                        KillibreTab.CONTROL -> ControlScreen(
                            state = state,
                            onRefresh = { viewModel.refreshAll() },
                            onTogglePlayAudio = { viewModel.togglePlayAudioBlock() },
                            onSetBlockVibrate = { viewModel.setBlockVibrateOp(it) },
                            onSelectPackage = { viewModel.selectTargetPackage(it) },
                            onRequestShizukuPermission = { viewModel.requestShizukuPermission() },
                            onOpenShizukuApp = { viewModel.openShizukuApp() },
                            onDismissSafetyBanner = { viewModel.dismissSafetyBanner() },
                            onSetReplacementEnabled = { viewModel.setReplacementEnabled(it) },
                            onOpenLibreNotificationChannels = { viewModel.openLibreNotificationChannels() },
                            onRequestPostNotifications = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onClearSnoozes = { viewModel.clearAllSnoozes() },
                            onCopyFeedback = { viewModel.emitFeedback(it) }
                        )

                        KillibreTab.ALERTS -> AlertsScreen(
                            state = state,
                            onOpenCategory = { category -> selectedCategoryName = category.name },
                            onToggleCategoryEnabled = { category, enabled ->
                                viewModel.updateCategoryConfig(category) {
                                    it.copy(enabled = enabled)
                                }
                            },
                            onTestCategory = { viewModel.testCategoryAlert(it) },
                            onStopActiveAlert = { viewModel.stopActiveAlert() },
                            onUpdateQuietHours = { viewModel.updateQuietHours(it) },
                            onSnoozeAll = { viewModel.snoozeAll(it) }
                        )

                        KillibreTab.ACTIVITY -> ActivityScreen(
                            state = state,
                            onSimulate = { title, body, channel, ongoing ->
                                viewModel.simulateNotification(title, body, channel, ongoing)
                            },
                            onRefreshDiagnostics = { viewModel.refreshDiagnostics() },
                            onClearLogs = { viewModel.clearLogs() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveAlertBanner(
    activeAlert: ActiveAlertState,
    onStop: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(imageVector = Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                Column {
                    Text(
                        text = activeAlert.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Playing ${activeAlert.category.displayName} · Vol ${activeAlert.currentVolumePercent}%",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }
            FilledTonalButton(
                onClick = onStop,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Stop,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Stop")
            }
        }
    }
}
