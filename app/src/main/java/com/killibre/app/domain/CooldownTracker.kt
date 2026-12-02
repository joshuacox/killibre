package com.killibre.app.domain

import com.killibre.app.data.AlertActionOutcome
import com.killibre.app.data.AlertCategory
import com.killibre.app.data.KillibreSettings
import java.util.Calendar
import java.util.Locale

class CooldownTracker(
    private val duplicateWindowMs: Long = 10_000L
) {
    private val lastTriggeredByCategory = mutableMapOf<AlertCategory, Long>()
    private val recentFingerprints = mutableMapOf<String, Long>()

    @Synchronized
    fun evaluate(
        category: AlertCategory,
        dedupKey: String,
        settings: KillibreSettings,
        nowMs: Long = System.currentTimeMillis(),
        currentHour: Int? = null,
        currentMinute: Int? = null,
        recordIfPlayed: Boolean = true
    ): AlertActionOutcome {
        val config = settings.configFor(category)
        if (!config.enabled || !settings.replacementEnabled) {
            return AlertActionOutcome.SUPPRESSED_DISABLED
        }

        val normalizedKey = dedupKey.trim().lowercase(Locale.US)
        pruneFingerprints(nowMs)
        val lastFingerprintMs = recentFingerprints[normalizedKey]
        if (lastFingerprintMs != null) {
            val elapsed = nowMs - lastFingerprintMs
            if (elapsed in 0L until duplicateWindowMs) {
                return AlertActionOutcome.IGNORED_DUPLICATE
            }
        }

        if (settings.globalSnoozeUntilMs > nowMs) {
            return AlertActionOutcome.SUPPRESSED_SNOOZED
        }

        val categorySnoozeUntil = settings.categorySnoozeUntilMs[category] ?: 0L
        if (categorySnoozeUntil > nowMs) {
            return AlertActionOutcome.SUPPRESSED_SNOOZED
        }

        val (hour, minute) = resolveHourMinute(nowMs, currentHour, currentMinute)
        val inQuietHours = EscalationCalculator.isWithinQuietHours(settings.quietHours, hour, minute)
        if (inQuietHours) {
            val overrides = when (category) {
                AlertCategory.URGENT_LOW -> settings.quietHours.urgentLowAlwaysOverrides
                AlertCategory.LOW -> settings.quietHours.lowAlwaysOverrides
                else -> false
            }
            if (!overrides) {
                return AlertActionOutcome.SUPPRESSED_QUIET_HOURS
            }
        }

        val cooldownMs = config.cooldownMinutes.coerceAtLeast(0) * 60_000L
        val lastTriggered = lastTriggeredByCategory[category]
        if (cooldownMs > 0L && lastTriggered != null) {
            val elapsed = nowMs - lastTriggered
            if (elapsed in 0L until cooldownMs) {
                return AlertActionOutcome.SUPPRESSED_COOLDOWN
            }
        }

        if (recordIfPlayed) {
            lastTriggeredByCategory[category] = nowMs
            recentFingerprints[normalizedKey] = nowMs
        }

        return AlertActionOutcome.PLAYED
    }

    @Synchronized
    fun recordFingerprintOnly(dedupKey: String, nowMs: Long = System.currentTimeMillis()) {
        val normalizedKey = dedupKey.trim().lowercase(Locale.US)
        pruneFingerprints(nowMs)
        recentFingerprints[normalizedKey] = nowMs
    }

    @Synchronized
    fun reset() {
        lastTriggeredByCategory.clear()
        recentFingerprints.clear()
    }

    private fun pruneFingerprints(nowMs: Long) {
        val iterator = recentFingerprints.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val elapsed = nowMs - entry.value
            if (elapsed < 0L || elapsed >= duplicateWindowMs) {
                iterator.remove()
            }
        }
    }

    private fun resolveHourMinute(
        nowMs: Long,
        overrideHour: Int?,
        overrideMinute: Int?
    ): Pair<Int, Int> {
        if (overrideHour != null && overrideMinute != null) {
            return overrideHour to overrideMinute
        }
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return (overrideHour ?: cal.get(Calendar.HOUR_OF_DAY)) to
            (overrideMinute ?: cal.get(Calendar.MINUTE))
    }
}
