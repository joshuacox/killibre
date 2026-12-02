package com.killibre.app.alerts

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.killibre.app.KillibreApp
import com.killibre.app.MainActivity
import com.killibre.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Optional foreground-priority booster for active alert playback.
 * Does not own or cancel the user-visible replacement alert notification (ID 3001).
 */
class AlertPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null
    private var lastStartId: Int = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        NotificationChannels.ensureCreated(this)

        val app = application as KillibreApp
        val currentTitle = intent?.getStringExtra(EXTRA_TITLE)?.ifBlank { null }
            ?: app.alertPlayer.activeAlert.value?.title
            ?: "Killibre alert playback"

        val foregroundResult = runCatching {
            ServiceCompat.startForeground(
                this,
                SERVICE_NOTIFICATION_ID,
                buildBoosterNotification(currentTitle),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        }
        if (foregroundResult.isFailure) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_STOP_BOOSTER || app.alertPlayer.activeAlert.value == null) {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            app.alertPlayer.activeAlert.collectLatest { active ->
                if (active == null) {
                    stopSelfSafely()
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun stopSelfSafely() {
        monitorJob?.cancel()
        monitorJob = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(lastStartId)
    }

    private fun buildBoosterNotification(title: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            20,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NotificationChannels.CHANNEL_PLAYBACK_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_killibre)
            .setContentTitle("Playing replacement alert")
            .setContentText(title)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOngoing(true)
            .setContentIntent(openPending)
            .build()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val SERVICE_NOTIFICATION_ID = 3002
        const val ACTION_START_BOOSTER = "com.killibre.app.action.START_BOOSTER"
        const val ACTION_STOP_BOOSTER = "com.killibre.app.action.STOP_BOOSTER"
        const val EXTRA_TITLE = "extra_title"

        fun tryStartBooster(context: Context, title: String): Throwable? {
            val intent = Intent(context, AlertPlaybackService::class.java).apply {
                action = ACTION_START_BOOSTER
                putExtra(EXTRA_TITLE, title)
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.exceptionOrNull()
        }

        fun stopBooster(context: Context) {
            runCatching {
                context.stopService(Intent(context, AlertPlaybackService::class.java))
            }
        }
    }
}
