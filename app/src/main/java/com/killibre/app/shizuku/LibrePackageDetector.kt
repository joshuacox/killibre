package com.killibre.app.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import com.killibre.app.data.DetectedPackage
import com.killibre.app.data.ExecutionBackend
import java.util.Locale

class LibrePackageDetector(
    private val context: Context,
    private val appOpsController: AppOpsController
) {

    suspend fun detectPackages(backend: ExecutionBackend): List<DetectedPackage> {
        val pm = context.packageManager
        val discovered = linkedMapOf<String, DetectedPackage>()

        val installedApps = runCatching {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        }.getOrDefault(emptyList())

        for (appInfo in installedApps) {
            val pkg = appInfo.packageName
            if (pkg == context.packageName) continue
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
            if (Companion.matchesLibreSignature(pkg, label)) {
                discovered[pkg] = DetectedPackage(
                    packageName = pkg,
                    appLabel = label,
                    isInstalled = true
                )
            }
        }

        if (backend != ExecutionBackend.PC_ADB_ONLY) {
            val shellPackages = appOpsController.listPackagesViaShell(backend)
            for (pkg in shellPackages) {
                if (pkg == context.packageName) continue
                if (Companion.matchesLibreSignature(pkg, pkg) && !discovered.containsKey(pkg)) {
                    discovered[pkg] = DetectedPackage(
                        packageName = pkg,
                        appLabel = pkg,
                        isInstalled = true
                    )
                }
            }
        }

        val sortedInstalled = discovered.values.sortedWith(
            compareBy<DetectedPackage> { priorityRank(it.packageName) }
                .thenBy { it.packageName }
        )

        if (sortedInstalled.isNotEmpty()) {
            return sortedInstalled
        }

        return commonRegionalPresets.map { pkg ->
            DetectedPackage(
                packageName = pkg,
                appLabel = presetLabel(pkg),
                isInstalled = false
            )
        }
    }

    private fun priorityRank(pkg: String): Int {
        val p = pkg.lowercase(Locale.US)
        return when {
            isFollowerApp(pkg) -> 4
            p.startsWith("com.freestylelibre3.app") -> 0
            p.startsWith("com.abbott.adc.freestyle.libre") -> 1
            p.startsWith("com.freestylelibre") -> 2
            else -> 3
        }
    }

    private fun presetLabel(pkg: String): String {
        val suffix = pkg.substringAfterLast('.').uppercase(Locale.US)
        return when {
            pkg.startsWith("com.abbott.adc.freestyle.libre") -> "FreeStyle Libre Unified ($suffix)"
            else -> "FreeStyle Libre 3 ($suffix)"
        }
    }

    companion object {
        fun isFollowerApp(packageName: String): Boolean =
            packageName.lowercase(Locale.US).contains("librelinkup")

        fun matchesLibreSignature(packageName: String, label: String = packageName): Boolean {
            val p = packageName.lowercase(Locale.US)
            val l = label.lowercase(Locale.US)
            return p.contains("freestylelibre") ||
                p.contains("libre3") ||
                p.contains("librelink") ||
                (p.contains("abbott") && p.contains("libre")) ||
                l.contains("freestyle libre") ||
                l.contains("libre 3")
        }

        val commonRegionalPresets = listOf(
            "com.freestylelibre3.app.us",
            "com.freestylelibre3.app.ca",
            "com.freestylelibre3.app.gb",
            "com.freestylelibre3.app.de",
            "com.freestylelibre3.app.eu",
            "com.freestylelibre3.app.au",
            "com.freestylelibre3.app.fr",
            "com.freestylelibre3.app.nl",
            "com.freestylelibre3.app.se",
            "com.freestylelibre3.app.no",
            "com.abbott.adc.freestyle.libre.us"
        )

        fun openAppNotificationSettings(context: Context, packageName: String): Boolean {
            val notificationIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching {
                context.startActivity(notificationIntent)
                true
            }.getOrDefault(false)
            if (started) return true

            val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(detailsIntent)
                true
            }.getOrDefault(false)
        }
    }
}
