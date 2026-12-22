package com.squad.assemble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

class SquadListenerService : Service() {
    // ntfy sends a keepalive about every 45 s, so 100 s of silence means a dead link.
    private val client = OkHttpClient.Builder().readTimeout(100, TimeUnit.SECONDS).build()
    private val wake = Semaphore(0)
    @Volatile private var running = false
    @Volatile private var call: Call? = null
    private lateinit var prefs: SquadPrefs

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = SquadPrefs(this)
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, listenerNotification(), type)
        if (!prefs.configured) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            Thread { listen() }.start()
        } else if (intent?.getBooleanExtra("reconnect", false) == true) {
            call?.cancel()
            wake.release()
        }
        return START_STICKY
    }

    private fun listen() {
        var backoff = 1L
        while (running) {
            val topic = prefs.topic
            try {
                val since = prefs.lastId?.let { "?since=$it" } ?: ""
                val current = client.newCall(Request.Builder().url("${Ntfy.BASE}/$topic/sse$since").build())
                call = current
                current.execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    prefs.online = true
                    backoff = 1L
                    val source = response.body!!.source()
                    while (running) {
                        val line = source.readUtf8Line() ?: break
                        if (line.startsWith("data:")) handle(line.removePrefix("data:").trim(), topic)
                    }
                }
            } catch (e: Exception) {
                // Network drop or deliberate reconnect: retry below.
            }
            prefs.online = false
            if (wake.tryAcquire(backoff, TimeUnit.SECONDS)) {
                wake.drainPermits()
                backoff = 1L
            } else {
                backoff = (backoff * 2).coerceAtMost(60L)
            }
        }
    }

    private fun handle(data: String, topic: String) {
        try {
            val event = JSONObject(data)
            if (event.optString("event") != "message" || topic != prefs.topic) return
            val id = event.getString("id")
            if (id == prefs.lastId) return
            prefs.lastId = id
            val msg = JSONObject(event.getString("message"))
            if (msg.optString("from") == prefs.deviceId) return
            val sender = msg.optString("sender", "Unknown").take(24)
            when (msg.optString("type")) {
                "ASSEMBLE" -> {
                    prefs.addLog("$sender called ASSEMBLE")
                    // Server time, so friends' wrong clocks don't matter. Old calls are only logged.
                    val age = System.currentTimeMillis() / 1000 - event.optLong("time")
                    if (age < 120) alert(sender)
                }
                "REPLY" -> prefs.addLog("$sender: ${msg.optString("status").take(40)}")
            }
        } catch (e: Exception) {
            // Ignore anything that isn't one of our messages.
        }
    }

    private fun alert(sender: String) {
        @Suppress("DEPRECATION")
        getSystemService(PowerManager::class.java).newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "assemble:alert"
        ).acquire(30_000L)

        val open = Intent(this, AlertActivity::class.java)
            .putExtra("sender", sender)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(
            this, 2, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val note = NotificationCompat.Builder(this, "alerts")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("AVENGERS, ASSEMBLE!")
            .setContentText("$sender is calling the squad")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pending)
            .setFullScreenIntent(pending, true)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(2, note)
        // Audio starts here, so it plays even if Android only shows a banner.
        AudioAlertManager.start(this)
    }

    private fun createChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("listener", "Squad listener", NotificationManager.IMPORTANCE_MIN)
        )
        manager.createNotificationChannel(
            NotificationChannel("alerts", "Assemble alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    private fun listenerNotification(): Notification = NotificationCompat.Builder(this, "listener")
        .setSmallIcon(R.drawable.ic_stat)
        .setContentTitle("Listening for your squad")
        .setOngoing(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    override fun onDestroy() {
        running = false
        call?.cancel()
        wake.release()
        prefs.online = false
        super.onDestroy()
    }

    companion object {
        fun start(context: Context, reconnect: Boolean = false) {
            val intent = Intent(context, SquadListenerService::class.java).putExtra("reconnect", reconnect)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
