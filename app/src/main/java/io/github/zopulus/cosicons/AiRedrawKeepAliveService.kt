package io.github.zopulus.cosicons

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

/**
 * Lightweight `dataSync` foreground service active strictly while one or more AI icon redraw
 * network streams are in flight, preventing ColorOS Hans / cached-process freezer from severing
 * active sockets ~10s after the user navigates away or switches apps.
 */
class AiRedrawKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val count = intent?.getIntExtra(EXTRA_ACTIVE_COUNT, 1)?.coerceAtLeast(1) ?: 1
        ensureChannel()
        val notification = buildSilentNotification(count)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "AI 图标后台重绘",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "在切换页面或后台运行时保持 AI 图标生成连接不断开"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildSilentNotification(activeCount: Int): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (activeCount > 1) {
            "正在后台处理 $activeCount 项图标重绘任务…"
        } else {
            "正在后台处理图标重绘任务…"
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ColorOS 图标工坊")
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "ai_redraw_bg_channel"
        private const val NOTIFICATION_ID = 17015
        private const val ACTION_START = "io.github.zopulus.cosicons.AI_KEEPALIVE_START"
        private const val ACTION_STOP = "io.github.zopulus.cosicons.AI_KEEPALIVE_STOP"
        private const val EXTRA_ACTIVE_COUNT = "active_count"

        fun syncActiveCount(context: Context, activeCount: Int) {
            val appCtx = context.applicationContext
            if (activeCount > 0) {
                val intent = Intent(appCtx, AiRedrawKeepAliveService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_ACTIVE_COUNT, activeCount)
                }
                runCatching { appCtx.startForegroundService(intent) }
            } else {
                val intent = Intent(appCtx, AiRedrawKeepAliveService::class.java)
                runCatching { appCtx.stopService(intent) }
            }
        }
    }
}
