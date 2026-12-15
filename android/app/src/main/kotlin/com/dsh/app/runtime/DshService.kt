package com.dsh.app.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.dsh.app.DshApplication
import com.dsh.app.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DshService : Service() {
    companion object {
        const val CHANNEL_ID = "dsh_runtime"
        const val NOTIF_ID = 3080
        const val ACTION_START = "com.dsh.app.action.START"
        const val ACTION_START_SAFE = "com.dsh.app.action.START_SAFE"
        const val ACTION_RESTART = "com.dsh.app.action.RESTART"
        const val ACTION_STOP = "com.dsh.app.action.STOP"

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, DshService::class.java).setAction(action)
            if (action == ACTION_STOP) {
                context.startService(intent)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var manager: RuntimeManager

    override fun onCreate() {
        super.onCreate()
        manager = (application as DshApplication).runtimeManager
        ensureChannel()
        startForeground(NOTIF_ID, buildNotification(manager.state.value))

        scope.launch {
            manager.state.collect { snap ->
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIF_ID, buildNotification(snap))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                manager.stop()
                stopForeground(true)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESTART -> manager.restart(safeMode = false)
            ACTION_START_SAFE -> manager.start(safeMode = true)
            else -> manager.start(safeMode = false)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "DSH 本机引擎",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "保持本机 DeepSeek Harness 引擎在后台稳定运行"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(snap: EngineSnapshot): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, DshService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val restartIntent = PendingIntent.getService(
            this, 2,
            Intent(this, DshService::class.java).setAction(ACTION_RESTART),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("DSH 本机引擎")
            .setContentText(snap.statusText)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openIntent)
            .setOngoing(snap.phase == EnginePhase.RUNNING || snap.phase == EnginePhase.STARTING)
            .addAction(Notification.Action.Builder(null, "重启", restartIntent).build())
            .addAction(Notification.Action.Builder(null, "停止", stopIntent).build())
            .build()
    }
}
