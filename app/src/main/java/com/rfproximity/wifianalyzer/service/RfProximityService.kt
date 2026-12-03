package com.rfproximity.wifianalyzer.service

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
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.rfproximity.wifianalyzer.MainActivity
import com.rfproximity.wifianalyzer.R
import com.rfproximity.wifianalyzer.RfProximityApp
import com.rfproximity.wifianalyzer.ui.TrackingSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class RfProximityService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null
    private var lastNotificationUpdateMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            Log.i(TAG, "Stop action requested from notification")
            val app = application as RfProximityApp
            app.container.trackingCoordinator.disableBackgroundMode()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val app = application as RfProximityApp
        val initialState = app.container.trackingCoordinator.sessionState.value
        val notification = buildNotification(initialState)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: RuntimeException) {
            Log.e(TAG, "Unable to enter foreground mode", e)
            app.container.trackingCoordinator.disableBackgroundMode()
            stopSelf()
            return START_NOT_STICKY
        }

        if (collectorJob == null) {
            val nm = getSystemService(NotificationManager::class.java)
            collectorJob = serviceScope.launch {
                app.container.trackingCoordinator.sessionState.collectLatest { state ->
                    if (!state.runInBackground) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collectLatest
                    }
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastNotificationUpdateMs >= MIN_NOTIFY_INTERVAL_MS) {
                        lastNotificationUpdateMs = now
                        nm.notify(NOTIFICATION_ID, buildNotification(state))
                    }
                }
            }
        }

        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = application as RfProximityApp
        app.container.trackingCoordinator.disableBackgroundMode()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        collectorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(state: TrackingSessionState): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RfProximityService::class.java).apply {
                action = ACTION_STOP_SERVICE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rssiText = state.effectiveRssiDbm?.let {
            "${it.roundToInt()} dBm (${state.proximityTier.label})"
        } ?: "Aguardando sinal"
        val statusText = when {
            state.isReadingPaused -> "Leituras pausadas"
            state.isBeepEnabled -> "$rssiText • Bip ativo"
            else -> "$rssiText • Bip mudo"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_rf_radar)
            .setContentTitle("${state.activeSourceLabel} • Segundo plano")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Parar", stopIntent)
            .build()
    }

    companion object {
        private const val TAG = "RfProximityService"
        private const val CHANNEL_ID = "rf_proximity_tracking"
        private const val NOTIFICATION_ID = 4041
        private const val MIN_NOTIFY_INTERVAL_MS = 1200L
        const val ACTION_STOP_SERVICE = "com.rfproximity.wifianalyzer.ACTION_STOP_SERVICE"

        fun start(context: Context) {
            val intent = Intent(context, RfProximityService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RfProximityService::class.java))
        }
    }
}
