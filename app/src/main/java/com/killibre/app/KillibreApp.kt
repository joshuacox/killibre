package com.killibre.app

import android.app.Application
import com.killibre.app.alerts.AlertDispatcher
import com.killibre.app.alerts.AlertPlayer
import com.killibre.app.alerts.NotificationChannels
import com.killibre.app.data.SettingsRepository
import com.killibre.app.domain.CooldownTracker
import com.killibre.app.shizuku.AppOpsController
import com.killibre.app.shizuku.LibrePackageDetector
import com.killibre.app.shizuku.RootShellExecutor
import com.killibre.app.shizuku.ShizukuManager

class KillibreApp : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var shizukuManager: ShizukuManager
        private set

    lateinit var rootShellExecutor: RootShellExecutor
        private set

    lateinit var appOpsController: AppOpsController
        private set

    lateinit var packageDetector: LibrePackageDetector
        private set

    lateinit var cooldownTracker: CooldownTracker
        private set

    lateinit var alertPlayer: AlertPlayer
        private set

    lateinit var alertDispatcher: AlertDispatcher
        private set

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureCreated(this)

        settingsRepository = SettingsRepository(this)
        shizukuManager = ShizukuManager(this)
        rootShellExecutor = RootShellExecutor()
        appOpsController = AppOpsController(shizukuManager, rootShellExecutor)
        packageDetector = LibrePackageDetector(this, appOpsController)
        cooldownTracker = CooldownTracker()
        alertPlayer = AlertPlayer(this)
        alertDispatcher = AlertDispatcher(this, settingsRepository, cooldownTracker, alertPlayer)
    }

    override fun onTerminate() {
        alertPlayer.stopAll(cancelNotification = false)
        shizukuManager.dispose()
        super.onTerminate()
    }
}
