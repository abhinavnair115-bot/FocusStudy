package com.focusstudy.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.focusstudy.app.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class FocusTimerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            FocusSessionManager.stopSession(completedNaturally = false)
            stopSelf()
            return START_NOT_STICKY
        }

        val initial = FocusSessionManager.state.value
        startForeground(
            NOTIFICATION_ID,
            buildNotification(
                title = initial.activeTopicTitle?.let { "Focusing: $it" } ?: "Focus Session Active",
                text = "${FocusSessionManager.formatTimer(initial.remainingSeconds)} remaining • Distracting apps blocked"
            )
        )

        collectorJob?.cancel()
        collectorJob = serviceScope.launch {
            FocusSessionManager.state.collectLatest { state ->
                if (!state.isActive) {
                    stopSelf()
                    return@collectLatest
                }
                val mgr = getSystemService(NotificationManager::class.java)
                val status = if (state.isPaused) "Paused" else "Distracting apps blocked"
                mgr.notify(
                    NOTIFICATION_ID,
                    buildNotification(
                        title = state.activeTopicTitle?.let { "Focusing: $it" } ?: "Focus Session Active",
                        text = "${FocusSessionManager.formatTimer(state.remainingSeconds)} remaining • $status"
                    )
                )
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Focus Session Timer",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows your active FocusStudy countdown timer"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FocusTimerService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "End Session", stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "focus_timer_channel"
        private const val NOTIFICATION_ID = 4201
        const val ACTION_STOP = "com.focusstudy.app.ACTION_STOP_FOCUS"
    }
}
