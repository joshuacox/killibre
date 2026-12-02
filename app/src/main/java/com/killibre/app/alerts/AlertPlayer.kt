package com.killibre.app.alerts

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import com.killibre.app.MainActivity
import com.killibre.app.R
import com.killibre.app.data.AlertCategory
import com.killibre.app.data.AlertCategoryConfig
import com.killibre.app.data.SoundMode
import com.killibre.app.data.VibrationPattern
import com.killibre.app.domain.EscalationCalculator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class ActiveAlertState(
    val category: AlertCategory,
    val title: String,
    val body: String,
    val spokenText: String,
    val isTest: Boolean,
    val currentVolumePercent: Int,
    val startedAtMs: Long
)

class AlertPlayer(private val context: Context) {

    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val playerScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler
    )

    private val _activeAlert = MutableStateFlow<ActiveAlertState?>(null)
    val activeAlert: StateFlow<ActiveAlertState?> = _activeAlert.asStateFlow()

    private val sessionLock = Any()
    private val sessionCounter = AtomicLong(0L)
    private var playbackJob: Job? = null

    private val mediaPlayerLock = Any()
    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null

    @Volatile
    private var currentVolume: Float = 0.5f

    @Volatile
    private var isTtsSpeaking: Boolean = false

    fun postAlertNotification(
        category: AlertCategory,
        title: String,
        body: String,
        spokenText: String,
        notificationId: Int = ALERT_NOTIFICATION_ID
    ) {
        NotificationChannels.ensureCreated(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val baseRequestCode = notificationId * 10
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            baseRequestCode,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = AlertActionReceiver.createIntent(
            context = context,
            action = AlertActionReceiver.ACTION_DISMISS,
            category = category,
            notificationId = notificationId
        )
        val dismissPending = PendingIntent.getBroadcast(
            context,
            baseRequestCode + 1,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snooze15Intent = AlertActionReceiver.createIntent(
            context = context,
            action = AlertActionReceiver.ACTION_SNOOZE_15M,
            category = category,
            notificationId = notificationId
        )
        val snooze15Pending = PendingIntent.getBroadcast(
            context,
            baseRequestCode + 2,
            snooze15Intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snooze60Intent = AlertActionReceiver.createIntent(
            context = context,
            action = AlertActionReceiver.ACTION_SNOOZE_60M,
            category = category,
            notificationId = notificationId
        )
        val snooze60Pending = PendingIntent.getBroadcast(
            context,
            baseRequestCode + 3,
            snooze60Intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val displayTitle = title.ifBlank { "${category.displayName} Alert" }
        val displayBody = body.ifBlank { spokenText.ifBlank { "Killibre ${category.displayName} alert" } }

        val notification = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_ALERT_CONTROL)
            .setSmallIcon(R.drawable.ic_stat_killibre)
            .setContentTitle(displayTitle)
            .setContentText(displayBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(displayBody))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(false)
            .setAutoCancel(true)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(openPending)
            .setDeleteIntent(dismissPending)
            .addAction(0, "Dismiss", dismissPending)
            .addAction(0, "Snooze 15m", snooze15Pending)
            .addAction(0, "Snooze 1h", snooze60Pending)
            .build()

        runCatching {
            manager.notify(notificationId, notification)
        }
    }

    fun startAlert(
        category: AlertCategory,
        config: AlertCategoryConfig,
        title: String,
        body: String,
        spokenText: String,
        isTest: Boolean,
        suppressAudioForDnd: Boolean = false
    ) {
        if (suppressAudioForDnd) {
            postAlertNotification(
                category = category,
                title = title,
                body = body,
                spokenText = spokenText,
                notificationId = DND_NOTIFICATION_ID
            )
            return
        }

        postAlertNotification(
            category = category,
            title = title,
            body = body,
            spokenText = spokenText,
            notificationId = ALERT_NOTIFICATION_ID
        )

        if (config.soundMode == SoundMode.SILENT &&
            !config.ttsEnabled &&
            config.vibrationPattern == VibrationPattern.NONE
        ) {
            return
        }

        val initialVolume = EscalationCalculator.volumeAtElapsedMs(
            startPercent = config.escalationStartPercent,
            targetPercent = config.volumePercent,
            durationSeconds = config.escalationDurationSeconds,
            elapsedMs = 0L,
            escalating = config.escalating
        )

        synchronized(sessionLock) {
            val mySessionId = sessionCounter.incrementAndGet()
            val prevJob = playbackJob
            prevJob?.cancel()
            isTtsSpeaking = false
            currentVolume = initialVolume

            _activeAlert.value = ActiveAlertState(
                category = category,
                title = title.ifBlank { "${category.displayName} Alert" },
                body = body,
                spokenText = spokenText,
                isTest = isTest,
                currentVolumePercent = (initialVolume * 100).toInt(),
                startedAtMs = System.currentTimeMillis()
            )

            playbackJob = playerScope.launch {
                if (prevJob != null) {
                    withTimeoutOrNull(1_500L) {
                        prevJob.cancelAndJoin()
                    }
                }
                if (synchronized(sessionLock) { sessionCounter.get() != mySessionId }) {
                    return@launch
                }
                runAlertSession(
                    sessionId = mySessionId,
                    category = category,
                    config = config,
                    title = title,
                    body = body,
                    spokenText = spokenText,
                    isTest = isTest
                )
            }
        }
    }

    fun stopAudioOnly(expectedCategory: AlertCategory? = null) {
        synchronized(sessionLock) {
            if (expectedCategory != null && _activeAlert.value?.category != expectedCategory) {
                return
            }
            sessionCounter.incrementAndGet()
            val prev = playbackJob
            playbackJob = null
            prev?.cancel()
            isTtsSpeaking = false
            _activeAlert.value = null
            runCatching { resolveVibrator()?.cancel() }
        }
    }

    fun stopAll(
        cancelNotification: Boolean = true,
        notificationId: Int = ALERT_NOTIFICATION_ID,
        expectedCategory: AlertCategory? = null
    ) {
        stopAudioOnly(expectedCategory = expectedCategory)
        if (cancelNotification) {
            context.getSystemService(NotificationManager::class.java)
                ?.cancel(notificationId)
        }
    }

    private suspend fun runAlertSession(
        sessionId: Long,
        category: AlertCategory,
        config: AlertCategoryConfig,
        title: String,
        body: String,
        spokenText: String,
        isTest: Boolean
    ) {
        val startedAtMs = System.currentTimeMillis()
        val sessionWakeLock = acquireSessionWakeLock()
        val sonificationAttributes = buildAudioAttributes(
            bypassDnd = config.bypassDnd,
            contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION
        )
        val speechAttributes = buildAudioAttributes(
            bypassDnd = config.bypassDnd,
            contentType = AudioAttributes.CONTENT_TYPE_SPEECH
        )

        val needsAudioFocus = config.soundMode != SoundMode.SILENT || config.ttsEnabled
        val sessionFocusRequest = if (needsAudioFocus) {
            requestSessionAudioFocus(sonificationAttributes)
        } else {
            null
        }

        val initialVolume = EscalationCalculator.volumeAtElapsedMs(
            startPercent = config.escalationStartPercent,
            targetPercent = config.volumePercent,
            durationSeconds = config.escalationDurationSeconds,
            elapsedMs = 0L,
            escalating = config.escalating
        )
        currentVolume = initialVolume

        _activeAlert.value = ActiveAlertState(
            category = category,
            title = title.ifBlank { "${category.displayName} Alert" },
            body = body,
            spokenText = spokenText,
            isTest = isTest,
            currentVolumePercent = (initialVolume * 100).toInt(),
            startedAtMs = startedAtMs
        )

        val sessionVibrator = startSessionVibration(
            pattern = config.vibrationPattern,
            loop = config.loopUntilDismissed,
            bypassDnd = config.bypassDnd,
            audioAttributes = sonificationAttributes
        )

        try {
            supervisorScope {
                val escalationJob = launch {
                    while (isActive) {
                        val elapsed = System.currentTimeMillis() - startedAtMs
                        val vol = EscalationCalculator.volumeAtElapsedMs(
                            startPercent = config.escalationStartPercent,
                            targetPercent = config.volumePercent,
                            durationSeconds = config.escalationDurationSeconds,
                            elapsedMs = elapsed,
                            escalating = config.escalating
                        )
                        currentVolume = vol
                        val effectiveVol = effectiveSoundVolume(vol)
                        synchronized(mediaPlayerLock) {
                            runCatching { activeMediaPlayer?.setVolume(effectiveVol, effectiveVol) }
                        }
                        _activeAlert.value = _activeAlert.value?.copy(
                            currentVolumePercent = (vol * 100).toInt()
                        )
                        delay(150L)
                    }
                }

                val soundJob = launch(Dispatchers.IO) {
                    playConfiguredSound(config, sonificationAttributes)
                }

                val ttsJob = if (config.ttsEnabled) {
                    launch {
                        runTtsRoutine(
                            sessionId = sessionId,
                            spokenText = spokenText,
                            speechAttributes = speechAttributes,
                            bypassDnd = config.bypassDnd,
                            delayIntroForChime = config.soundMode != SoundMode.SILENT,
                            loop = config.loopUntilDismissed
                        )
                    }
                } else {
                    null
                }

                if (config.loopUntilDismissed) {
                    delay(MAX_LOOP_DURATION_MS)
                } else {
                    soundJob.join()
                    ttsJob?.join()
                    delay(200L)
                }

                escalationJob.cancel()
                soundJob.cancel()
                ttsJob?.cancel()
            }
        } finally {
            isTtsSpeaking = false
            runCatching { sessionVibrator?.cancel() }
            sessionFocusRequest?.let { abandonSessionAudioFocus(it) }
            releaseSessionWakeLock(sessionWakeLock)

            synchronized(sessionLock) {
                if (sessionCounter.get() == sessionId) {
                    _activeAlert.value = null
                    playbackJob = null
                }
            }
        }
    }

    private fun effectiveSoundVolume(baseVolume: Float): Float {
        val duck = if (isTtsSpeaking) TTS_DUCK_FACTOR else 1.0f
        return (baseVolume * duck).coerceIn(0f, 1f)
    }

    private suspend fun playConfiguredSound(
        config: AlertCategoryConfig,
        audioAttributes: AudioAttributes
    ) {
        when (config.soundMode) {
            SoundMode.SILENT -> return
            SoundMode.CUSTOM_URI -> {
                val uriStr = config.soundUri
                if (uriStr.isNullOrBlank()) {
                    ToneSynthesizer.play(
                        mode = SoundMode.BUILTIN_GENTLE_CHIME,
                        attributes = audioAttributes,
                        loop = config.loopUntilDismissed,
                        volumeProvider = { effectiveSoundVolume(currentVolume) }
                    )
                    return
                }
                val playedCustom = playUriWithMediaPlayer(
                    uri = Uri.parse(uriStr),
                    audioAttributes = audioAttributes,
                    loop = config.loopUntilDismissed
                )
                if (!playedCustom && currentCoroutineContext().isActive) {
                    ToneSynthesizer.play(
                        mode = SoundMode.BUILTIN_GENTLE_CHIME,
                        attributes = audioAttributes,
                        loop = config.loopUntilDismissed,
                        volumeProvider = { effectiveSoundVolume(currentVolume) }
                    )
                }
            }
            SoundMode.BUILTIN_GENTLE_CHIME,
            SoundMode.BUILTIN_SOFT_PULSE,
            SoundMode.BUILTIN_URGENT_TONE -> {
                ToneSynthesizer.play(
                    mode = config.soundMode,
                    attributes = audioAttributes,
                    loop = config.loopUntilDismissed,
                    volumeProvider = { effectiveSoundVolume(currentVolume) }
                )
            }
        }
    }

    private suspend fun playUriWithMediaPlayer(
        uri: Uri,
        audioAttributes: AudioAttributes,
        loop: Boolean
    ): Boolean {
        val prepared = CompletableDeferred<Boolean>()
        val completed = CompletableDeferred<Boolean>()
        val player = MediaPlayer()

        return try {
            player.setAudioAttributes(audioAttributes)
            player.setDataSource(context, uri)
            player.isLooping = loop
            player.setOnPreparedListener {
                prepared.complete(true)
            }
            player.setOnCompletionListener {
                completed.complete(true)
            }
            player.setOnErrorListener { _, _, _ ->
                prepared.complete(false)
                completed.complete(false)
                true
            }
            player.prepareAsync()

            val isPrepared = withTimeoutOrNull(8_000L) { prepared.await() } == true
            if (!isPrepared || !currentCoroutineContext().isActive) {
                return false
            }

            synchronized(mediaPlayerLock) {
                activeMediaPlayer = player
                val effectiveVol = effectiveSoundVolume(currentVolume)
                runCatching { player.setVolume(effectiveVol, effectiveVol) }
            }
            player.start()

            if (loop) {
                while (currentCoroutineContext().isActive && !completed.isCompleted) {
                    delay(250L)
                }
                true
            } else {
                withTimeoutOrNull(30_000L) { completed.await() } ?: true
            }
        } catch (_: Throwable) {
            false
        } finally {
            synchronized(mediaPlayerLock) {
                if (activeMediaPlayer === player) {
                    activeMediaPlayer = null
                }
                runCatching {
                    if (player.isPlaying) player.stop()
                }
                runCatching { player.release() }
            }
        }
    }

    private suspend fun runTtsRoutine(
        sessionId: Long,
        spokenText: String,
        speechAttributes: AudioAttributes,
        bypassDnd: Boolean,
        delayIntroForChime: Boolean,
        loop: Boolean
    ) {
        val initStartMs = System.currentTimeMillis()
        val ready = CompletableDeferred<Boolean>()
        val engine = TextToSpeech(context) { status ->
            ready.complete(status == TextToSpeech.SUCCESS)
        }

        try {
            val initialized = withTimeoutOrNull(6_000L) { ready.await() } == true
            if (!initialized || !currentCoroutineContext().isActive) return

            if (delayIntroForChime) {
                val remainingIntroMs = 1_200L - (System.currentTimeMillis() - initStartMs)
                if (remainingIntroMs > 0L) {
                    delay(remainingIntroMs)
                }
            }

            engine.setAudioAttributes(speechAttributes)
            val localeResult = engine.setLanguage(Locale.getDefault())
            if (localeResult == TextToSpeech.LANG_MISSING_DATA ||
                localeResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                engine.setLanguage(Locale.US)
            }

            var utteranceSeq = 0L
            do {
                val utteranceDone = CompletableDeferred<Unit>()
                val utteranceId = "killibre_${sessionId}_${utteranceSeq++}"
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {
                        if (id == utteranceId) isTtsSpeaking = true
                    }

                    override fun onDone(id: String?) {
                        if (id == utteranceId) {
                            isTtsSpeaking = false
                            utteranceDone.complete(Unit)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId) {
                            isTtsSpeaking = false
                            utteranceDone.complete(Unit)
                        }
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId) {
                            isTtsSpeaking = false
                            utteranceDone.complete(Unit)
                        }
                    }

                    override fun onStop(id: String?, interrupted: Boolean) {
                        if (id == utteranceId) {
                            isTtsSpeaking = false
                            utteranceDone.complete(Unit)
                        }
                    }
                })

                val ttsParams = Bundle().apply {
                    putFloat(
                        TextToSpeech.Engine.KEY_PARAM_VOLUME,
                        currentVolume.coerceIn(0.15f, 1.0f)
                    )
                    putInt(
                        TextToSpeech.Engine.KEY_PARAM_STREAM,
                        if (bypassDnd) AudioManager.STREAM_ALARM else AudioManager.STREAM_NOTIFICATION
                    )
                }

                isTtsSpeaking = true
                val speakStatus = engine.speak(
                    spokenText,
                    TextToSpeech.QUEUE_FLUSH,
                    ttsParams,
                    utteranceId
                )
                if (speakStatus == TextToSpeech.ERROR) {
                    isTtsSpeaking = false
                    utteranceDone.complete(Unit)
                } else {
                    withTimeoutOrNull(8_000L) { utteranceDone.await() }
                    isTtsSpeaking = false
                }

                if (loop && currentCoroutineContext().isActive) {
                    delay(12_000L)
                }
            } while (loop && currentCoroutineContext().isActive)
        } finally {
            isTtsSpeaking = false
            runCatching {
                engine.stop()
                engine.shutdown()
            }
        }
    }

    private fun startSessionVibration(
        pattern: VibrationPattern,
        loop: Boolean,
        bypassDnd: Boolean,
        audioAttributes: AudioAttributes
    ): Vibrator? {
        if (pattern == VibrationPattern.NONE) return null
        val vib = resolveVibrator() ?: return null
        if (!vib.hasVibrator()) return null

        val timings = when (pattern) {
            VibrationPattern.NONE -> return null
            VibrationPattern.GENTLE_PULSE -> longArrayOf(0, 220, 220, 220, 800)
            VibrationPattern.DOUBLE_TAP -> longArrayOf(0, 280, 180, 280, 700)
            VibrationPattern.URGENT_CADENCE -> longArrayOf(0, 450, 180, 450, 180, 650, 600)
        }
        val repeatIndex = if (loop) 0 else -1
        val effect = VibrationEffect.createWaveform(timings, repeatIndex)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val vibUsage = if (bypassDnd) {
                VibrationAttributes.USAGE_ALARM
            } else {
                VibrationAttributes.USAGE_NOTIFICATION
            }
            val vibAttrs = VibrationAttributes.Builder()
                .setUsage(vibUsage)
                .build()
            vib.vibrate(effect, vibAttrs)
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(effect, audioAttributes)
        }
        return vib
    }

    private fun resolveVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun buildAudioAttributes(
        bypassDnd: Boolean,
        contentType: Int
    ): AudioAttributes {
        val usage = if (bypassDnd) {
            AudioAttributes.USAGE_ALARM
        } else {
            AudioAttributes.USAGE_NOTIFICATION
        }
        return AudioAttributes.Builder()
            .setUsage(usage)
            .setContentType(contentType)
            .build()
    }

    private fun requestSessionAudioFocus(attributes: AudioAttributes): AudioFocusRequest? {
        val audioManager = context.getSystemService(AudioManager::class.java) ?: return null
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { }
            .build()
        runCatching { audioManager.requestAudioFocus(req) }
        return req
    }

    private fun abandonSessionAudioFocus(req: AudioFocusRequest) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        runCatching { audioManager?.abandonAudioFocusRequest(req) }
    }

    private fun acquireSessionWakeLock(): PowerManager.WakeLock? {
        val pm = context.getSystemService(PowerManager::class.java) ?: return null
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "killibre:AlertPlayback")
        lock.setReferenceCounted(false)
        lock.acquire(130_000L)
        return lock
    }

    private fun releaseSessionWakeLock(lock: PowerManager.WakeLock?) {
        lock ?: return
        runCatching {
            if (lock.isHeld) lock.release()
        }
    }

    companion object {
        const val ALERT_NOTIFICATION_ID = 3001
        const val DND_NOTIFICATION_ID = 3003
        private const val MAX_LOOP_DURATION_MS = 120_000L
        private const val TTS_DUCK_FACTOR = 0.35f
    }
}
