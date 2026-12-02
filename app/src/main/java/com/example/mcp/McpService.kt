package com.example.mcp

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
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
    private var nsdManager: NsdManager? = null
    private var registration: NsdManager.RegistrationListener? = null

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
                _running.value = true
                publishOverMdns(created.port)
                startForegroundWithNotification()
            } else {
                _running.value = false
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        unpublishOverMdns()
        server?.stop()
        server = null
        _url.value = null
        _mdnsUrl.value = null
        _running.value = false
        super.onDestroy()
    }

    /**
     * Announces this phone on the network under a name instead of an address.
     *
     * An address changes every time the phone joins a different network, and a client
     * that has to be reconfigured each time is a connector nobody keeps. A name does not
     * change: `bpy-model-lab.local` resolves to whichever address the phone has right
     * now, so the configuration in a desktop client is written once.
     */
    private fun publishOverMdns(port: Int) {
        val manager = getSystemService(NsdManager::class.java) ?: return
        nsdManager = manager
        val info = NsdServiceInfo().apply {
            serviceName = MDNS_SERVICE_NAME
            serviceType = MDNS_SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                _mdnsUrl.value = "http://${MDNS_SERVICE_NAME}.local:$port/mcp"
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _mdnsUrl.value = null
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _mdnsUrl.value = null
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                _mdnsUrl.value = null
            }
        }
        registration = listener
        try {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Throwable) {
            _mdnsUrl.value = null
        }
    }

    private fun unpublishOverMdns() {
        val listener = registration ?: return
        registration = null
        runCatching { nsdManager?.unregisterService(listener) }
        nsdManager = null
    }

    private fun startForegroundWithNotification() {
        val address = _url.value
        val name = _mdnsUrl.value
        val restricted = !BackgroundAccess.isUnrestricted(this)
        val note = when {
            address == null -> "Starting the connector…"
            restricted -> "Listening at\n${name ?: address}\n\nBackground access is restricted: " +
                "a script that runs while this phone is idle may be stopped. Open the app and " +
                "tap Allow background access."
            name != null -> "Clients on this network can reach this phone at\n$name\n$address"
            address.contains("127.0.0.1") ->
                "Listening on this phone only.\n$address\nConnect to Wi-Fi for an address other devices can reach."
            else -> "Any MCP client on this network can reach this phone at\n$address"
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            // A notification icon is a silhouette, so the artwork's own shape is the right
            // one. The whole picture would shrink to a smudge at twenty-four pixels.
            .setSmallIcon(R.drawable.ic_notification_mark)
            .setContentTitle("BPy connector is on")
            .setContentText(if (restricted) "Background access is restricted" else (name ?: address ?: "Starting…"))
            .setStyle(NotificationCompat.BigTextStyle().bigText(note))
            .setOngoing(true)
            .addAction(0, "Open", PendingIntent.getActivity(
                this, 2,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ))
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

        /**
         * The name this phone answers to on the network.
         *
         * No spaces and no capitals: every operating system's resolver accepts
         * `something.local` without being taught to find anything else.
         */
        const val MDNS_SERVICE_NAME = "bpy-model-lab"
        private const val MDNS_SERVICE_TYPE = "_bpy._tcp."

        private val _url = MutableStateFlow<String?>(null)
        /** The address to paste into a client, or null while the connector is off. */
        val url: StateFlow<String?> = _url.asStateFlow()

        private val _running = MutableStateFlow(false)
        /**
         * Whether the server is actually listening.
         *
         * This is kept apart from the address on purpose. The switch used to read the
         * address, so a phone with no Wi-Fi — a tunnel address, or none at all — showed
         * the connector as off while it was up and answering, which is the worst possible
         * answer: the switch says off, and the server says yes.
         */
        val running: StateFlow<Boolean> = _running.asStateFlow()

        private val _mdnsUrl = MutableStateFlow<String?>(null)
        /**
         * The address to give a client, when the network can resolve the name.
         *
         * This is the one worth writing into a client: it does not change when the phone
         * joins another network.
         */
        val mdnsUrl: StateFlow<String?> = _mdnsUrl.asStateFlow()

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
