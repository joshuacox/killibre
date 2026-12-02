package com.killibre.app.alerts

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.killibre.app.KillibreApp
import com.killibre.app.shizuku.LibrePackageDetector
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

data class ActiveNotificationSnapshot(
    val packageName: String,
    val channelId: String?,
    val title: String,
    val text: String,
    val isOngoing: Boolean,
    val postTimeMs: Long
)

data class ListenerDiagnostics(
    val isConnected: Boolean = false,
    val totalActiveNotifications: Int = 0,
    val targetActiveNotifications: List<ActiveNotificationSnapshot> = emptyList(),
    val lastAnyNotificationMs: Long = 0L,
    val lastSnapshotRefreshMs: Long = 0L
)

class LibreNotificationListenerService : NotificationListenerService() {

    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val listenerScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + exceptionHandler
    )
    private val diagnosticsLock = Any()
    private var diagnosticsJob: Job? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
        _diagnostics.update { it.copy(isConnected = true) }
        updateDiagnosticsSnapshot()
    }

    override fun onListenerDisconnected() {
        if (instanceRef?.get() === this) {
            instanceRef = null
            _isConnected.value = false
            _diagnostics.update { it.copy(isConnected = false) }
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val app = applicationContext as? KillibreApp ?: return
        val notification = sbn.notification ?: return

        _isConnected.value = true
        _diagnostics.update {
            it.copy(
                isConnected = true,
                lastAnyNotificationMs = System.currentTimeMillis()
            )
        }

        val pkg = sbn.packageName.orEmpty()
        if (pkg.isBlank() || pkg == packageName) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val cachedTarget = app.settingsRepository.getCachedSettings()?.targetPackageName
        val isPotentialTarget = cachedTarget == null ||
            pkg.equals(cachedTarget, ignoreCase = true) ||
            LibrePackageDetector.matchesLibreSignature(pkg, pkg)
        if (!isPotentialTarget) return

        val extracted = runCatching { extractNotificationFields(sbn, notification) }
            .getOrElse {
                val ongoingFlag = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE
                ExtractedFields(
                    title = "",
                    body = "",
                    isOngoing = sbn.isOngoing || (notification.flags and ongoingFlag) != 0
                )
            }
        val key = sbn.key
        val channelId = notification.channelId

        updateDiagnosticsSnapshot()

        listenerScope.launch {
            app.alertDispatcher.handleNotification(
                packageName = pkg,
                channelId = channelId,
                title = extracted.title,
                text = extracted.body,
                isOngoing = extracted.isOngoing,
                isSimulated = false,
                onAutoDismissSource = {
                    runCatching { cancelNotification(key) }
                }
            )
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        val pkg = sbn?.packageName.orEmpty()
        val app = applicationContext as? KillibreApp
        val cachedTarget = app?.settingsRepository?.getCachedSettings()?.targetPackageName
        val isRelevant = pkg.isNotBlank() && pkg != packageName && (
            cachedTarget == null ||
                pkg.equals(cachedTarget, ignoreCase = true) ||
                LibrePackageDetector.matchesLibreSignature(pkg, pkg)
            )
        if (isRelevant) {
            updateDiagnosticsSnapshot()
        }
    }

    private fun updateDiagnosticsSnapshot() {
        val app = applicationContext as? KillibreApp
        synchronized(diagnosticsLock) {
            diagnosticsJob?.cancel()
            diagnosticsJob = listenerScope.launch {
                val targetPkg = runCatching {
                    app?.settingsRepository?.getCachedSettings()?.targetPackageName
                        ?: app?.settingsRepository?.getSettings()?.targetPackageName
                }.getOrNull().orEmpty()

                val active = runCatching { activeNotifications?.toList() }.getOrNull().orEmpty()

                val targetSnaps = active.filter { sbn ->
                    val pkg = sbn.packageName.orEmpty()
                    pkg != packageName && (
                        (targetPkg.isNotBlank() && pkg.equals(targetPkg, ignoreCase = true)) ||
                            LibrePackageDetector.matchesLibreSignature(pkg, pkg)
                        )
                }.mapNotNull { sbn ->
                    val notif = sbn.notification ?: return@mapNotNull null
                    val extracted = runCatching { extractNotificationFields(sbn, notif) }
                        .getOrNull()
                        ?: return@mapNotNull null
                    ActiveNotificationSnapshot(
                        packageName = sbn.packageName.orEmpty(),
                        channelId = notif.channelId,
                        title = extracted.title,
                        text = extracted.body,
                        isOngoing = extracted.isOngoing,
                        postTimeMs = sbn.postTime
                    )
                }

                _diagnostics.update {
                    it.copy(
                        isConnected = _isConnected.value,
                        totalActiveNotifications = active.size,
                        targetActiveNotifications = targetSnaps,
                        lastSnapshotRefreshMs = System.currentTimeMillis()
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        if (instanceRef?.get() === this) {
            instanceRef = null
            _isConnected.value = false
            _diagnostics.update { it.copy(isConnected = false) }
        }
        listenerScope.cancel()
        super.onDestroy()
    }

    private data class ExtractedFields(
        val title: String,
        val body: String,
        val isOngoing: Boolean
    )

    private fun extractNotificationFields(
        sbn: StatusBarNotification,
        notification: Notification
    ): ExtractedFields {
        val extras = notification.extras
        val rawTitles = listOfNotNull(
            extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()
        ).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        val title = rawTitles.maxByOrNull { it.length }.orEmpty()
        val secondaryTitles = rawTitles.filter { other ->
            other != title && !title.contains(other, ignoreCase = true)
        }

        val textLines = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val candidateParts = buildList {
            addAll(secondaryTitles)
            extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.let { add(it) }
            extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.let { add(it) }
            extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.let { add(it) }
            extras?.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()?.let { add(it) }
            extras?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.let { add(it) }
            addAll(textLines)
            notification.tickerText?.toString()?.let { add(it) }
        }
            .map { it.trim() }
            .filter {
                it.isNotEmpty() &&
                    !it.equals(title, ignoreCase = true) &&
                    !title.contains(it, ignoreCase = true)
            }
            .distinct()

        val bodyParts = candidateParts.filterIndexed { index, part ->
            candidateParts.withIndex().none { (otherIndex, other) ->
                otherIndex != index &&
                    other.length > part.length &&
                    other.contains(part, ignoreCase = true)
            }
        }

        val body = bodyParts.joinToString(" · ")
        val ongoingFlag = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE
        val isOngoing = sbn.isOngoing || (notification.flags and ongoingFlag) != 0

        return ExtractedFields(title = title, body = body, isOngoing = isOngoing)
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<LibreNotificationListenerService>? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _diagnostics = MutableStateFlow(ListenerDiagnostics())
        val diagnostics: StateFlow<ListenerDiagnostics> = _diagnostics.asStateFlow()

        fun refreshActiveSnapshot() {
            instanceRef?.get()?.updateDiagnosticsSnapshot()
        }
    }
}
