package com.killibre.app.data

import kotlinx.serialization.Serializable

@Serializable
enum class AlertCategory(
    val displayName: String,
    val shortLabel: String,
    val defaultDescription: String,
    val priority: Int
) {
    URGENT_LOW(
        displayName = "Urgent Low",
        shortLabel = "Urgent Low",
        defaultDescription = "Critical low glucose alarm (typically below 55 mg/dL / 3.1 mmol/L).",
        priority = 5
    ),
    LOW(
        displayName = "Low Glucose",
        shortLabel = "Low",
        defaultDescription = "Glucose dropped below your configured low threshold.",
        priority = 4
    ),
    HIGH(
        displayName = "High Glucose",
        shortLabel = "High",
        defaultDescription = "Glucose rose above your configured high threshold.",
        priority = 3
    ),
    SIGNAL_LOSS(
        displayName = "Signal Loss",
        shortLabel = "Signal Loss",
        defaultDescription = "Bluetooth connection lost between sensor and phone.",
        priority = 2
    ),
    SENSOR_OTHER(
        displayName = "Sensor & Other",
        shortLabel = "Other",
        defaultDescription = "Sensor replacement, scan error, or unmatched Libre alerts.",
        priority = 1
    )
}

@Serializable
enum class SoundMode(val displayName: String) {
    BUILTIN_GENTLE_CHIME("Gentle Chime"),
    BUILTIN_SOFT_PULSE("Soft Pulse"),
    BUILTIN_URGENT_TONE("Urgent Triad"),
    CUSTOM_URI("Custom Sound"),
    SILENT("Silent (Vibrate/TTS only)")
}

@Serializable
enum class VibrationPattern(val displayName: String) {
    NONE("None"),
    GENTLE_PULSE("Gentle Pulse"),
    DOUBLE_TAP("Double Tap"),
    URGENT_CADENCE("Urgent Cadence")
}

@Serializable
data class AlertCategoryConfig(
    val category: AlertCategory,
    val enabled: Boolean = true,
    val soundMode: SoundMode = SoundMode.BUILTIN_GENTLE_CHIME,
    val soundUri: String? = null,
    val soundTitle: String? = null,
    val volumePercent: Int = 60,
    val escalating: Boolean = false,
    val escalationStartPercent: Int = 20,
    val escalationDurationSeconds: Int = 20,
    val loopUntilDismissed: Boolean = false,
    val vibrationPattern: VibrationPattern = VibrationPattern.GENTLE_PULSE,
    val bypassDnd: Boolean = false,
    val ttsEnabled: Boolean = false,
    val cooldownMinutes: Int = 5,
    val autoDismissSource: Boolean = false,
    val customKeywords: String = ""
)

fun defaultCategoryConfig(category: AlertCategory): AlertCategoryConfig = when (category) {
    AlertCategory.URGENT_LOW -> AlertCategoryConfig(
        category = AlertCategory.URGENT_LOW,
        enabled = true,
        soundMode = SoundMode.BUILTIN_URGENT_TONE,
        volumePercent = 85,
        escalating = true,
        escalationStartPercent = 25,
        escalationDurationSeconds = 20,
        loopUntilDismissed = true,
        vibrationPattern = VibrationPattern.URGENT_CADENCE,
        bypassDnd = true,
        ttsEnabled = true,
        cooldownMinutes = 0,
        autoDismissSource = false,
        customKeywords = ""
    )
    AlertCategory.LOW -> AlertCategoryConfig(
        category = AlertCategory.LOW,
        enabled = true,
        soundMode = SoundMode.BUILTIN_GENTLE_CHIME,
        volumePercent = 60,
        escalating = true,
        escalationStartPercent = 20,
        escalationDurationSeconds = 25,
        loopUntilDismissed = false,
        vibrationPattern = VibrationPattern.DOUBLE_TAP,
        bypassDnd = false,
        ttsEnabled = true,
        cooldownMinutes = 5,
        autoDismissSource = false,
        customKeywords = ""
    )
    AlertCategory.HIGH -> AlertCategoryConfig(
        category = AlertCategory.HIGH,
        enabled = true,
        soundMode = SoundMode.BUILTIN_SOFT_PULSE,
        volumePercent = 35,
        escalating = false,
        escalationStartPercent = 15,
        escalationDurationSeconds = 20,
        loopUntilDismissed = false,
        vibrationPattern = VibrationPattern.GENTLE_PULSE,
        bypassDnd = false,
        ttsEnabled = false,
        cooldownMinutes = 15,
        autoDismissSource = false,
        customKeywords = ""
    )
    AlertCategory.SIGNAL_LOSS -> AlertCategoryConfig(
        category = AlertCategory.SIGNAL_LOSS,
        enabled = true,
        soundMode = SoundMode.BUILTIN_SOFT_PULSE,
        volumePercent = 25,
        escalating = false,
        escalationStartPercent = 15,
        escalationDurationSeconds = 20,
        loopUntilDismissed = false,
        vibrationPattern = VibrationPattern.GENTLE_PULSE,
        bypassDnd = false,
        ttsEnabled = false,
        cooldownMinutes = 30,
        autoDismissSource = false,
        customKeywords = ""
    )
    AlertCategory.SENSOR_OTHER -> AlertCategoryConfig(
        category = AlertCategory.SENSOR_OTHER,
        enabled = true,
        soundMode = SoundMode.BUILTIN_GENTLE_CHIME,
        volumePercent = 35,
        escalating = false,
        escalationStartPercent = 15,
        escalationDurationSeconds = 20,
        loopUntilDismissed = false,
        vibrationPattern = VibrationPattern.GENTLE_PULSE,
        bypassDnd = false,
        ttsEnabled = false,
        cooldownMinutes = 10,
        autoDismissSource = false,
        customKeywords = ""
    )
}

fun defaultCategoryConfigs(): Map<AlertCategory, AlertCategoryConfig> =
    AlertCategory.entries.associateWith { defaultCategoryConfig(it) }

@Serializable
data class QuietHoursConfig(
    val enabled: Boolean = false,
    val startHour: Int = 23,
    val startMinute: Int = 0,
    val endHour: Int = 7,
    val endMinute: Int = 0,
    val urgentLowAlwaysOverrides: Boolean = true,
    val lowAlwaysOverrides: Boolean = true
)

@Serializable
data class KillibreSettings(
    val targetPackageName: String = "com.freestylelibre3.app.us",
    val hasUserSelectedPackage: Boolean = false,
    val replacementEnabled: Boolean = true,
    val blockVibrateOp: Boolean = false,
    val safetyBannerDismissed: Boolean = false,
    val categories: Map<AlertCategory, AlertCategoryConfig> = defaultCategoryConfigs(),
    val quietHours: QuietHoursConfig = QuietHoursConfig(),
    val categorySnoozeUntilMs: Map<AlertCategory, Long> = emptyMap(),
    val globalSnoozeUntilMs: Long = 0L
) {
    fun configFor(category: AlertCategory): AlertCategoryConfig =
        categories[category] ?: defaultCategoryConfig(category)
}

enum class AppOpsMode(val label: String) {
    DENIED("Denied"),
    ALLOWED("Allowed"),
    DEFAULT("Default (Allowed)"),
    UNKNOWN("Unknown"),
    ERROR("Error")
}

enum class ExecutionBackend(val label: String) {
    SHIZUKU("Shizuku"),
    ROOT("Root (su)"),
    PC_ADB_ONLY("PC ADB")
}

data class DetectedPackage(
    val packageName: String,
    val appLabel: String,
    val isInstalled: Boolean
)

@Serializable
enum class AlertActionOutcome(val label: String) {
    PLAYED("Replaced & Played"),
    SUPPRESSED_DISABLED("Category Disabled"),
    SUPPRESSED_SNOOZED("Snoozed"),
    SUPPRESSED_COOLDOWN("Cooldown Active"),
    SUPPRESSED_QUIET_HOURS("Quiet Hours"),
    SUPPRESSED_DND("Suppressed by DND"),
    IGNORED_ONGOING("Ignored Ongoing Status"),
    IGNORED_DUPLICATE("Ignored Duplicate")
}

@Serializable
data class AlertLogEntry(
    val id: String,
    val timestampMs: Long,
    val packageName: String,
    val channelId: String?,
    val title: String,
    val text: String,
    val category: AlertCategory,
    val glucoseReading: String?,
    val outcome: AlertActionOutcome,
    val isSimulated: Boolean = false,
    val detail: String? = null
)
