package com.rawy.tasbeeh

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.widget.Toast

class AudioService : Service() {
    private var player: MediaPlayer? = null
    private var isPrepared = false
    private var resumeOnFocusGain = false
    private var hasAudioFocus = false
    private var noisyRegistered = false
    private var audioFocusRequest: AudioFocusRequest? = null
    private lateinit var audioManager: AudioManager

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pausePlayback()
            }
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                hasAudioFocus = false
                pausePlayback(abandonFocus = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                if (state == STATE_PLAYING) {
                    resumeOnFocusGain = true
                    pausePlayback(abandonFocus = false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                player?.setVolume(0.3f, 0.3f)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                player?.setVolume(1f, 1f)
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    resumePlayback()
                }
            }
        }
    }

    companion object {
        const val ACTION_PLAY = "play"
        const val ACTION_PAUSE = "pause"
        const val ACTION_RESUME = "resume"
        const val ACTION_STOP = "stop"
        const val ACTION_STATE_CHANGED = "com.rawy.tasbeeh.AUDIO_STATE_CHANGED"

        const val STATE_STOPPED = "stopped"
        const val STATE_LOADING = "loading"
        const val STATE_PLAYING = "playing"
        const val STATE_PAUSED = "paused"

        @Volatile
        var state: String = STATE_STOPPED
            private set

        @Volatile
        var currentKey: String = ""
            private set

        private const val CHANNEL = "adhkar_audio"
        private const val NOTIF_ID = 7
        private const val EXTRA_EVENING = "evening"

        fun send(context: Context, action: String, evening: Boolean = false) {
            val intent = Intent(context, AudioService::class.java).setAction(action)
            if (action == ACTION_STOP) {
                // Stop directly to avoid ForegroundServiceDidNotStartInTimeException on Android 8+.
                context.stopService(intent)
                return
            }
            if (action == ACTION_PLAY) {
                intent.putExtra(EXTRA_EVENING, evening)
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
                else context.startService(intent)
                return
            }
            if (state != STATE_STOPPED) {
                context.startService(intent)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "أذكار صوتية", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun broadcastState() {
        val intent = Intent(ACTION_STATE_CHANGED).setPackage(packageName)
        sendBroadcast(intent)
    }

    private fun requestFocus(): Boolean {
        val result = if (Build.VERSION.SDK_INT >= 26) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(audioAttributes)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
                .also { audioFocusRequest = it }
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasAudioFocus
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
        hasAudioFocus = false
    }

    private fun registerNoisy() {
        if (noisyRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(noisyReceiver, filter)
        }
        noisyRegistered = true
    }

    private fun unregisterNoisy() {
        if (!noisyRegistered) return
        try {
            unregisterReceiver(noisyReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver was already unregistered.
        }
        noisyRegistered = false
    }

    private fun notification(): Notification {
        val title = if (currentKey == "evening") "أذكار المساء" else "أذكار الصباح"
        val statusText = when (state) {
            STATE_LOADING -> "مشاري العفاسي — جاري التحضير..."
            STATE_PLAYING -> "مشاري العفاسي — يعمل الآن"
            else -> "مشاري العفاسي — متوقف مؤقتاً"
        }
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        fun actionIntent(action: String, code: Int): PendingIntent {
            val intent = Intent(this, AudioService::class.java).setAction(action)
            return PendingIntent.getService(
                this, code, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        fun addNotifAction(builder: Notification.Builder, iconRes: Int, label: String, intent: PendingIntent) {
            val icon = Icon.createWithResource(this, iconRes)
            builder.addAction(Notification.Action.Builder(icon, label, intent).build())
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL)
        else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        builder.setContentTitle(title)
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openIntent)
            .setOngoing(state == STATE_PLAYING || state == STATE_LOADING)
        when (state) {
            STATE_PLAYING -> addNotifAction(builder, android.R.drawable.ic_media_pause, "إيقاف مؤقت", actionIntent(ACTION_PAUSE, 1))
            STATE_PAUSED -> addNotifAction(builder, android.R.drawable.ic_media_play, "استئناف", actionIntent(ACTION_RESUME, 2))
        }
        addNotifAction(builder, android.R.drawable.ic_menu_close_clear_cancel, "إيقاف", actionIntent(ACTION_STOP, 3))
        return builder.build()
    }

    private fun showForeground() {
        val notif = notification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun releasePlayer() {
        unregisterNoisy()
        abandonFocus()
        resumeOnFocusGain = false
        isPrepared = false
        player?.release()
        player = null
    }

    private fun stopAll() {
        releasePlayer()
        state = STATE_STOPPED
        currentKey = ""
        broadcastState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun pausePlayback(abandonFocus: Boolean = true) {
        val mp = player ?: return
        if (isPrepared && mp.isPlaying) {
            mp.pause()
        }
        unregisterNoisy()
        if (abandonFocus) {
            resumeOnFocusGain = false
            abandonFocus()
        }
        state = STATE_PAUSED
        showForeground()
        broadcastState()
    }

    private fun resumePlayback() {
        val mp = player
        if (mp == null || !isPrepared) {
            stopAll()
            return
        }
        if (!hasAudioFocus && !requestFocus()) {
            state = STATE_PAUSED
            showForeground()
            broadcastState()
            return
        }
        mp.setVolume(1f, 1f)
        mp.start()
        registerNoisy()
        state = STATE_PLAYING
        showForeground()
        broadcastState()
    }

    private fun startNewTrack(evening: Boolean) {
        val key = if (evening) "evening" else "morning"
        if (currentKey == key && player != null) {
            if (isPrepared) resumePlayback()
            return
        }
        releasePlayer()
        currentKey = key
        state = STATE_LOADING
        showForeground()
        broadcastState()

        val resId = if (evening) R.raw.evening else R.raw.morning
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioAttributes(audioAttributes)
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            resources.openRawResourceFd(resId).use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            mp.setOnPreparedListener { prepared ->
                if (prepared !== player) return@setOnPreparedListener
                isPrepared = true
                if (state == STATE_PAUSED) return@setOnPreparedListener
                resumePlayback()
            }
            mp.setOnCompletionListener { completed ->
                if (completed !== player) return@setOnCompletionListener
                stopAll()
            }
            mp.setOnErrorListener { failed, _, _ ->
                if (failed !== player) return@setOnErrorListener true
                Toast.makeText(this, "تعذر تشغيل الملف الصوتي", Toast.LENGTH_SHORT).show()
                stopAll()
                true
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            Toast.makeText(this, "تعذر تشغيل الملف الصوتي", Toast.LENGTH_SHORT).show()
            stopAll()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> startNewTrack(intent.getBooleanExtra(EXTRA_EVENING, false))
            ACTION_PAUSE -> {
                if (player == null) stopAll() else pausePlayback(abandonFocus = true)
            }
            ACTION_RESUME -> resumePlayback()
            ACTION_STOP, null -> stopAll()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        val wasActive = state != STATE_STOPPED || currentKey.isNotEmpty() || player != null
        releasePlayer()
        state = STATE_STOPPED
        currentKey = ""
        if (wasActive) broadcastState()
        super.onDestroy()
    }
}
