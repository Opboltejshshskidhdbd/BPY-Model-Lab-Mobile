package com.example.mcp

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
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Keeps the MCP server alive while the phone is not looking at the app.
 *
 * A connector is only useful if it answers when the desktop calls, and the desktop calls
 * when the user is at the desktop, not while they are holding the phone. So the server
 * runs in a foreground service with a notification that says the address and offers a
 * Stop, rather than in an activity that dies when the screen turns off.
 */
class McpService : Service() {

    private var server: McpServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        startForegroundWithNotification()
        if (server == null) {
            val created = McpServer(this, token(this))
            if (created.start()) {
                server = created
                _url.value = created.localUrl()
                startForegroundWithNotification()
            } else {
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        _url.value = null
        super.onDestroy()
    }

    private fun startForegroundWithNotification() {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            // A notification icon is a silhouette, so the artwork's own shape is the right
            // one. The whole picture would shrink to a smudge at twenty-four pixels.
            .setSmallIcon(R.drawable.ic_notification_mark)
            .setContentTitle("BPy connector is on")
            .setContentText(_url.value ?: "Starting…")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                _url.value?.let { "Any MCP client on this Wi-Fi can reach this phone at\n$it" }
                    ?: "Starting the connector…"
            ))
            .setOngoing(true)
            .addAction(0, "Stop", PendingIntent.getService(
                this, 1,
                Intent(this, McpService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ))
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel() {
        // NotificationChannel is API 26. The app's floor is 24, and an unguarded call is a
        // crash there as well as a lint error.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "BPy connector", NotificationManager.IMPORTANCE_LOW)
        )
    }

    companion object {
        private const val CHANNEL_ID = "bpy_mcp"
        private const val NOTIFICATION_ID = 101
        private const val PREFS = "bpy_mcp"
        const val ACTION_START = "com.example.mcp.START"
        const val ACTION_STOP = "com.example.mcp.STOP"

        private val _url = MutableStateFlow<String?>(null)
        /** The address to paste into a client, or null while the connector is off. */
        val url: StateFlow<String?> = _url.asStateFlow()

        /** The bearer token every client must send. Created once and kept on this phone. */
        fun token(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            var token = prefs.getString("token", null)
            if (token.isNullOrBlank()) {
                token = UUID.randomUUID().toString()
                prefs.edit().putString("token", token).apply()
            }
            return token
        }

        fun regenerateToken(context: Context): String {
            val fresh = UUID.randomUUID().toString()
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString("token", fresh).apply()
            return fresh
        }

        fun start(context: Context) {
            val intent = Intent(context, McpService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, McpService::class.java).setAction(ACTION_STOP))
        }
    }
}
