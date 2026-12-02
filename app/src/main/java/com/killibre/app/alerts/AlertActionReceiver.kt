package com.killibre.app.alerts

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.killibre.app.KillibreApp
import com.killibre.app.data.AlertCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlertActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val categoryName = intent.getStringExtra(EXTRA_CATEGORY)
        val category = AlertCategory.entries.firstOrNull { it.name == categoryName }
        val notificationId = intent.getIntExtra(
            EXTRA_NOTIFICATION_ID,
            AlertPlayer.ALERT_NOTIFICATION_ID
        )

        val app = context.applicationContext as KillibreApp
        if (notificationId == AlertPlayer.ALERT_NOTIFICATION_ID) {
            app.alertPlayer.stopAll(cancelNotification = true, notificationId = notificationId)
            AlertPlaybackService.stopBooster(context)
        } else {
            context.getSystemService(NotificationManager::class.java)?.cancel(notificationId)
            if (category != null) {
                app.alertPlayer.stopAudioOnly(expectedCategory = category)
            }
        }

        val snoozeMinutes = when (action) {
            ACTION_SNOOZE_15M -> 15
            ACTION_SNOOZE_60M -> 60
            else -> null
        }

        if (snoozeMinutes != null && category != null) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    runCatching {
                        app.settingsRepository.snoozeCategory(category, snoozeMinutes)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_DISMISS = "com.killibre.app.action.DISMISS"
        const val ACTION_SNOOZE_15M = "com.killibre.app.action.SNOOZE_15M"
        const val ACTION_SNOOZE_60M = "com.killibre.app.action.SNOOZE_60M"
        const val EXTRA_CATEGORY = "extra_category"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        fun createIntent(
            context: Context,
            action: String,
            category: AlertCategory,
            notificationId: Int = AlertPlayer.ALERT_NOTIFICATION_ID
        ): Intent = Intent(context, AlertActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_CATEGORY, category.name)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
    }
}
