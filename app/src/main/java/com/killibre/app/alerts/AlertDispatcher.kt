package com.killibre.app.alerts

import android.app.NotificationManager
import android.content.Context
import com.killibre.app.data.AlertActionOutcome
import com.killibre.app.data.AlertCategory
import com.killibre.app.data.AlertLogEntry
import com.killibre.app.data.SettingsRepository
import com.killibre.app.data.SoundMode
import com.killibre.app.data.VibrationPattern
import com.killibre.app.domain.AlertClassifier
import com.killibre.app.domain.CooldownTracker
import com.killibre.app.shizuku.LibrePackageDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

data class OngoingStatusSnapshot(
    val timestampMs: Long,
    val title: String,
    val text: String
)

class AlertDispatcher(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val cooldownTracker: CooldownTracker,
    private val alertPlayer: AlertPlayer
) {
    private val simulatedCooldownTracker = CooldownTracker()
    private val _lastIgnoredOngoing = MutableStateFlow<OngoingStatusSnapshot?>(null)
    val lastIgnoredOngoing: StateFlow<OngoingStatusSnapshot?> = _lastIgnoredOngoing.asStateFlow()

    private val lastOngoingLoggedMs = AtomicLong(0L)

    suspend fun handleNotification(
        packageName: String,
        channelId: String?,
        title: String,
        text: String,
        isOngoing: Boolean,
        isSimulated: Boolean,
        onAutoDismissSource: (() -> Unit)? = null
    ): AlertActionOutcome {
        if (!isSimulated && packageName.equals(context.packageName, ignoreCase = true)) {
            return AlertActionOutcome.IGNORED_ONGOING
        }

        var settings = settingsRepository.getSettings()
        if (!isSimulated && !packageName.equals(settings.targetPackageName, ignoreCase = true)) {
            val matchesPrimaryLibre = LibrePackageDetector.matchesLibreSignature(packageName, packageName) &&
                !LibrePackageDetector.isFollowerApp(packageName)
            if (matchesPrimaryLibre &&
                (!settings.hasUserSelectedPackage || !isPackageInstalled(settings.targetPackageName))
            ) {
                runCatching {
                    settingsRepository.updateSettings {
                        it.copy(targetPackageName = packageName, hasUserSelectedPackage = false)
                    }
                }
                settings = settings.copy(targetPackageName = packageName)
            } else {
                return AlertActionOutcome.IGNORED_ONGOING
            }
        }

        val parsed = AlertClassifier.classify(
            title = title,
            text = text,
            channelId = channelId,
            isOngoing = isOngoing,
            configs = settings.categories
        )

        val nowMs = System.currentTimeMillis()
        if (parsed.isOngoingStatusOnly) {
            _lastIgnoredOngoing.value = OngoingStatusSnapshot(
                timestampMs = nowMs,
                title = title,
                text = text
            )
            // Throttle persistent ongoing status writes so 1-minute CGM ticks don't flood the 100-entry log.
            val prevLogged = lastOngoingLoggedMs.get()
            val elapsedSinceLog = nowMs - prevLogged
            val shouldLog = isSimulated || (
                (elapsedSinceLog < 0L || elapsedSinceLog >= ONGOING_LOG_THROTTLE_MS) &&
                    lastOngoingLoggedMs.compareAndSet(prevLogged, nowMs)
                )
            if (shouldLog) {
                appendEntry(
                    timestampMs = nowMs,
                    packageName = packageName,
                    channelId = channelId,
                    title = title,
                    text = text,
                    category = parsed.category,
                    glucoseReading = parsed.glucoseValue,
                    outcome = AlertActionOutcome.IGNORED_ONGOING,
                    isSimulated = isSimulated,
                    detail = if (title.isBlank() && text.isBlank()) {
                        "Empty notification text (check Android Sensitive Notifications permission)"
                    } else null
                )
            }
            return AlertActionOutcome.IGNORED_ONGOING
        }

        val activeTracker = if (isSimulated) simulatedCooldownTracker else cooldownTracker
        val dedupKey = "${parsed.category.name}|$title|$text"
        val outcome = activeTracker.evaluate(
            category = parsed.category,
            dedupKey = dedupKey,
            settings = settings,
            nowMs = nowMs,
            recordIfPlayed = false
        )

        val config = settings.configFor(parsed.category)
        val finalOutcome = if (outcome == AlertActionOutcome.PLAYED && !config.bypassDnd && isDndBlocking()) {
            AlertActionOutcome.SUPPRESSED_DND
        } else {
            outcome
        }

        val confirmedOutcome = when (finalOutcome) {
            AlertActionOutcome.PLAYED -> activeTracker.evaluate(
                category = parsed.category,
                dedupKey = dedupKey,
                settings = settings,
                nowMs = nowMs,
                recordIfPlayed = true
            )
            AlertActionOutcome.SUPPRESSED_DND -> {
                activeTracker.recordFingerprintOnly(dedupKey, nowMs)
                AlertActionOutcome.SUPPRESSED_DND
            }
            else -> finalOutcome
        }

        val displayTitle = title.ifBlank { "${parsed.category.displayName} Alert" }
        val displayBody = text.ifBlank { parsed.spokenText }
        val hasAudibleOrTactileOutput = config.soundMode != SoundMode.SILENT ||
            config.ttsEnabled ||
            config.vibrationPattern != VibrationPattern.NONE
        var detailNote: String? = if (
            (title.isBlank() && text.isBlank()) ||
            text.contains("sensitive notification", ignoreCase = true)
        ) {
            "Empty or redacted notification payload (verify RECEIVE_SENSITIVE_NOTIFICATIONS permission)"
        } else {
            null
        }

        when (confirmedOutcome) {
            AlertActionOutcome.PLAYED -> {
                val running = alertPlayer.activeAlert.value
                if (!isSimulated && running != null && !running.isTest &&
                    parsed.category.priority < running.category.priority
                ) {
                    alertPlayer.postAlertNotification(
                        category = parsed.category,
                        title = displayTitle,
                        body = displayBody,
                        spokenText = parsed.spokenText,
                        notificationId = AlertPlayer.DND_NOTIFICATION_ID
                    )
                    val note = "Kept higher-priority ${running.category.displayName} alarm playing"
                    detailNote = if (detailNote != null) "$note; $detailNote" else note
                } else {
                    alertPlayer.startAlert(
                        category = parsed.category,
                        config = config,
                        title = displayTitle,
                        body = displayBody,
                        spokenText = parsed.spokenText,
                        isTest = false,
                        suppressAudioForDnd = false
                    )

                    if (config.loopUntilDismissed && hasAudibleOrTactileOutput) {
                        val boosterError = AlertPlaybackService.tryStartBooster(context, displayTitle)
                        if (boosterError != null) {
                            val note = "Played directly (FGS booster note: ${boosterError.javaClass.simpleName})"
                            detailNote = if (detailNote != null) "$note; $detailNote" else note
                        }
                    }
                }

                if (config.autoDismissSource && !isSimulated) {
                    onAutoDismissSource?.invoke()
                }
            }
            AlertActionOutcome.SUPPRESSED_DND -> {
                alertPlayer.startAlert(
                    category = parsed.category,
                    config = config,
                    title = displayTitle,
                    body = displayBody,
                    spokenText = parsed.spokenText,
                    isTest = false,
                    suppressAudioForDnd = true
                )
                val note = "DND active: visual notification posted, audio muted"
                detailNote = if (detailNote != null) "$note; $detailNote" else note
            }
            else -> Unit
        }

        appendEntry(
            timestampMs = nowMs,
            packageName = packageName,
            channelId = channelId,
            title = title,
            text = text,
            category = parsed.category,
            glucoseReading = parsed.glucoseValue,
            outcome = confirmedOutcome,
            isSimulated = isSimulated,
            detail = detailNote
        )

        return confirmedOutcome
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        return runCatching {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }

    private suspend fun appendEntry(
        timestampMs: Long,
        packageName: String,
        channelId: String?,
        title: String,
        text: String,
        category: AlertCategory,
        glucoseReading: String?,
        outcome: AlertActionOutcome,
        isSimulated: Boolean,
        detail: String?
    ) {
        runCatching {
            settingsRepository.appendLog(
                AlertLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestampMs = timestampMs,
                    packageName = packageName,
                    channelId = channelId,
                    title = title,
                    text = text,
                    category = category,
                    glucoseReading = glucoseReading,
                    outcome = outcome,
                    isSimulated = isSimulated,
                    detail = detail
                )
            )
        }
    }

    private fun isDndBlocking(): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        return when (nm.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            NotificationManager.INTERRUPTION_FILTER_NONE,
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> true
            else -> false
        }
    }

    companion object {
        private const val ONGOING_LOG_THROTTLE_MS = 15 * 60_000L
    }
}
