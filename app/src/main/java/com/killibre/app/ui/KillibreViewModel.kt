package com.killibre.app.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.killibre.app.KillibreApp
import com.killibre.app.alerts.ActiveAlertState
import com.killibre.app.alerts.AlertPlaybackService
import com.killibre.app.alerts.LibreNotificationListenerService
import com.killibre.app.alerts.ListenerDiagnostics
import com.killibre.app.alerts.OngoingStatusSnapshot
import com.killibre.app.data.AlertActionOutcome
import com.killibre.app.data.AlertCategory
import com.killibre.app.data.AlertCategoryConfig
import com.killibre.app.data.AlertLogEntry
import com.killibre.app.data.AppOpsMode
import com.killibre.app.data.DetectedPackage
import com.killibre.app.data.ExecutionBackend
import com.killibre.app.data.KillibreSettings
import com.killibre.app.data.QuietHoursConfig
import com.killibre.app.data.SoundMode
import com.killibre.app.data.VibrationPattern
import com.killibre.app.domain.AlertClassifier
import com.killibre.app.domain.AppOpsParser
import com.killibre.app.shizuku.LibrePackageDetector
import com.killibre.app.shizuku.ShizukuState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class KillibreUiState(
    val settings: KillibreSettings = KillibreSettings(),
    val logs: List<AlertLogEntry> = emptyList(),
    val shizukuState: ShizukuState = ShizukuState(),
    val backend: ExecutionBackend = ExecutionBackend.PC_ADB_ONLY,
    val playAudioMode: AppOpsMode = AppOpsMode.UNKNOWN,
    val vibrateMode: AppOpsMode = AppOpsMode.UNKNOWN,
    val playAudioRawOutput: String = "",
    val detectedPackages: List<DetectedPackage> = emptyList(),
    val isTargetInstalled: Boolean = false,
    val isBusy: Boolean = false,
    val isNotificationListenerEnabled: Boolean = false,
    val isListenerServiceConnected: Boolean = false,
    val isPostNotificationsGranted: Boolean = true,
    val isBatteryOptimizationIgnored: Boolean = false,
    val isAlarmVolumeZero: Boolean = false,
    val isDndActive: Boolean = false,
    val activeAlert: ActiveAlertState? = null,
    val lastIgnoredOngoing: OngoingStatusSnapshot? = null,
    val listenerDiagnostics: ListenerDiagnostics = ListenerDiagnostics()
)

class KillibreViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as KillibreApp

    private val _runtimeState = MutableStateFlow(RuntimeState())
    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private var refreshJob: Job? = null

    val uiState: StateFlow<KillibreUiState> = combine(
        app.settingsRepository.settingsFlow,
        app.settingsRepository.logsFlow,
        app.shizukuManager.state,
        app.alertPlayer.activeAlert,
        combine(
            LibreNotificationListenerService.diagnostics,
            app.alertDispatcher.lastIgnoredOngoing,
            _runtimeState
        ) { diagnostics, lastOngoing, runtime ->
            Triple(diagnostics, lastOngoing, runtime)
        }
    ) { settings, logs, shizukuState, activeAlert, triple ->
        val (diagnostics, lastOngoing, runtime) = triple
        KillibreUiState(
            settings = settings,
            logs = logs,
            shizukuState = shizukuState,
            backend = runtime.backend,
            playAudioMode = runtime.playAudioMode,
            vibrateMode = runtime.vibrateMode,
            playAudioRawOutput = runtime.playAudioRawOutput,
            detectedPackages = runtime.detectedPackages,
            isTargetInstalled = runtime.isTargetInstalled || runtime.detectedPackages.any {
                it.packageName == settings.targetPackageName && it.isInstalled
            },
            isBusy = runtime.isBusy,
            isNotificationListenerEnabled = runtime.isNotificationListenerEnabled,
            isListenerServiceConnected = diagnostics.isConnected,
            isPostNotificationsGranted = runtime.isPostNotificationsGranted,
            isBatteryOptimizationIgnored = runtime.isBatteryOptimizationIgnored,
            isAlarmVolumeZero = runtime.isAlarmVolumeZero,
            isDndActive = runtime.isDndActive,
            activeAlert = activeAlert,
            lastIgnoredOngoing = lastOngoing,
            listenerDiagnostics = diagnostics
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = KillibreUiState()
    )

    fun refreshAll() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _runtimeState.update { it.copy(isBusy = true) }
            try {
                val settings = app.settingsRepository.getSettings()
                val backend = app.appOpsController.resolveBackend()
                val packages = app.packageDetector.detectPackages(backend)

                val resolvedTarget = if (
                    !settings.hasUserSelectedPackage &&
                    packages.any { it.isInstalled } &&
                    packages.none { it.packageName == settings.targetPackageName && it.isInstalled } &&
                    !isPackageInstalled(settings.targetPackageName)
                ) {
                    val autoPicked = packages.first { it.isInstalled }.packageName
                    app.settingsRepository.updateSettings {
                        it.copy(targetPackageName = autoPicked, hasUserSelectedPackage = false)
                    }
                    autoPicked
                } else {
                    settings.targetPackageName
                }

                val targetInstalled = packages.any {
                    it.packageName == resolvedTarget && it.isInstalled
                } || isPackageInstalled(resolvedTarget)

                val audioResult = app.appOpsController.queryOp(
                    resolvedTarget,
                    AppOpsParser.OP_PLAY_AUDIO,
                    resolvedBackend = backend
                )
                val vibrateResult = app.appOpsController.queryOp(
                    resolvedTarget,
                    AppOpsParser.OP_VIBRATE,
                    resolvedBackend = backend
                )

                _runtimeState.update {
                    it.copy(
                        backend = audioResult.backend,
                        playAudioMode = audioResult.mode,
                        vibrateMode = vibrateResult.mode,
                        playAudioRawOutput = audioResult.rawOutput,
                        detectedPackages = packages,
                        isTargetInstalled = targetInstalled,
                        isNotificationListenerEnabled = checkNotificationListenerEnabled(),
                        isPostNotificationsGranted = checkPostNotificationsPermission(),
                        isBatteryOptimizationIgnored = checkBatteryOptimizationIgnored(),
                        isAlarmVolumeZero = checkAlarmVolumeZero(),
                        isDndActive = checkDndActive()
                    )
                }
                LibreNotificationListenerService.refreshActiveSnapshot()
            } finally {
                _runtimeState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun refreshPermissionsOnly() {
        _runtimeState.update {
            it.copy(
                isNotificationListenerEnabled = checkNotificationListenerEnabled(),
                isPostNotificationsGranted = checkPostNotificationsPermission(),
                isBatteryOptimizationIgnored = checkBatteryOptimizationIgnored(),
                isAlarmVolumeZero = checkAlarmVolumeZero(),
                isDndActive = checkDndActive()
            )
        }
        LibreNotificationListenerService.refreshActiveSnapshot()
        app.shizukuManager.refreshState()
    }

    fun refreshDiagnostics() {
        LibreNotificationListenerService.refreshActiveSnapshot()
        _snackbarMessages.tryEmit("Refreshed active notification snapshot.")
    }

    fun togglePlayAudioBlock() {
        refreshJob?.cancel()
        viewModelScope.launch {
            val currentMode = _runtimeState.value.playAudioMode
            val targetPkg = app.settingsRepository.getSettings().targetPackageName
            val deny = currentMode != AppOpsMode.DENIED

            _runtimeState.update { it.copy(isBusy = true) }
            try {
                val result = app.appOpsController.setOp(
                    pkg = targetPkg,
                    op = AppOpsParser.OP_PLAY_AUDIO,
                    deny = deny
                )
                _runtimeState.update {
                    it.copy(
                        backend = result.backend,
                        playAudioMode = result.verifiedMode,
                        playAudioRawOutput = result.rawOutput
                    )
                }
                _snackbarMessages.tryEmit(result.message)
            } finally {
                _runtimeState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun setBlockVibrateOp(deny: Boolean) {
        refreshJob?.cancel()
        viewModelScope.launch {
            val targetPkg = app.settingsRepository.getSettings().targetPackageName
            val backend = app.appOpsController.resolveBackend()
            if (backend != ExecutionBackend.PC_ADB_ONLY) {
                _runtimeState.update { it.copy(isBusy = true) }
                try {
                    val result = app.appOpsController.setOp(
                        pkg = targetPkg,
                        op = AppOpsParser.OP_VIBRATE,
                        deny = deny,
                        resolvedBackend = backend
                    )
                    _runtimeState.update {
                        it.copy(
                            backend = result.backend,
                            vibrateMode = result.verifiedMode
                        )
                    }
                    if (result.success) {
                        app.settingsRepository.updateSettings {
                            it.copy(blockVibrateOp = (result.verifiedMode == AppOpsMode.DENIED))
                        }
                    }
                    _snackbarMessages.tryEmit(result.message)
                } finally {
                    _runtimeState.update { it.copy(isBusy = false) }
                }
            } else {
                app.settingsRepository.updateSettings { it.copy(blockVibrateOp = deny) }
                _snackbarMessages.tryEmit("Preference saved. Apply VIBRATE command via PC ADB if needed.")
            }
        }
    }

    fun selectTargetPackage(packageName: String) {
        val trimmed = packageName.trim()
        if (trimmed.equals(app.packageName, ignoreCase = true)) {
            _snackbarMessages.tryEmit("Cannot target Killibre itself.")
            return
        }
        if (!AppOpsParser.isValidPackageName(trimmed)) {
            _snackbarMessages.tryEmit("Enter a valid Android package name (e.g. com.freestylelibre3.app.us).")
            return
        }
        viewModelScope.launch {
            app.settingsRepository.updateSettings {
                it.copy(targetPackageName = trimmed, hasUserSelectedPackage = true)
            }
            refreshAll()
            _snackbarMessages.tryEmit("Target package set to $trimmed")
        }
    }

    fun requestShizukuPermission() {
        app.shizukuManager.requestPermission()
    }

    fun openShizukuApp() {
        if (!app.shizukuManager.openShizukuApp()) {
            _snackbarMessages.tryEmit("Shizuku is not installed on this device.")
        }
    }

    fun openLibreNotificationChannels() {
        val pkg = uiState.value.settings.targetPackageName
        if (!LibrePackageDetector.openAppNotificationSettings(app, pkg)) {
            _snackbarMessages.tryEmit("Could not open notification settings for $pkg.")
        }
    }

    fun dismissSafetyBanner() {
        viewModelScope.launch {
            app.settingsRepository.updateSettings { it.copy(safetyBannerDismissed = true) }
        }
    }

    fun setReplacementEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.settingsRepository.updateSettings { it.copy(replacementEnabled = enabled) }
        }
    }

    fun updateCategoryConfig(
        category: AlertCategory,
        transform: (AlertCategoryConfig) -> AlertCategoryConfig
    ) {
        viewModelScope.launch {
            app.settingsRepository.updateCategoryConfig(category, transform)
        }
    }

    fun updateQuietHours(transform: (QuietHoursConfig) -> QuietHoursConfig) {
        viewModelScope.launch {
            app.settingsRepository.updateSettings { current ->
                current.copy(quietHours = transform(current.quietHours))
            }
        }
    }

    fun snoozeAll(minutes: Int) {
        viewModelScope.launch {
            app.settingsRepository.snoozeAll(minutes)
            _snackbarMessages.tryEmit("Replacement alerts snoozed for $minutes minutes.")
        }
    }

    fun clearAllSnoozes() {
        viewModelScope.launch {
            app.settingsRepository.clearAllSnoozes()
            _snackbarMessages.tryEmit("All alert snoozes cleared.")
        }
    }

    fun testCategoryAlert(category: AlertCategory) {
        viewModelScope.launch {
            val sampleReading = when (category) {
                AlertCategory.URGENT_LOW -> "52 mg/dL"
                AlertCategory.LOW -> "68 mg/dL"
                AlertCategory.HIGH -> "242 mg/dL"
                AlertCategory.SIGNAL_LOSS -> null
                AlertCategory.SENSOR_OTHER -> null
            }
            val spoken = AlertClassifier.buildSpokenPhrase(category, sampleReading)
            val body = when (category) {
                AlertCategory.URGENT_LOW -> "Test alarm: Urgent Low Glucose (52 mg/dL)"
                AlertCategory.LOW -> "Test alarm: Low Glucose (68 mg/dL)"
                AlertCategory.HIGH -> "Test alarm: High Glucose (242 mg/dL)"
                AlertCategory.SIGNAL_LOSS -> "Test alarm: Sensor signal lost"
                AlertCategory.SENSOR_OTHER -> "Test alarm: Sensor status alert"
            }
            val title = "Test: ${category.displayName}"
            val config = app.settingsRepository.getSettings().configFor(category)
            app.alertPlayer.startAlert(
                category = category,
                config = config,
                title = title,
                body = body,
                spokenText = spoken,
                isTest = true,
                suppressAudioForDnd = false
            )
            val hasAudibleOrTactile = config.soundMode != SoundMode.SILENT ||
                config.ttsEnabled ||
                config.vibrationPattern != VibrationPattern.NONE
            if (config.loopUntilDismissed && hasAudibleOrTactile) {
                AlertPlaybackService.tryStartBooster(app, title)
            }
        }
    }

    fun stopActiveAlert() {
        app.alertPlayer.stopAll(cancelNotification = true)
        AlertPlaybackService.stopBooster(app)
    }

    fun simulateNotification(
        title: String,
        body: String,
        channelId: String?,
        isOngoing: Boolean
    ) {
        viewModelScope.launch {
            val targetPkg = app.settingsRepository.getSettings().targetPackageName
            val outcome = app.alertDispatcher.handleNotification(
                packageName = targetPkg,
                channelId = channelId?.ifBlank { null },
                title = title,
                text = body,
                isOngoing = isOngoing,
                isSimulated = true
            )
            val feedback = when (outcome) {
                AlertActionOutcome.PLAYED -> "Simulated alert triggered custom replacement playback."
                else -> "Simulated notification recorded: ${outcome.label}"
            }
            _snackbarMessages.tryEmit(feedback)
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            app.settingsRepository.clearLogs()
            _snackbarMessages.tryEmit("Activity log cleared.")
        }
    }

    fun emitFeedback(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        return runCatching {
            app.packageManager.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }

    private fun checkNotificationListenerEnabled(): Boolean {
        return NotificationManagerCompat.getEnabledListenerPackages(app)
            .contains(app.packageName)
    }

    private fun checkPostNotificationsPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkBatteryOptimizationIgnored(): Boolean {
        val pm = app.getSystemService(PowerManager::class.java) ?: return false
        return pm.isIgnoringBatteryOptimizations(app.packageName)
    }

    private fun checkAlarmVolumeZero(): Boolean {
        val am = app.getSystemService(AudioManager::class.java) ?: return false
        return am.getStreamVolume(AudioManager.STREAM_ALARM) == 0
    }

    private fun checkDndActive(): Boolean {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return false
        return when (nm.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            NotificationManager.INTERRUPTION_FILTER_NONE,
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> true
            else -> false
        }
    }

    private data class RuntimeState(
        val backend: ExecutionBackend = ExecutionBackend.PC_ADB_ONLY,
        val playAudioMode: AppOpsMode = AppOpsMode.UNKNOWN,
        val vibrateMode: AppOpsMode = AppOpsMode.UNKNOWN,
        val playAudioRawOutput: String = "",
        val detectedPackages: List<DetectedPackage> = emptyList(),
        val isTargetInstalled: Boolean = false,
        val isBusy: Boolean = false,
        val isNotificationListenerEnabled: Boolean = false,
        val isPostNotificationsGranted: Boolean = true,
        val isBatteryOptimizationIgnored: Boolean = false,
        val isAlarmVolumeZero: Boolean = false,
        val isDndActive: Boolean = false
    )
}
