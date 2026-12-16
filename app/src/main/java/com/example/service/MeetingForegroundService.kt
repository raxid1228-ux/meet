package com.example.service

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
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

class MeetingForegroundService : Service() {
    companion object {
        private const val CHANNEL_ID = "zerek_meeting_channel"
        private const val NOTIFICATION_ID = 5001
        const val ACTION_START_MEETING = "com.example.action.START_MEETING"
        const val ACTION_START_SCREEN_SHARE = "com.example.action.START_SCREEN_SHARE"
        const val ACTION_STOP = "com.example.action.STOP_MEETING_SERVICE"
        const val EXTRA_MEETING_TITLE = "extra_meeting_title"

        fun startForMeeting(context: Context, title: String, screenShare: Boolean) {
            runCatching {
                val intent = Intent(context, MeetingForegroundService::class.java).apply {
                    action = if (screenShare) ACTION_START_SCREEN_SHARE else ACTION_START_MEETING
                    putExtra(EXTRA_MEETING_TITLE, title)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, MeetingForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.stopService(intent)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_SCREEN_SHARE, ACTION_START_MEETING -> {
                ensureNotificationChannel()
                val title = intent.getStringExtra(EXTRA_MEETING_TITLE).orEmpty()
                    .ifBlank { getString(R.string.app_name) }
                val isScreenShare = intent.action == ACTION_START_SCREEN_SHARE
                val notification = buildNotification(title, isScreenShare)
                val fgsType = when {
                    isScreenShare && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    !isScreenShare && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    else -> 0
                }

                val started = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && fgsType != 0) {
                        startForeground(NOTIFICATION_ID, notification, fgsType)
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                }
                if (started.isFailure) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(meetingTitle: String, screenShare: Boolean): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val contentText = if (screenShare) {
            getString(R.string.notification_screen_share_active)
        } else {
            getString(R.string.notification_meeting_active)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(meetingTitle)
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }
}
