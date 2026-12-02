package com.killibre.app.alerts

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

object NotificationChannels {
    private const val LEGACY_CHANNEL_ALERT_CONTROL = "killibre_alert_control"
    const val CHANNEL_ALERT_CONTROL = "killibre_alert_control_v2"
    const val CHANNEL_PLAYBACK_SERVICE = "killibre_playback_service"

    fun ensureCreated(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.deleteNotificationChannel(LEGACY_CHANNEL_ALERT_CONTROL)

        val alertControl = NotificationChannel(
            CHANNEL_ALERT_CONTROL,
            "Killibre Replacement Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Interactive Dismiss and Snooze controls while Killibre plays a replacement alert."
            setSound(null, null)
            enableVibration(false)
            setShowBadge(true)
            setBypassDnd(true)
        }

        val playbackService = NotificationChannel(
            CHANNEL_PLAYBACK_SERVICE,
            "Killibre Background Playback",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Silent foreground service status for custom alert playback."
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }

        manager.createNotificationChannels(listOf(alertControl, playbackService))
    }
}
