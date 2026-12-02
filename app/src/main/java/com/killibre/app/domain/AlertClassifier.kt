package com.killibre.app.domain

import com.killibre.app.data.AlertCategory
import com.killibre.app.data.AlertCategoryConfig
import java.util.Locale

data class ParsedAlert(
    val category: AlertCategory,
    val glucoseValue: String?,
    val spokenText: String,
    val isOngoingStatusOnly: Boolean
)

object AlertClassifier {

    private val urgentLowPhrases = listOf(
        "urgent low",
        "urgent_low",
        "urgentlow",
        "very low",
        "critical low",
        "critical hypo",
        "< 55",
        "<55",
        "below 55",
        "urgent hypo",
        "urgently low",
        "< 3.1",
        "<3.1",
        "below 3.1"
    )

    private val lowPhrases = listOf(
        "low glucose",
        "low_glucose",
        "lowglucose",
        "low_alarm",
        "low alarm",
        "glucose low",
        "below low",
        "glucose is low",
        "hypoglyc"
    )

    private val highPhrases = listOf(
        "high glucose",
        "high_glucose",
        "highglucose",
        "high_alarm",
        "high alarm",
        "glucose high",
        "above high",
        "glucose is high",
        "hyperglyc"
    )

    private val strongSignalLossPhrases = listOf(
        "signal loss",
        "signal_loss",
        "signalloss",
        "lost signal",
        "no signal",
        "connection lost",
        "sensor disconnected",
        "bluetooth is off",
        "bluetooth off",
        "turn on bluetooth",
        "alarms unavailable",
        "alarms_unavailable"
    )

    private val signalLossPhrases = strongSignalLossPhrases + listOf(
        "sensor signal",
        "reconnecting",
        "out of range",
        "bluetooth"
    )

    private val otherExplicitAlarmCues = listOf(
        "sensor error",
        "replace sensor",
        "sensor ended",
        "scan error",
        "alarm",
        "alert",
        "check sensor",
        "sensor expired",
        "try again",
        "urgent",
        "critical",
        "hypo",
        "hyper"
    )

    private val wordLowRegex = Regex("""\blow\b""")
    private val wordHighRegex = Regex("""\bhigh\b""")
    private val batteryLowRegex = Regex("""\b(?:low\s+(?:\w+\s+)?battery|battery\s+(?:is\s+)?low)\b""")
    private val cgmLoRegex = Regex(
        """(?i)(?:\b(?:glucose|reading|sugar|value|level|cgm)\b(?:\s+is|\s*[:=])?\s*\blo\b|\blo\b\s*(?:mg/dl|mmol/l))"""
    )
    private val cgmHiRegex = Regex(
        """(?i)(?:\b(?:glucose|reading|sugar|value|level|cgm)\b(?:\s+is|\s*[:=])?\s*\bhi\b|\bhi\b\s*(?:mg/dl|mmol/l))"""
    )
    private val glucoseOrAlarmContextRegex = Regex(
        """\b(glucose|alarm|alert|mg/dl|mmol/l|sensor)\b"""
    )

    private val mgDlRegex = Regex(
        """(?i)(?<![\d.])(\d{2,3})\s*(mg/dL|mg/dl)\b"""
    )

    private val mmolRegex = Regex(
        """(?i)(?<![\d.])(\d{1,2}[.,]\d)\s*(mmol/L|mmol/l)\b"""
    )

    private val standaloneMmolRegex = Regex("""(?<![\d.:/\-])(\d{1,2}\.\d)(?![\d.:/\-%])""")
    private val standaloneMgDlRegex = Regex("""(?<![\d.:/\-])(\d{2,3})(?![\d.:/\-%])""")
    private val standaloneIgnorePrefixRegex = Regex(
        """(?i)\b(?:libre|version|ver|v|error|code|channel|sensor\s*#?|id)\s*$"""
    )
    private val standaloneIgnoreSuffixRegex = Regex(
        """^\s*(?:min(?:ute)?s?|hr?s?|hours?|days?|weeks?|sec(?:ond)?s?|%|percent|am|pm|gb|mb|kb|°)\b""",
        RegexOption.IGNORE_CASE
    )
    private val thresholdPrefixRegex = Regex(
        """(?i)(?:<|<=|≤|below|above|under|over|target|less\s+than|more\s+than|greater\s+than)\s*$"""
    )

    fun classify(
        title: String,
        text: String,
        channelId: String?,
        isOngoing: Boolean,
        configs: Map<AlertCategory, AlertCategoryConfig> = emptyMap()
    ): ParsedAlert {
        val titleLower = title.trim().lowercase(Locale.US)
        val bodyLower = text.trim().lowercase(Locale.US)
        val channelLower = channelId.orEmpty().trim().lowercase(Locale.US)
        val textOnlyLower = listOf(titleLower, bodyLower)
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        val titleAndChannelLower = listOf(titleLower, channelLower)
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        val combinedLower = listOf(titleLower, bodyLower, channelLower)
            .filter { it.isNotEmpty() }
            .joinToString(" ")

        val glucose = extractGlucoseReading("$title $text")

        val customMatchedCategory = matchCustomKeywords(combinedLower, configs)
        val builtInCategory = matchBuiltInCategory(
            titleAndChannelLower = titleAndChannelLower,
            textOnlyLower = textOnlyLower,
            glucoseReading = glucose
        )
        val hasExplicitAlarmCue = customMatchedCategory != null ||
            builtInCategory != null ||
            otherExplicitAlarmCues.any { textOnlyLower.contains(it) }

        val numericUrgentLow = if (customMatchedCategory == null && builtInCategory == null &&
            (!isOngoing || hasExplicitAlarmCue) && isCriticallyLowReading(glucose)
        ) {
            AlertCategory.URGENT_LOW
        } else {
            null
        }

        val category = customMatchedCategory
            ?: builtInCategory
            ?: numericUrgentLow
            ?: AlertCategory.SENSOR_OTHER

        val isOngoingStatusOnly = isOngoing && !hasExplicitAlarmCue

        return ParsedAlert(
            category = category,
            glucoseValue = glucose,
            spokenText = buildSpokenPhrase(category, glucose),
            isOngoingStatusOnly = isOngoingStatusOnly
        )
    }

    private fun matchCustomKeywords(
        lowerText: String,
        configs: Map<AlertCategory, AlertCategoryConfig>
    ): AlertCategory? {
        for (category in AlertCategory.entries) {
            val raw = configs[category]?.customKeywords.orEmpty()
            if (raw.isBlank()) continue
            val keywords = raw.split(',', ';', '\n')
                .map { it.trim().lowercase(Locale.US) }
                .filter { it.isNotEmpty() }
            if (keywords.any { lowerText.contains(it) }) {
                return category
            }
        }
        return null
    }

    private fun matchBuiltInCategory(
        titleAndChannelLower: String,
        textOnlyLower: String,
        glucoseReading: String?
    ): AlertCategory? {
        // Explicit Signal Loss / Bluetooth Off / Alarms Unavailable cues in title/channel or strong
        // unavailability phrases take precedence over body disclaimers mentioning low/high alarms.
        if (signalLossPhrases.any { titleAndChannelLower.contains(it) } ||
            strongSignalLossPhrases.any { textOnlyLower.contains(it) }
        ) {
            return AlertCategory.SIGNAL_LOSS
        }

        matchClinicalCategoryIn(titleAndChannelLower, glucoseReading)?.let { return it }

        if (signalLossPhrases.any { textOnlyLower.contains(it) }) {
            return AlertCategory.SIGNAL_LOSS
        }

        return matchClinicalCategoryIn(textOnlyLower, glucoseReading)
    }

    private fun matchClinicalCategoryIn(
        lowerText: String,
        glucoseReading: String?
    ): AlertCategory? {
        if (lowerText.isBlank()) return null

        val isBatteryLowOnly = batteryLowRegex.containsMatchIn(lowerText) &&
            glucoseReading == null &&
            !lowerText.contains("glucose") &&
            !lowerText.contains("mg/dl") &&
            !lowerText.contains("mmol/l")

        val hasContext = glucoseOrAlarmContextRegex.containsMatchIn(lowerText)
        val hasCriticalLowPhrase = urgentLowPhrases.any { lowerText.contains(it) } ||
            (lowerText.contains("critical") && (wordLowRegex.containsMatchIn(lowerText) || lowerText.contains("hypo")))

        return when {
            hasCriticalLowPhrase || cgmLoRegex.containsMatchIn(lowerText) -> AlertCategory.URGENT_LOW
            !isBatteryLowOnly && (lowPhrases.any { lowerText.contains(it) } ||
                (hasContext && wordLowRegex.containsMatchIn(lowerText))) -> AlertCategory.LOW
            highPhrases.any { lowerText.contains(it) } ||
                cgmHiRegex.containsMatchIn(lowerText) ||
                (hasContext && wordHighRegex.containsMatchIn(lowerText)) -> AlertCategory.HIGH
            else -> null
        }
    }

    private fun isCriticallyLowReading(glucoseReading: String?): Boolean {
        if (glucoseReading.isNullOrBlank()) return false
        return if (glucoseReading.endsWith("mg/dL", ignoreCase = true)) {
            val v = glucoseReading.substringBefore(' ').toIntOrNull() ?: return false
            v in 20..54
        } else if (glucoseReading.endsWith("mmol/L", ignoreCase = true)) {
            val v = glucoseReading.substringBefore(' ').toDoubleOrNull() ?: return false
            v in 1.1..3.05
        } else {
            false
        }
    }

    fun extractGlucoseReading(text: String): String? {
        val mgMatches = mgDlRegex.findAll(text).toList()
        val preferredMg = selectPreferredMatch(text, mgMatches) { match ->
            val v = match.groupValues[1].toIntOrNull() ?: return@selectPreferredMatch null
            if (v in 20..600) "$v mg/dL" else null
        }
        if (preferredMg != null) return preferredMg

        val mmolMatches = mmolRegex.findAll(text).toList()
        val preferredMmol = selectPreferredMatch(text, mmolMatches) { match ->
            val normalized = match.groupValues[1].replace(',', '.')
            val v = normalized.toDoubleOrNull() ?: return@selectPreferredMatch null
            if (v in 1.1..35.0) "$normalized mmol/L" else null
        }
        if (preferredMmol != null) return preferredMmol

        val lower = text.lowercase(Locale.US)
        val hasGlucoseContext = lower.contains("glucose") ||
            lower.contains("reading") ||
            lower.contains("sugar") ||
            lower.contains("low") ||
            lower.contains("high")

        if (!hasGlucoseContext) return null

        val standaloneMmol = selectPreferredMatch(
            text,
            standaloneMmolRegex.findAll(text).toList(),
            allowThresholdFallback = false
        ) { match ->
            if (hasIgnoredUnitlessAffix(text, match)) return@selectPreferredMatch null
            val v = match.groupValues[1].toDoubleOrNull() ?: return@selectPreferredMatch null
            if (v in 2.0..28.0) "${match.groupValues[1]} mmol/L" else null
        }
        if (standaloneMmol != null) return standaloneMmol

        return selectPreferredMatch(
            text,
            standaloneMgDlRegex.findAll(text).toList(),
            allowThresholdFallback = false
        ) { match ->
            if (hasIgnoredUnitlessAffix(text, match)) return@selectPreferredMatch null
            val v = match.groupValues[1].toIntOrNull() ?: return@selectPreferredMatch null
            if (v in 35..500) "$v mg/dL" else null
        }
    }

    private fun hasIgnoredUnitlessAffix(fullText: String, match: MatchResult): Boolean {
        val prefix = fullText.substring(0, match.range.first)
        if (standaloneIgnorePrefixRegex.containsMatchIn(prefix)) return true
        val suffix = fullText.substring(match.range.last + 1)
        return standaloneIgnoreSuffixRegex.containsMatchIn(suffix)
    }

    private fun selectPreferredMatch(
        fullText: String,
        matches: List<MatchResult>,
        allowThresholdFallback: Boolean = false,
        formatter: (MatchResult) -> String?
    ): String? {
        var fallback: String? = null
        for (match in matches) {
            val formatted = formatter(match) ?: continue
            val prefix = fullText.substring(0, match.range.first)
            val isThreshold = thresholdPrefixRegex.containsMatchIn(prefix)
            if (!isThreshold) {
                return formatted
            }
            if (allowThresholdFallback && fallback == null) {
                fallback = formatted
            }
        }
        return if (allowThresholdFallback) fallback else null
    }

    fun buildSpokenPhrase(category: AlertCategory, glucoseReading: String?): String {
        val spokenValue = glucoseReading
            ?.replace(Regex("(?i)\\s*(mg/dL|mmol/L)"), "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        return when (category) {
            AlertCategory.URGENT_LOW ->
                if (spokenValue != null) "Urgent low glucose, $spokenValue" else "Urgent low glucose"
            AlertCategory.LOW ->
                if (spokenValue != null) "Low glucose, $spokenValue" else "Low glucose"
            AlertCategory.HIGH ->
                if (spokenValue != null) "High glucose, $spokenValue" else "High glucose"
            AlertCategory.SIGNAL_LOSS ->
                "Libre signal loss"
            AlertCategory.SENSOR_OTHER ->
                if (spokenValue != null) "Libre sensor alert, $spokenValue" else "Libre sensor alert"
        }
    }
}
