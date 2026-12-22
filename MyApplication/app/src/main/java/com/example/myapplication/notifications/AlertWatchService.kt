package com.example.myapplication.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.myapplication.MainActivity
import com.example.myapplication.R
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.api_service.SessionManager
import com.example.myapplication.models.AlertDto
import com.example.myapplication.models.NewMessageDto
import com.example.myapplication.navigation.Routes
import com.example.myapplication.screens.ChatKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Asks the server for new emergency alerts and messages from the glasses, and shows them as
 * phone notifications even when the app is closed. Runs while a guardian is signed in.
 */
class AlertWatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        RetrofitClient.init(this)
        createChannels(this)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, WATCH_ID, watchNotification(), type)
        if (!SessionManager.isLoggedIn(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!watching) {
            watching = true
            // Without this the phone sleeps with the screen off and an emergency would arrive late.
            wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gabai:alerts")
                .apply { setReferenceCounted(false) }
            scope.launch { watch() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private suspend fun watch() {
        while (scope.isActive && SessionManager.isLoggedIn(this)) {
            wakeLock?.acquire(WAKE_LOCK_MS)
            try {
                val cursor = SessionManager.getNotificationCursor(this)
                val fresh = RetrofitClient.api.getNotifications(cursor?.first, cursor?.second)
                fresh.alerts.forEach { showAlert(this, it) }
                fresh.messages.forEach { showMessage(this, it) }
                // Signed out while waiting for the answer? Then don't write to the cleared session.
                if (SessionManager.isLoggedIn(this)) {
                    SessionManager.setNotificationCursor(this, fresh.lastAlertId, fresh.lastMessageId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't check for alerts: ${e.message}")
            }
            delay(CHECK_EVERY_MS)
        }
        stopSelf()
    }

    private fun watchNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_WATCH)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("GABAI is watching for alerts")
            .setContentText("You'll be told about emergencies and messages from the glasses.")
            .setContentIntent(openApp(this, WATCH_ID, Routes.HOME))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()

    companion object {
        /** Route to open when a notification is tapped; read by MainActivity. */
        const val EXTRA_ROUTE = "open_route"

        private const val TAG = "AlertWatch"
        private const val CHECK_EVERY_MS = 10_000L
        private const val WAKE_LOCK_MS = 60_000L
        private const val CHANNEL_WATCH = "watch"
        private const val CHANNEL_ALERTS = "emergency_alerts"
        private const val CHANNEL_MESSAGES = "messages"
        private const val WATCH_ID = 1
        private const val ALERT_BASE = 1_000_000
        private const val MESSAGE_BASE = 2_000_000

        /** Call while the app is on screen; Android doesn't allow starting it from the background. */
        fun start(context: Context) {
            if (!SessionManager.isLoggedIn(context)) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, AlertWatchService::class.java))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Couldn't start watching for alerts", e)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AlertWatchService::class.java))
            NotificationManagerCompat.from(context).cancelAll()
        }

        private fun createChannels(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            context.getSystemService(NotificationManager::class.java).createNotificationChannels(
                listOf(
                    NotificationChannel(CHANNEL_ALERTS, "Emergency alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                        description = "When someone's glasses call for help"
                        enableVibration(true)
                        vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
                        setSound(alarm, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    },
                    NotificationChannel(CHANNEL_MESSAGES, "Messages from the glasses", NotificationManager.IMPORTANCE_HIGH),
                    NotificationChannel(CHANNEL_WATCH, "Watching for alerts", NotificationManager.IMPORTANCE_MIN)
                )
            )
        }

        private fun openApp(context: Context, id: Int, route: String): PendingIntent =
            PendingIntent.getActivity(
                context, id,
                Intent(context, MainActivity::class.java)
                    .putExtra(EXTRA_ROUTE, route)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        private fun showAlert(context: Context, alert: AlertDto) {
            val id = ALERT_BASE + alert.id
            val text = alert.description?.takeIf { it.isNotBlank() } ?: "Tap to see what happened and where."
            show(
                context, id,
                NotificationCompat.Builder(context, CHANNEL_ALERTS)
                    .setContentTitle("${alert.personName}: ${alert.title}")
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setContentIntent(openApp(context, id, Routes.alertDetail(alert.id)))
            )
        }

        private fun showMessage(context: Context, message: NewMessageDto) {
            val id = MESSAGE_BASE + message.id
            show(
                context, id,
                NotificationCompat.Builder(context, CHANNEL_MESSAGES)
                    .setContentTitle(message.personName)
                    .setContentText(message.content)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(message.content))
                    .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setContentIntent(
                        openApp(context, id, Routes.chat(ChatKind.from(message.chatKind), message.chatTargetId))
                    )
            )
        }

        private fun show(context: Context, id: Int, builder: NotificationCompat.Builder) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            NotificationManagerCompat.from(context)
                .notify(id, builder.setSmallIcon(R.drawable.ic_notification).setAutoCancel(true).build())
        }
    }
}

/** Starts watching again after the phone restarts or the app is updated. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            AlertWatchService.start(context)
        }
    }
}
