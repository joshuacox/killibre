package com.killibre.app

import com.killibre.app.data.AlertCategory
import com.killibre.app.domain.AppOpsParser
import com.killibre.app.shizuku.ShellUserService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellAllowlistAndPriorityTest {

    @Test
    fun allowlistAcceptsSafeAppOpsAndPmAndRejectsUnsafeCommands() {
        assertTrue(ShellUserService.isCommandAllowlisted(listOf("pm", "list", "packages")))
        assertTrue(
            ShellUserService.isCommandAllowlisted(
                listOf("appops", "get", "com.abbott.adc.freestyle.libre.us", AppOpsParser.OP_PLAY_AUDIO)
            )
        )
        assertTrue(
            ShellUserService.isCommandAllowlisted(
                listOf("appops", "set", "com.abbott.adc.freestyle.libre.us", AppOpsParser.OP_PLAY_AUDIO, "deny")
            )
        )
        assertTrue(
            ShellUserService.isCommandAllowlisted(
                listOf("appops", "get", "com.killibre.app", AppOpsParser.OP_RECEIVE_SENSITIVE_NOTIFICATIONS)
            )
        )
        assertTrue(
            ShellUserService.isCommandAllowlisted(
                listOf("appops", "set", "com.killibre.app", AppOpsParser.OP_RECEIVE_SENSITIVE_NOTIFICATIONS, "allow")
            )
        )

        // RECEIVE_SENSITIVE_NOTIFICATIONS is restricted strictly to Killibre itself.
        assertFalse(
            ShellUserService.isCommandAllowlisted(
                listOf("appops", "set", "com.other.app", AppOpsParser.OP_RECEIVE_SENSITIVE_NOTIFICATIONS, "allow")
            )
        )
        assertFalse(
            ShellUserService.isCommandAllowlisted(
                listOf("appops", "set", "com.abbott.adc.freestyle.libre.us", "CAMERA", "deny")
            )
        )
        assertFalse(
            ShellUserService.isCommandAllowlisted(
                listOf("appops", "set", "com.evil; rm -rf /", AppOpsParser.OP_PLAY_AUDIO, "deny")
            )
        )
        assertFalse(ShellUserService.isCommandAllowlisted(listOf("sh", "-c", "id")))
        assertFalse(ShellUserService.isCommandAllowlisted(emptyList()))
    }

    @Test
    fun categoryPriorityFollowsClinicalSeverityOrder() {
        assertTrue(AlertCategory.URGENT_LOW.priority > AlertCategory.LOW.priority)
        assertTrue(AlertCategory.LOW.priority > AlertCategory.HIGH.priority)
        assertTrue(AlertCategory.HIGH.priority > AlertCategory.SIGNAL_LOSS.priority)
        assertTrue(AlertCategory.SIGNAL_LOSS.priority > AlertCategory.SENSOR_OTHER.priority)
    }
}
