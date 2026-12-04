package com.example.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/**
 * Keeps the app alive and in front of Android while a script is running.
 *
 * A run has to survive the screen going off. The engine is a process of its own, and when
 * the app is not on screen Android treats that process as a background one: the device
 * goes idle, the processor is suspended, and the engine is killed within a second or two.
 * The symptom was an error saying the engine had exited unexpectedly, with nothing
 * written, and it happened every time the phone was put down during a run.
 *
 * Two things stop it. This service holds the app's own process in the foreground, and the
 * wake lock held alongside it keeps the processor awake. The service alone would not do:
 * a foreground service lifts the app's own process out of the background, but the engine
 * runs in a separate process, and only the wake lock reaches that one.
 */
class EngineRunService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_mark)
            .setContentTitle("Blender is working")
            .setContentText("The run continues with the screen off.")
            .setContentIntent(PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ))
            .setOngoing(true)
            .addAction(0, "Stop", PendingIntent.getService(
                this, 1,
                Intent(this, EngineRunService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ))
            .build()
        // Coming into the foreground can be refused. A run that begins while the app is
        // still opening happens before the window is on the screen, and Android treats
        // that as the background: the call is refused, and the system then takes the
        // application down for not having become a foreground service in time.
        //
        // The refusal is caught here, so the run carries on without the service. What
        // keeps the engine alive is the wake lock held alongside it; the service is a
        // convenience — a notification, and a way to stop the run from the shade.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Throwable) {
            Log.w("EngineRunService", "the foreground service was refused; the run continues on the wake lock alone", e)
            try {
                startForeground(NOTIFICATION_ID, notification)
            } catch (_: Throwable) {
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopForeground(true)
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Running a script", NotificationManager.IMPORTANCE_LOW)
        )
    }

    companion object {
        private const val CHANNEL_ID = "bpy_run"
        private const val NOTIFICATION_ID = 202
        const val ACTION_STOP = "com.example.engine.STOP_RUN"

        fun start(context: Context) {
            val intent = Intent(context, EngineRunService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {
                // Android refuses to start a foreground service from the background on
                // newer versions. The wake lock still holds the run, so this is a
                // convenience rather than a requirement.
                try {
                    context.startService(intent)
                } catch (_: Throwable) {
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, EngineRunService::class.java))
            }
        }
    }
}
