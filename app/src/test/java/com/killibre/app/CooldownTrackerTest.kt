package com.killibre.app

import com.killibre.app.data.AlertActionOutcome
import com.killibre.app.data.AlertCategory
import com.killibre.app.data.KillibreSettings
import com.killibre.app.data.QuietHoursConfig
import com.killibre.app.domain.CooldownTracker
import org.junit.Assert.assertEquals
import org.junit.Test

class CooldownTrackerTest {

    @Test
    fun deduplicatesIdenticalAlertsWithinTenSeconds() {
        val tracker = CooldownTracker(duplicateWindowMs = 10_000L)
        val settings = KillibreSettings()

        val first = tracker.evaluate(
            category = AlertCategory.URGENT_LOW,
            dedupKey = "URGENT_LOW|Urgent Low|52 mg/dL",
            settings = settings,
            nowMs = 1_000L,
            currentHour = 12,
            currentMinute = 0
        )
        val duplicate = tracker.evaluate(
            category = AlertCategory.URGENT_LOW,
            dedupKey = "URGENT_LOW|Urgent Low|52 mg/dL",
            settings = settings,
            nowMs = 5_000L,
            currentHour = 12,
            currentMinute = 0
        )
        val afterWindow = tracker.evaluate(
            category = AlertCategory.URGENT_LOW,
            dedupKey = "URGENT_LOW|Urgent Low|52 mg/dL",
            settings = settings,
            nowMs = 12_000L,
            currentHour = 12,
            currentMinute = 0
        )

        assertEquals(AlertActionOutcome.PLAYED, first)
        assertEquals(AlertActionOutcome.IGNORED_DUPLICATE, duplicate)
        assertEquals(AlertActionOutcome.PLAYED, afterWindow)
    }

    @Test
    fun enforcesPerCategoryCooldownAndExpiresCleanly() {
        val tracker = CooldownTracker(duplicateWindowMs = 10_000L)
        val settings = KillibreSettings() // HIGH defaults to 15 min cooldown

        val first = tracker.evaluate(
            category = AlertCategory.HIGH,
            dedupKey = "HIGH|240",
            settings = settings,
            nowMs = 1_000L,
            currentHour = 12,
            currentMinute = 0
        )
        val suppressed = tracker.evaluate(
            category = AlertCategory.HIGH,
            dedupKey = "HIGH|248",
            settings = settings,
            nowMs = 5 * 60_000L,
            currentHour = 12,
            currentMinute = 5
        )
        val expired = tracker.evaluate(
            category = AlertCategory.HIGH,
            dedupKey = "HIGH|255",
            settings = settings,
            nowMs = 16 * 60_000L,
            currentHour = 12,
            currentMinute = 16
        )

        assertEquals(AlertActionOutcome.PLAYED, first)
        assertEquals(AlertActionOutcome.SUPPRESSED_COOLDOWN, suppressed)
        assertEquals(AlertActionOutcome.PLAYED, expired)
    }

    @Test
    fun respectsQuietHoursWithUrgentLowOverrideAndSnoozes() {
        val tracker = CooldownTracker()
        val settings = KillibreSettings(
            quietHours = QuietHoursConfig(
                enabled = true,
                startHour = 23,
                startMinute = 0,
                endHour = 7,
                endMinute = 0,
                urgentLowAlwaysOverrides = true,
                lowAlwaysOverrides = false
            )
        )

        val urgent = tracker.evaluate(
            category = AlertCategory.URGENT_LOW,
            dedupKey = "URGENT|50",
            settings = settings,
            nowMs = 10_000L,
            currentHour = 1,
            currentMinute = 0
        )
        val high = tracker.evaluate(
            category = AlertCategory.HIGH,
            dedupKey = "HIGH|240",
            settings = settings,
            nowMs = 20_000L,
            currentHour = 1,
            currentMinute = 0
        )
        assertEquals(AlertActionOutcome.PLAYED, urgent)
        assertEquals(AlertActionOutcome.SUPPRESSED_QUIET_HOURS, high)

        val snoozedSettings = settings.copy(
            categorySnoozeUntilMs = mapOf(AlertCategory.LOW to 100_000L)
        )
        val snoozed = tracker.evaluate(
            category = AlertCategory.LOW,
            dedupKey = "LOW|68",
            settings = snoozedSettings,
            nowMs = 50_000L,
            currentHour = 12,
            currentMinute = 0
        )
        assertEquals(AlertActionOutcome.SUPPRESSED_SNOOZED, snoozed)
    }

    @Test
    fun handlesBackwardClockJumpsWithoutSuppressingRealAlerts() {
        val tracker = CooldownTracker(duplicateWindowMs = 10_000L)
        val settings = KillibreSettings() // HIGH defaults to 15m cooldown

        val first = tracker.evaluate(
            category = AlertCategory.HIGH,
            dedupKey = "HIGH|240",
            settings = settings,
            nowMs = 100_000L,
            currentHour = 12,
            currentMinute = 0
        )
        assertEquals(AlertActionOutcome.PLAYED, first)

        // Clock stepped backward: neither dedup nor cooldown should suppress.
        val backwardSameKey = tracker.evaluate(
            category = AlertCategory.HIGH,
            dedupKey = "HIGH|240",
            settings = settings,
            nowMs = 50_000L,
            currentHour = 12,
            currentMinute = 0
        )
        assertEquals(AlertActionOutcome.PLAYED, backwardSameKey)

        val backwardDifferentKey = tracker.evaluate(
            category = AlertCategory.HIGH,
            dedupKey = "HIGH|260",
            settings = settings,
            nowMs = 40_000L,
            currentHour = 12,
            currentMinute = 0
        )
        assertEquals(AlertActionOutcome.PLAYED, backwardDifferentKey)
    }

    @Test
    fun recordFingerprintOnlyDeduplicatesWithoutStartingCategoryCooldown() {
        val tracker = CooldownTracker(duplicateWindowMs = 10_000L)
        val settings = KillibreSettings() // HIGH defaults to 15m cooldown

        tracker.recordFingerprintOnly("HIGH|242 mg/dL", nowMs = 1_000L)

        val duplicate = tracker.evaluate(
            category = AlertCategory.HIGH,
            dedupKey = "HIGH|242 mg/dL",
            settings = settings,
            nowMs = 5_000L,
            currentHour = 12,
            currentMinute = 0
        )
        assertEquals(AlertActionOutcome.IGNORED_DUPLICATE, duplicate)

        val distinctHigh = tracker.evaluate(
            category = AlertCategory.HIGH,
            dedupKey = "HIGH|250 mg/dL",
            settings = settings,
            nowMs = 5_000L,
            currentHour = 12,
            currentMinute = 0
        )
        assertEquals(AlertActionOutcome.PLAYED, distinctHigh)
    }
}
