package com.killibre.app

import com.killibre.app.data.QuietHoursConfig
import com.killibre.app.domain.EscalationCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EscalationCalculatorTest {

    @Test
    fun nonEscalatingReturnsTargetImmediately() {
        val vol = EscalationCalculator.volumeAtElapsedMs(
            startPercent = 20,
            targetPercent = 75,
            durationSeconds = 30,
            elapsedMs = 0L,
            escalating = false
        )
        assertEquals(0.75f, vol, 0.0001f)
    }

    @Test
    fun escalatingRampsSmoothlyFromStartToTarget() {
        val start = EscalationCalculator.volumeAtElapsedMs(
            startPercent = 20,
            targetPercent = 100,
            durationSeconds = 20,
            elapsedMs = 0L,
            escalating = true
        )
        val mid = EscalationCalculator.volumeAtElapsedMs(
            startPercent = 20,
            targetPercent = 100,
            durationSeconds = 20,
            elapsedMs = 10_000L,
            escalating = true
        )
        val end = EscalationCalculator.volumeAtElapsedMs(
            startPercent = 20,
            targetPercent = 100,
            durationSeconds = 20,
            elapsedMs = 20_000L,
            escalating = true
        )
        val beyond = EscalationCalculator.volumeAtElapsedMs(
            startPercent = 20,
            targetPercent = 100,
            durationSeconds = 20,
            elapsedMs = 45_000L,
            escalating = true
        )

        assertEquals(0.20f, start, 0.0001f)
        // Quadratic ease-in at t=0.5 gives 0.25 of delta -> 0.20 + 0.80 * 0.25 = 0.40
        assertEquals(0.40f, mid, 0.0001f)
        assertEquals(1.00f, end, 0.0001f)
        assertEquals(1.00f, beyond, 0.0001f)
    }

    @Test
    fun quietHoursHandlesOvernightAndSameDayWindows() {
        val overnight = QuietHoursConfig(
            enabled = true,
            startHour = 23,
            startMinute = 0,
            endHour = 7,
            endMinute = 0
        )
        assertTrue(EscalationCalculator.isWithinQuietHours(overnight, 23, 0))
        assertTrue(EscalationCalculator.isWithinQuietHours(overnight, 2, 30))
        assertFalse(EscalationCalculator.isWithinQuietHours(overnight, 7, 0))
        assertFalse(EscalationCalculator.isWithinQuietHours(overnight, 14, 0))

        val sameDay = QuietHoursConfig(
            enabled = true,
            startHour = 13,
            startMinute = 0,
            endHour = 15,
            endMinute = 30
        )
        assertTrue(EscalationCalculator.isWithinQuietHours(sameDay, 14, 15))
        assertFalse(EscalationCalculator.isWithinQuietHours(sameDay, 12, 59))
        assertFalse(EscalationCalculator.isWithinQuietHours(sameDay, 15, 30))
    }
}
