package dev.sifrekasa.sync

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
import dev.sifrekasa.MainActivity
import dev.sifrekasa.R
import dev.sifrekasa.SifreKasaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Tarayıcı eklentisiyle canlı şifreli bağlantıyı telefon arka plandayken de ayakta tutan ön plan servisi.
 * Kalıcı bildirim gösterir; kullanıcı bildirimden tek dokunuşla bağlantıyı kesebilir.
 */
class SyncBridgeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as SifreKasaApp).container
        if (intent?.action == ACTION_STOP) {
            container.sync.stopBridge()
            stopSelf()
            return START_NOT_STICKY
        }

        val initial = buildNotification(container.sync.status.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, initial)
        }

        scope.launch {
            val nm = getSystemService(NotificationManager::class.java)
            container.sync.status.collect { st ->
                if (!st.active) {
                    stopSelf()
                } else {
                    nm?.notify(NOTIFICATION_ID, buildNotification(st))
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Tarayıcı Senkronizasyonu",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Tarayıcı eklentisiyle canlı şifreli bağlantı aktifken gösterilir."
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(status: SyncStatus): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SyncBridgeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val text = when {
            status.onlinePeers > 0 -> "Tarayıcı eklentisi bağlı ve senkronize"
            status.connectedChannels > 0 -> "Telefon hazır — eklenti bekleniyor"
            else -> "Aktarıcıya bağlanılıyor…"
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("ŞifreKasa Tarayıcı Bağlantısı")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(
                Notification.Action.Builder(null, "Bağlantıyı kes", stopIntent).build(),
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "sifrekasa_sync_bridge"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_STOP = "dev.sifrekasa.sync.STOP"

        fun start(context: Context) {
            val intent = Intent(context, SyncBridgeService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SyncBridgeService::class.java))
        }
    }
}
