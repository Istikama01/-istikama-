package com.istiqama.app

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

val azans = listOf(R.raw.azan1, R.raw.azan2, R.raw.azan3)

class AzanService : Service() {
    private var player: MediaPlayer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == "STOP") {
            stopSelf()
            return START_NOT_STICKY
        }
        val channel = NotificationChannel("azan", "Азан", NotificationManager.IMPORTANCE_HIGH)
        channel.setSound(null, null)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        val stop = PendingIntent.getService(this, 2,
            Intent(this, AzanService::class.java).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE)
        val name = intent.getStringExtra("name") ?: "Проверка азана"
        val notification = NotificationCompat.Builder(this, "azan")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(name)
            .setContentText("Время намаза")
            .addAction(0, "■ Выключить азан", stop)
            .setDeleteIntent(stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, 1, notification, type)

        player?.release()
        player = MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            setWakeMode(this@AzanService, PowerManager.PARTIAL_WAKE_LOCK)
            val sound = azans[prefs().getInt("azan", 0)]
            setDataSource(this@AzanService, Uri.parse("android.resource://$packageName/$sound"))
            setOnCompletionListener { stopSelf() }
            prepare()
            start()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        player?.release()
        player = null
    }
}
