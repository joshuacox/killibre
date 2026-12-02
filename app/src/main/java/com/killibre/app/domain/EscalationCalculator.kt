package com.killibre.app.domain

import com.killibre.app.data.QuietHoursConfig

object EscalationCalculator {

    fun volumeAtElapsedMs(
        startPercent: Int,
        targetPercent: Int,
        durationSeconds: Int,
        elapsedMs: Long,
        escalating: Boolean
    ): Float {
        val clampedTarget = targetPercent.coerceIn(0, 100) / 100f
        if (!escalating || durationSeconds <= 0) {
            return clampedTarget
        }

        val clampedStart = startPercent.coerceIn(0, targetPercent.coerceIn(0, 100)) / 100f
        if (elapsedMs <= 0L) {
            return clampedStart
        }

        val totalMs = durationSeconds.toDouble() * 1000.0
        val progress = (elapsedMs.toDouble() / totalMs).coerceIn(0.0, 1.0)
        // Smooth quadratic ease-in ramp so initial wake-up alerts start genuinely gentle.
        val eased = (progress * progress).toFloat()
        return (clampedStart + (clampedTarget - clampedStart) * eased).coerceIn(0f, 1f)
    }

    fun isWithinQuietHours(
        config: QuietHoursConfig,
        currentHour: Int,
        currentMinute: Int
    ): Boolean {
        if (!config.enabled) return false

        val currentTotal = (currentHour.coerceIn(0, 23) * 60) + currentMinute.coerceIn(0, 59)
        val startTotal = (config.startHour.coerceIn(0, 23) * 60) + config.startMinute.coerceIn(0, 59)
        val endTotal = (config.endHour.coerceIn(0, 23) * 60) + config.endMinute.coerceIn(0, 59)

        if (startTotal == endTotal) {
            return true
        }

        return if (startTotal < endTotal) {
            currentTotal in startTotal until endTotal
        } else {
            currentTotal >= startTotal || currentTotal < endTotal
        }
    }
}
