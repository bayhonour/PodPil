package com.podpil.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.podpil.app.MainActivity
import com.podpil.app.Prefs
import com.podpil.app.R
import com.podpil.app.ble.ConnectedHeadset
import com.podpil.app.ble.ConnectedWatcher
import com.podpil.app.ble.Pod
import com.podpil.app.ble.PodKind
import com.podpil.app.ble.PodsScanner
import com.podpil.app.ble.PodsStatus
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Pil durumunu kalıcı bildirimde canlı tutan ön plan servisi. */
class PodsService : LifecycleService() {

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val started = try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else 0
            ServiceCompat.startForeground(this, NOTIFICATION_ID, build(null, null), type)
            true
        } catch (e: Exception) {
            false
        }
        if (!started) {
            stopSelf()
            return
        }

        PodsScanner.acquire(this, TAG, lowLatency = false)
        ConnectedWatcher.acquire(this, TAG)
        lifecycleScope.launch {
            combine(
                PodsScanner.state.map { it?.copy(rssi = 0) },
                ConnectedWatcher.state,
            ) { s, c -> s to c }
                .distinctUntilChanged()
                .collect { (status, connected) ->
                    getSystemService(NotificationManager::class.java)
                        ?.notify(NOTIFICATION_ID, build(status, connected))
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            Prefs.setNotifyEnabled(this, false)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        PodsScanner.release(TAG)
        ConnectedWatcher.release(TAG)
        super.onDestroy()
    }

    private fun build(status: PodsStatus?, connected: ConnectedHeadset?): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, PodsService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val (title, text) = if (status == null && connected != null) {
            connected.name to (connected.level?.let { "Pil %$it" } ?: "Bağlı · pil bilgisi bekleniyor")
        } else if (status == null) {
            "AirPods aranıyor" to "Kutuyu aç ya da kulaklıkları tak"
        } else if (status.model.kind == PodKind.OVER_EAR) {
            status.model.name to "Pil ${fmt(status.single)}"
        } else {
            status.model.name to listOf(
                "Sol ${fmt(status.left)}",
                "Sağ ${fmt(status.right)}",
                "Kutu ${fmt(status.case)}",
            ).joinToString("  ·  ")
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pods)
            .setColor(ContextCompat.getColor(this, R.color.mint))
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .addAction(0, "Durdur", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun fmt(pod: Pod): String {
        val level = pod.level ?: return "—"
        return (if (pod.charging) "⚡" else "") + "%$level"
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Pil durumu", NotificationManager.IMPORTANCE_LOW).apply {
            description = "AirPods pil seviyelerini canlı gösterir"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "service"
        private const val CHANNEL_ID = "pods_status"
        private const val NOTIFICATION_ID = 7
        private const val ACTION_STOP = "com.podpil.app.STOP"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, PodsService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PodsService::class.java))
        }
    }
}
