package com.example.nativebridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class FocusMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var timerJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                timerJob?.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "Focus Session"
                val endsAtMs = intent.getLongExtra(EXTRA_ENDS_AT_MS, 0L)
                val strictMode = intent.getBooleanExtra(EXTRA_STRICT_MODE, false)
                ensureChannel()
                startForeground(NOTIFICATION_ID, buildNotification(label, endsAtMs, strictMode))
                startTicker(label, endsAtMs, strictMode)
            }
        }
        return START_STICKY
    }

    private fun startTicker(label: String, endsAtMs: Long, strictMode: Boolean) {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                val remaining = endsAtMs - System.currentTimeMillis()
                if (remaining <= 0L) {
                    LocalEnforcementStore.endManualSession(this@FocusMonitorService)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }
                val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                mgr.notify(NOTIFICATION_ID, buildNotification(label, endsAtMs, strictMode))
                delay(15_000L)
            }
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Active Focus Sessions",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows remaining focus session time while Focuss shield is active."
            }
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(label: String, endsAtMs: Long, strictMode: Boolean): Notification {
        val remainingMin = ((endsAtMs - System.currentTimeMillis()).coerceAtLeast(0L) / 60_000L) + 1
        val modeTag = if (strictMode) "Strict Shield" else "Flexible Shield"
        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("Focuss • $label ($modeTag)")
            .setContentText("~$remainingMin min remaining • Deterministic app guard active")
            .setOngoing(true)
            .setContentIntent(launchIntent)
            .build()
    }

    override fun onDestroy() {
        timerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.focuss.ACTION_START_MONITOR"
        const val ACTION_STOP = "com.example.focuss.ACTION_STOP_MONITOR"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_ENDS_AT_MS = "extra_ends_at_ms"
        const val EXTRA_STRICT_MODE = "extra_strict_mode"
        private const val CHANNEL_ID = "focuss_active_session_channel"
        private const val NOTIFICATION_ID = 4102
    }
}
