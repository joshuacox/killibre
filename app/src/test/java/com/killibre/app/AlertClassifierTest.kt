package com.killibre.app

import com.killibre.app.data.AlertCategory
import com.killibre.app.data.defaultCategoryConfigs
import com.killibre.app.domain.AlertClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertClassifierTest {

    @Test
    fun classifiesUrgentLowAndPrefersActualReadingOverThreshold() {
        val parsed = AlertClassifier.classify(
            title = "Urgent Low Glucose Alarm",
            text = "Glucose is 52 mg/dL (below 55 mg/dL)",
            channelId = "urgent_low",
            isOngoing = false
        )

        assertEquals(AlertCategory.URGENT_LOW, parsed.category)
        assertEquals("52 mg/dL", parsed.glucoseValue)
        assertEquals("Urgent low glucose, 52", parsed.spokenText)
        assertFalse(parsed.isOngoingStatusOnly)
    }

    @Test
    fun classifiesLowGlucoseInMmolL() {
        val parsed = AlertClassifier.classify(
            title = "Low Glucose",
            text = "Your glucose is 3.4 mmol/L",
            channelId = "low_glucose",
            isOngoing = false
        )

        assertEquals(AlertCategory.LOW, parsed.category)
        assertEquals("3.4 mmol/L", parsed.glucoseValue)
        assertEquals("Low glucose, 3.4", parsed.spokenText)
        assertFalse(parsed.isOngoingStatusOnly)
    }

    @Test
    fun classifiesHighGlucoseAndSignalLoss() {
        val high = AlertClassifier.classify(
            title = "High Glucose Alarm",
            text = "Glucose 242 mg/dL",
            channelId = null,
            isOngoing = false
        )
        assertEquals(AlertCategory.HIGH, high.category)
        assertEquals("242 mg/dL", high.glucoseValue)
        assertEquals("High glucose, 242", high.spokenText)

        val signal = AlertClassifier.classify(
            title = "Signal Loss",
            text = "Sensor signal lost for 20 minutes",
            channelId = "signal_loss",
            isOngoing = false
        )
        assertEquals(AlertCategory.SIGNAL_LOSS, signal.category)
        assertNull(signal.glucoseValue)
        assertEquals("Libre signal loss", signal.spokenText)
    }

    @Test
    fun ignoresRoutineOngoingStatusNotification() {
        val ongoingStatus = AlertClassifier.classify(
            title = "FreeStyle Libre 3",
            text = "Monitoring active · 118 mg/dL",
            channelId = "ongoing_status",
            isOngoing = true
        )

        assertTrue(ongoingStatus.isOngoingStatusOnly)
    }

    @Test
    fun doesNotIgnoreUrgentLowEvenWhenFlaggedOngoing() {
        val ongoingUrgent = AlertClassifier.classify(
            title = "Urgent Low Glucose",
            text = "48 mg/dL",
            channelId = "urgent_low",
            isOngoing = true
        )

        assertEquals(AlertCategory.URGENT_LOW, ongoingUrgent.category)
        assertEquals("48 mg/dL", ongoingUrgent.glucoseValue)
        assertFalse(ongoingUrgent.isOngoingStatusOnly)
    }

    @Test
    fun customKeywordsOverrideDefaultCategory() {
        val defaults = defaultCategoryConfigs()
        val configs = defaults + (
            AlertCategory.LOW to defaults.getValue(AlertCategory.LOW).copy(
                customKeywords = "night drop, gentle dip"
            )
            )

        val parsed = AlertClassifier.classify(
            title = "Sensor Notice",
            text = "Night drop detected at 74 mg/dL",
            channelId = null,
            isOngoing = true,
            configs = configs
        )

        assertEquals(AlertCategory.LOW, parsed.category)
        assertEquals("74 mg/dL", parsed.glucoseValue)
        assertFalse(parsed.isOngoingStatusOnly)
    }

    @Test
    fun classifiesAbbottUnifiedWordingAndNumericUrgentFallback() {
        val lowAlarm = AlertClassifier.classify(
            title = "Low Alarm",
            text = "65 mg/dL",
            channelId = "low_alarm",
            isOngoing = false
        )
        assertEquals(AlertCategory.LOW, lowAlarm.category)
        assertEquals("65 mg/dL", lowAlarm.glucoseValue)

        val highAlarm = AlertClassifier.classify(
            title = "High Alarm",
            text = "265 mg/dL",
            channelId = "high_alarm",
            isOngoing = false
        )
        assertEquals(AlertCategory.HIGH, highAlarm.category)
        assertEquals("265 mg/dL", highAlarm.glucoseValue)

        val standaloneLow = AlertClassifier.classify(
            title = "Libre",
            text = "Low: 65 mg/dL",
            channelId = null,
            isOngoing = false
        )
        assertEquals(AlertCategory.LOW, standaloneLow.category)
        assertEquals("65 mg/dL", standaloneLow.glucoseValue)

        val numericUrgent = AlertClassifier.classify(
            title = "Sensor Reading",
            text = "Current reading: 49 mg/dL",
            channelId = null,
            isOngoing = false
        )
        assertEquals(AlertCategory.URGENT_LOW, numericUrgent.category)
        assertEquals("49 mg/dL", numericUrgent.glucoseValue)

        val bluetoothOff = AlertClassifier.classify(
            title = "Alarms Unavailable",
            text = "Bluetooth is off. Turn on Bluetooth to receive alarms.",
            channelId = "alarms_unavailable",
            isOngoing = false
        )
        assertEquals(AlertCategory.SIGNAL_LOSS, bluetoothOff.category)
    }

    @Test
    fun classifiesCriticalAndHypoKeywordsWithoutAlarmKeyword() {
        val criticalAlert = AlertClassifier.classify(
            title = "Critical Notice",
            text = "Severe hypo detected",
            channelId = null,
            isOngoing = true
        )
        assertEquals(AlertCategory.URGENT_LOW, criticalAlert.category)
        assertFalse(criticalAlert.isOngoingStatusOnly)
    }

    @Test
    fun avoidsFalseGlucoseReadingsFromTimesDurationsVersionsAndPercentages() {
        val clockTime = AlertClassifier.classify(
            title = "Glucose Check",
            text = "Check glucose at 10:45 AM",
            channelId = null,
            isOngoing = false
        )
        assertNull(clockTime.glucoseValue)
        assertEquals(AlertCategory.SENSOR_OTHER, clockTime.category)

        val duration = AlertClassifier.classify(
            title = "Sensor Notice",
            text = "Sensor reading unavailable for 45 minutes — check glucose",
            channelId = null,
            isOngoing = false
        )
        assertNull(duration.glucoseValue)
        assertEquals(AlertCategory.SENSOR_OTHER, duration.category)

        assertNull(AlertClassifier.extractGlucoseReading("Glucose app version 4.10.2"))
        assertNull(AlertClassifier.extractGlucoseReading("Sensor battery at 45% glucose notice"))
    }

    @Test
    fun prioritizesSignalLossOverBodyDisclaimersAndAvoidsBatteryAndCriticalSensorFalsePositives() {
        val alarmsUnavailable = AlertClassifier.classify(
            title = "Alarms Unavailable",
            text = "Bluetooth is off. Turn on Bluetooth to receive Urgent Low, Low, or High Glucose Alarms.",
            channelId = "alerts",
            isOngoing = false
        )
        assertEquals(AlertCategory.SIGNAL_LOSS, alarmsUnavailable.category)

        val lowBattery = AlertClassifier.classify(
            title = "Low Battery",
            text = "Libre sensor battery is low",
            channelId = "system_alerts",
            isOngoing = false
        )
        assertEquals(AlertCategory.SENSOR_OTHER, lowBattery.category)

        val criticalError = AlertClassifier.classify(
            title = "Critical Sensor Error: Replace Sensor",
            text = "Sensor cannot provide glucose readings. Replace sensor.",
            channelId = null,
            isOngoing = false
        )
        assertEquals(AlertCategory.SENSOR_OTHER, criticalError.category)
    }

    @Test
    fun treatsAbbottOngoingStatusOnAlertsChannelAsOngoingStatusOnly() {
        val ongoingOnAlertsChannel = AlertClassifier.classify(
            title = "FreeStyle Libre",
            text = "Monitoring active · 118 mg/dL",
            channelId = "glucose_alarms_and_system_alarms",
            isOngoing = true
        )
        assertTrue(ongoingOnAlertsChannel.isOngoingStatusOnly)

        val ongoingOnShortAlertsChannel = AlertClassifier.classify(
            title = "FreeStyle Libre",
            text = "Monitoring active",
            channelId = "alerts",
            isOngoing = true
        )
        assertTrue(ongoingOnShortAlertsChannel.isOngoingStatusOnly)
    }

    @Test
    fun supportsCgmLoHiAndDoesNotReportThresholdsAsActualReadings() {
        val lo = AlertClassifier.classify(
            title = "Sensor Reading",
            text = "Glucose: LO",
            channelId = null,
            isOngoing = false
        )
        assertEquals(AlertCategory.URGENT_LOW, lo.category)

        val hi = AlertClassifier.classify(
            title = "Sensor Reading",
            text = "Glucose: HI",
            channelId = null,
            isOngoing = false
        )
        assertEquals(AlertCategory.HIGH, hi.category)

        val thresholdOnly = AlertClassifier.classify(
            title = "Urgent Low Glucose",
            text = "Glucose is below 55 mg/dL",
            channelId = "urgent_low",
            isOngoing = false
        )
        assertEquals(AlertCategory.URGENT_LOW, thresholdOnly.category)
        assertNull(thresholdOnly.glucoseValue)
        assertEquals("Urgent low glucose", thresholdOnly.spokenText)
    }
}
