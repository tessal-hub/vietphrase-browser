package com.vietphrase.browser.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.vietphrase.browser.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

data class TtsPlaybackState(
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val chapterTitle: String = "",
    val paragraphIndex: Int = -1,
    val totalParagraphs: Int = 0,
    val speechRate: Float = 1.0f,
    val sleepMinutesSetting: Int = 0,
    val sleepRemainingMin: Int = 0
)

object TtsPlaybackBus {
    private val _state = MutableStateFlow(TtsPlaybackState())
    val state: StateFlow<TtsPlaybackState> = _state.asStateFlow()

    internal fun update(reducer: (TtsPlaybackState) -> TtsPlaybackState) {
        _state.value = reducer(_state.value)
    }
}

private object PendingTtsPayload {
    @Volatile
    var chapterTitle: String = ""
    @Volatile
    var paragraphs: List<String> = emptyList()
    @Volatile
    var startIndex: Int = 0
}

class TtsPlaybackService : Service() {

    companion object {
        private const val CHANNEL_ID = "vp_tts_channel"
        private const val NOTIF_ID = 2042

        const val ACTION_START = "com.vietphrase.browser.tts.START"
        const val ACTION_TOGGLE_PAUSE = "com.vietphrase.browser.tts.TOGGLE_PAUSE"
        const val ACTION_STOP = "com.vietphrase.browser.tts.STOP"
        const val ACTION_CYCLE_SPEED = "com.vietphrase.browser.tts.CYCLE_SPEED"
        const val ACTION_CYCLE_SLEEP = "com.vietphrase.browser.tts.CYCLE_SLEEP"
        const val ACTION_UPDATE_PARAGRAPHS = "com.vietphrase.browser.tts.UPDATE_PARAGRAPHS"
        const val ACTION_RELOAD_PRONUNCIATION = "com.vietphrase.browser.tts.RELOAD_PRONUNCIATION"

        fun reloadPronunciation(context: Context) {
            if (!TtsPlaybackBus.state.value.isPlaying && !TtsPlaybackBus.state.value.isPaused) return
            val intent = Intent(context, TtsPlaybackService::class.java).setAction(ACTION_RELOAD_PRONUNCIATION)
            context.startService(intent)
        }

        fun startPlayback(
            context: Context,
            chapterTitle: String,
            paragraphs: List<String>,
            startIndex: Int = 0
        ) {
            if (paragraphs.isEmpty()) return
            PendingTtsPayload.chapterTitle = chapterTitle
            PendingTtsPayload.paragraphs = paragraphs
            PendingTtsPayload.startIndex = startIndex.coerceIn(0, paragraphs.lastIndex)
            val intent = Intent(context, TtsPlaybackService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun updateParagraphs(context: Context, chapterTitle: String, paragraphs: List<String>) {
            if (!TtsPlaybackBus.state.value.isPlaying && !TtsPlaybackBus.state.value.isPaused) return
            PendingTtsPayload.chapterTitle = chapterTitle
            PendingTtsPayload.paragraphs = paragraphs
            val intent = Intent(context, TtsPlaybackService::class.java).setAction(ACTION_UPDATE_PARAGRAPHS)
            context.startService(intent)
        }

        fun togglePause(context: Context) {
            val intent = Intent(context, TtsPlaybackService::class.java).setAction(ACTION_TOGGLE_PAUSE)
            context.startService(intent)
        }

        fun stopPlayback(context: Context) {
            val intent = Intent(context, TtsPlaybackService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun cycleSpeed(context: Context) {
            val intent = Intent(context, TtsPlaybackService::class.java).setAction(ACTION_CYCLE_SPEED)
            context.startService(intent)
        }

        fun cycleSleepTimer(context: Context) {
            val intent = Intent(context, TtsPlaybackService::class.java).setAction(ACTION_CYCLE_SLEEP)
            context.startService(intent)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sleepJob: Job? = null

    private var tts: TextToSpeech? = null
    private var mediaSession: MediaSession? = null
    private var pronunciationRules: Map<String, String> = emptyMap()
    private var ttsReady = false
    private var startWhenReady = false

    private var chapterTitle: String = ""
    private var paragraphs: List<String> = emptyList()
    private var currentIndex: Int = 0
    private var isPlaying: Boolean = false
    private var isPaused: Boolean = false
    private var speechRate: Float = 1.0f
    private var sleepMinutesSetting: Int = 0
    private var sleepRemainingMin: Int = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        pronunciationRules = TtsPronunciationStore.loadRules(applicationContext)
        initMediaSession()
        tts = TextToSpeech(applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale.forLanguageTag("vi-VN"))
                val viOk = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                if (!viOk) {
                    tts?.language = Locale.getDefault()
                }
                tts?.setSpeechRate(speechRate)
                ttsReady = true
                if (startWhenReady && paragraphs.isNotEmpty() && isPlaying && !isPaused) {
                    startWhenReady = false
                    speakIndex(currentIndex)
                }
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val idx = utteranceId?.removePrefix("vp_p_")?.toIntOrNull() ?: return
                currentIndex = idx
                mainHandler.post {
                    publishState()
                    updateNotification()
                }
            }

            override fun onDone(utteranceId: String?) {
                if (!isPlaying || isPaused) return
                val idx = utteranceId?.removePrefix("vp_p_")?.toIntOrNull() ?: return
                val next = idx + 1
                if (next < paragraphs.size) {
                    speakIndex(next)
                } else {
                    mainHandler.post { stopEverything() }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    isPlaying = false
                    isPaused = false
                    publishState()
                    updateNotification()
                }
            }
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                pronunciationRules = TtsPronunciationStore.loadRules(applicationContext)
                chapterTitle = PendingTtsPayload.chapterTitle.ifBlank { "Đang đọc truyện" }
                paragraphs = PendingTtsPayload.paragraphs
                currentIndex = PendingTtsPayload.startIndex.coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0))
                isPlaying = true
                isPaused = false
                publishState()
                promoteForeground()
                if (ttsReady) {
                    speakIndex(currentIndex)
                } else {
                    startWhenReady = true
                }
            }

            ACTION_UPDATE_PARAGRAPHS -> {
                if (PendingTtsPayload.paragraphs.isNotEmpty()) {
                    chapterTitle = PendingTtsPayload.chapterTitle.ifBlank { chapterTitle }
                    paragraphs = PendingTtsPayload.paragraphs
                    currentIndex = currentIndex.coerceIn(0, paragraphs.lastIndex)
                    publishState()
                    updateNotification()
                }
            }

            ACTION_TOGGLE_PAUSE -> {
                if (paragraphs.isNotEmpty()) {
                    if (isPlaying && !isPaused) {
                        isPaused = true
                        isPlaying = false
                        tts?.stop()
                    } else {
                        isPaused = false
                        isPlaying = true
                        if (ttsReady) speakIndex(currentIndex) else startWhenReady = true
                    }
                    publishState()
                    updateNotification()
                }
            }

            ACTION_CYCLE_SPEED -> {
                speechRate = when {
                    speechRate < 1.1f -> 1.25f
                    speechRate < 1.4f -> 1.5f
                    else -> 1.0f
                }
                tts?.setSpeechRate(speechRate)
                publishState()
                updateNotification()
            }

            ACTION_CYCLE_SLEEP -> {
                val nextMin = when (sleepMinutesSetting) {
                    0 -> 15
                    15 -> 30
                    30 -> 60
                    else -> 0
                }
                setSleepTimer(nextMin)
            }

            ACTION_RELOAD_PRONUNCIATION -> {
                pronunciationRules = TtsPronunciationStore.loadRules(applicationContext)
            }

            ACTION_STOP -> {
                stopEverything()
            }
        }
        return START_NOT_STICKY
    }

    private fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        sleepMinutesSetting = minutes
        sleepRemainingMin = minutes
        publishState()
        updateNotification()
        if (minutes <= 0) return

        sleepJob = serviceScope.launch {
            var remaining = minutes
            while (remaining > 0) {
                delay(60_000L)
                remaining--
                sleepRemainingMin = remaining
                publishState()
                updateNotification()
            }
            sleepMinutesSetting = 0
            stopEverything()
        }
    }

    private fun speakIndex(idx: Int) {
        if (!isPlaying || isPaused || idx !in paragraphs.indices) return
        var i = idx
        while (i < paragraphs.size && paragraphs[i].trim().isEmpty()) {
            i++
        }
        if (i >= paragraphs.size) {
            mainHandler.post { stopEverything() }
            return
        }
        currentIndex = i
        val text = TtsPronunciationStore.applyRules(paragraphs[i].trim(), pronunciationRules)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vp_p_$i")
    }

    private fun initMediaSession() {
        mediaSession = MediaSession(this, "VietPhraseTtsSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    if (paragraphs.isNotEmpty()) {
                        isPaused = false
                        isPlaying = true
                        publishState()
                        updateNotification()
                        if (ttsReady) speakIndex(currentIndex) else startWhenReady = true
                    }
                }

                override fun onPause() {
                    if (isPlaying) {
                        isPaused = true
                        isPlaying = false
                        tts?.stop()
                        publishState()
                        updateNotification()
                    }
                }

                override fun onStop() {
                    stopEverything()
                }

                override fun onSkipToNext() {
                    if (currentIndex + 1 < paragraphs.size) {
                        currentIndex++
                        if (isPlaying && !isPaused && ttsReady) speakIndex(currentIndex)
                        publishState()
                        updateNotification()
                    }
                }

                override fun onSkipToPrevious() {
                    if (paragraphs.isNotEmpty()) {
                        currentIndex = (currentIndex - 1).coerceAtLeast(0)
                        if (isPlaying && !isPaused && ttsReady) speakIndex(currentIndex)
                        publishState()
                        updateNotification()
                    }
                }
            })
            isActive = true
        }
    }

    private fun updateMediaSessionState() {
        val ms = mediaSession ?: return
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS
        val pbState = when {
            isPlaying && !isPaused -> PlaybackState.STATE_PLAYING
            isPaused -> PlaybackState.STATE_PAUSED
            else -> PlaybackState.STATE_STOPPED
        }
        ms.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(pbState, PlaybackState.PLAYBACK_POSITION_UNKNOWN, speechRate)
                .build()
        )
        ms.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, chapterTitle.ifBlank { "VietPhrase TTS" })
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "VietPhrase Browser")
                .build()
        )
    }

    private fun publishState() {
        updateMediaSessionState()
        TtsPlaybackBus.update {
            TtsPlaybackState(
                isPlaying = isPlaying,
                isPaused = isPaused,
                chapterTitle = chapterTitle,
                paragraphIndex = if (isPlaying || isPaused) currentIndex else -1,
                totalParagraphs = paragraphs.size,
                speechRate = speechRate,
                sleepMinutesSetting = sleepMinutesSetting,
                sleepRemainingMin = sleepRemainingMin
            )
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Đọc truyện (TTS)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Điều khiển đọc truyện bằng giọng nói ở chế độ nền"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pausePi = PendingIntent.getService(
            this, 1,
            Intent(this, TtsPlaybackService::class.java).setAction(ACTION_TOGGLE_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 2,
            Intent(this, TtsPlaybackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusBase = if (paragraphs.isNotEmpty()) {
            "Đoạn ${currentIndex + 1}/${paragraphs.size}"
        } else {
            "Sẵn sàng"
        }
        val stateSuffix = when {
            isPaused -> " · Đã tạm dừng"
            sleepRemainingMin > 0 -> " · Tắt sau ${sleepRemainingMin}p"
            else -> ""
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle(chapterTitle.ifBlank { "VietPhrase TTS" })
            .setContentText("$statusBase$stateSuffix")
            .setContentIntent(contentPi)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                if (isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (isPaused) "Tiếp tục" else "Tạm dừng",
                pausePi
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Dừng",
                stopPi
            )
            .build()
    }

    private fun promoteForeground() {
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification() {
        if (!isPlaying && !isPaused) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification())
    }

    private fun stopEverything() {
        sleepJob?.cancel()
        sleepJob = null
        isPlaying = false
        isPaused = false
        startWhenReady = false
        sleepRemainingMin = 0
        tts?.stop()
        publishState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        sleepJob?.cancel()
        serviceScope.cancel()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        isPlaying = false
        isPaused = false
        publishState()
        super.onDestroy()
    }
}
