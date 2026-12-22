package com.rawy.tasbeeh

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder

class AudioService : Service() {
    private var player: MediaPlayer? = null

    companion object {
        var state = "stopped"
        var currentKey = ""
        private const val CHANNEL = "adhkar_audio"
        private const val NOTIF_ID = 7

        fun send(context: Context, action: String, evening: Boolean = false) {
            val intent = Intent(context, AudioService::class.java)
            intent.action = action
            intent.putExtra("evening", evening)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "أذكار صوتية", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(): Notification {
        val title = if (currentKey == "evening") "أذكار المساء" else "أذكار الصباح"
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        fun actionIntent(action: String, code: Int): PendingIntent {
            val intent = Intent(this, AudioService::class.java)
            intent.action = action
            return PendingIntent.getService(
                this, code, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL)
        else Notification.Builder(this)
        builder.setContentTitle(title)
            .setContentText(if (state == "playing") "مشاري العفاسي — يعمل الآن" else "مشاري العفاسي — متوقف مؤقتاً")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openIntent)
            .setOngoing(true)
        if (state == "playing") {
            builder.addAction(android.R.drawable.ic_media_pause, "إيقاف مؤقت", actionIntent("pause", 1))
        } else {
            builder.addAction(android.R.drawable.ic_media_play, "استئناف", actionIntent("resume", 2))
        }
        builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "إيقاف", actionIntent("stop", 3))
        return builder.build()
    }

    private fun showForeground() {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notification())
        }
    }

    private fun stopAll() {
        player?.release()
        player = null
        state = "stopped"
        currentKey = ""
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "play" -> {
                val evening = intent.getBooleanExtra("evening", false)
                val key = if (evening) "evening" else "morning"
                if (currentKey != key || player == null) {
                    player?.release()
                    currentKey = key
                    player = MediaPlayer.create(this, if (evening) R.raw.evening else R.raw.morning)
                    player?.setOnCompletionListener { stopAll() }
                }
                player?.start()
                state = "playing"
                showForeground()
            }
            "pause" -> {
                player?.pause()
                state = "paused"
                showForeground()
            }
            "resume" -> {
                player?.start()
                state = "playing"
                showForeground()
            }
            "stop" -> stopAll()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        player?.release()
        player = null
        state = "stopped"
        currentKey = ""
        super.onDestroy()
    }
}
