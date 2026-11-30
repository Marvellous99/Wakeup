package com.wakeup.musicalarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Plays the chosen song (looping, fading in) and shows the ringing notification / screen. */
class AlarmService : Service() {

    companion object {
        const val ACTION_RING = "com.wakeup.musicalarm.RING"
        const val ACTION_STOP = "com.wakeup.musicalarm.STOP"
        const val ACTION_SNOOZE = "com.wakeup.musicalarm.SNOOZE"
        const val ACTION_TEST = "com.wakeup.musicalarm.TEST"
        private const val CHANNEL = "ringing"
        private const val NOTIF_ID = 42
        private const val AUTO_STOP_MS = 15 * 60_000L

        /** The alarm currently ringing, read by RingActivity. */
        @Volatile var current: Alarm? = null
        /** RingActivity sets this so it can close itself when ringing ends. */
        var onFinished: (() -> Unit)? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var volume = 1f
    private val autoStop = Runnable { finishRinging() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RING, ACTION_TEST -> {
                val alarm = AlarmStore.get(this, intent.getIntExtra(Scheduler.EXTRA_ID, -1))
                    ?: Alarm(id = 0, hour = 0, minute = 0, label = "Alarm")
                startRinging(alarm)
            }
            ACTION_SNOOZE -> {
                current?.let { Scheduler.snooze(this, it) }
                finishRinging()
            }
            else -> finishRinging()
        }
        return START_NOT_STICKY
    }

    private fun startRinging(alarm: Alarm) {
        stopPlayback()
        current = alarm
        createChannel()
        val n = buildNotification(alarm)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, n)
        }
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WakeUp:ring").apply {
            acquire(AUTO_STOP_MS + 60_000L)
        }
        makeSureItIsAudible()
        play(alarm)
        vibrate()
        handler.postDelayed(autoStop, AUTO_STOP_MS)
    }

    private fun play(alarm: Alarm) {
        val candidates = listOfNotNull(
            alarm.songUri?.let { Uri.parse(it) },
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        )
        for (uri in candidates) {
            var mp: MediaPlayer? = null
            try {
                mp = MediaPlayer()
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                mp.setDataSource(this, uri)
                mp.isLooping = true
                mp.prepare()
                volume = if (alarm.fadeSec > 0) 0.05f else 1f
                mp.setVolume(volume, volume)
                mp.start()
                player = mp
                if (alarm.fadeSec > 0) startFade(alarm.fadeSec)
                return
            } catch (e: Exception) {
                try { mp?.release() } catch (_: Exception) {}
                // song missing or unreadable: try the next sound
            }
        }
    }

    private fun startFade(seconds: Int) {
        val step = 0.95f / (seconds * 2f)  // ticks every half second
        handler.postDelayed(object : Runnable {
            override fun run() {
                val p = player ?: return
                volume = (volume + step).coerceAtMost(1f)
                try { p.setVolume(volume, volume) } catch (_: Exception) {}
                if (volume < 1f) handler.postDelayed(this, 500)
            }
        }, 500)
    }

    private fun makeSureItIsAudible() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            if (am.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
                val v = am.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 2 / 3
                am.setStreamVolume(AudioManager.STREAM_ALARM, v, 0)
            }
        } catch (_: Exception) {}
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        try {
            val effect = VibrationEffect.createWaveform(longArrayOf(0, 600, 400, 600, 1500), 0)
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            vibrator?.vibrate(effect, attrs)
        } catch (_: Exception) {}
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        val ch = NotificationChannel(CHANNEL, "Ringing alarms", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Shows the alarm while it rings"
            setSound(null, null)       // the service plays the music itself
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(alarm: Alarm): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val ring = Intent(this, RingActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        val fullScreen = PendingIntent.getActivity(this, 1, ring, flags)
        val stop = PendingIntent.getService(
            this, 2, Intent(this, AlarmService::class.java).setAction(ACTION_STOP), flags
        )
        val snooze = PendingIntent.getService(
            this, 3, Intent(this, AlarmService::class.java).setAction(ACTION_SNOOZE), flags
        )
        val noIcon: Icon? = null
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle("${alarm.label.ifBlank { "Alarm" }} · ${alarm.timeText()}")
            .setContentText("♪ " + (alarm.songName ?: "Default alarm sound"))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(noIcon, "Snooze ${alarm.snoozeMin} min", snooze).build())
            .addAction(Notification.Action.Builder(noIcon, "Stop", stop).build())
            .build()
    }

    private fun stopPlayback() {
        handler.removeCallbacksAndMessages(null)
        player?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        player = null
        vibrator?.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun finishRinging() {
        stopPlayback()
        current = null
        onFinished?.invoke()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopPlayback()
        super.onDestroy()
    }
}
