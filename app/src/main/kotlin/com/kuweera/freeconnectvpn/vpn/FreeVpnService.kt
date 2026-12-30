package com.kuweera.freeconnectvpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.kuweera.freeconnectvpn.MainActivity
import com.kuweera.freeconnectvpn.R
import com.kuweera.freeconnectvpn.core.common.ConnectionState
import com.kuweera.freeconnectvpn.core.config.XrayConfig
import com.kuweera.freeconnectvpn.core.database.ServerStore
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.thread

class FreeVpnService : VpnService() {
    private val worker = Executors.newSingleThreadExecutor()
    private var tunnel: ParcelFileDescriptor? = null

    /** Raised on every start and stop so that a late health check is ignored. */
    @Volatile private var attempt = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CONNECT) {
            showNotification()
            val state = VpnStatus.snapshot.value.state
            if (state == ConnectionState.Connecting || state == ConnectionState.Connected) {
                return START_NOT_STICKY
            }
            val current = ++attempt
            VpnStatus.move(ConnectionState.Connecting, null)
            worker.execute { connect(current) }
        } else {
            disconnect(ConnectionState.Disconnected)
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() = disconnect(ConnectionState.Disconnected)

    override fun onDestroy() {
        attempt++
        // Keep an error on screen; anything else is now disconnected.
        if (VpnStatus.snapshot.value.state !is ConnectionState.Error) {
            VpnStatus.move(ConnectionState.Disconnected)
        }
        worker.execute { closeTunnel() }
        worker.shutdown()
        super.onDestroy()
    }

    private fun connect(current: Int) {
        var userId: String? = null
        try {
            if (current != attempt) return
            closeTunnel()
            val server = ServerStore(this).load().selected ?: return fail(current, "Select a server first")
            VpnStatus.move(ConnectionState.Connecting, server.name)
            userId = server.link
            val pfd = Builder()
                .setSession("FreeConnect VPN")
                .setMtu(1500)
                .addAddress("10.111.0.1", 30)
                .addRoute("0.0.0.0", 0)
                // IPv6 goes into the tunnel too, so it cannot leak around it.
                .addAddress("fd00:111::1", 126)
                .addRoute("::", 0)
                .addDnsServer("1.1.1.1")
                .establish() ?: return fail(current, "VPN permission is missing")
            tunnel = pfd
            XrayEngine.start(this, XrayConfig.build(server.link, pfd.fd).json)
            thread { healthCheck(current) }
        } catch (e: Throwable) {
            fail(current, safeMessage(e, userId))
        }
    }

    /** This app's traffic is inside the tunnel, so success means the whole path works. */
    private fun healthCheck(current: Int) {
        repeat(3) {
            if (current != attempt) return
            val passed = runCatching {
                val connection = URL(CHECK_URL).openConnection() as HttpsURLConnection
                try {
                    connection.connectTimeout = 8_000
                    connection.readTimeout = 8_000
                    connection.useCaches = false
                    connection.setRequestProperty("Connection", "close")
                    connection.responseCode == 204
                } finally {
                    connection.disconnect()
                }
            }.getOrDefault(false)
            if (passed) {
                if (current == attempt) VpnStatus.move(ConnectionState.Connected)
                return
            }
            Thread.sleep(1_000)
        }
        if (!worker.isShutdown) {
            runCatching { worker.execute { fail(current, "No internet through this server") } }
        }
    }

    private fun fail(current: Int, message: String) {
        if (current == attempt) disconnect(ConnectionState.Error(message))
    }

    private fun disconnect(end: ConnectionState) {
        val stamp = ++attempt
        VpnStatus.move(end)
        if (worker.isShutdown) return
        worker.execute {
            closeTunnel()
            // A newer connect request must not be stopped by this older one.
            if (stamp == attempt) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun closeTunnel() {
        val open = tunnel ?: return
        XrayEngine.stop()
        runCatching { open.close() }
        tunnel = null
    }

    // Engine errors can quote the config, so anything identifying is removed.
    private fun safeMessage(e: Throwable, link: String?): String {
        if (e is IllegalArgumentException && e.message != null) return e.message!!
        val text = e.message.orEmpty()
            .replace(Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"), "[id]")
        val safe = text.isNotEmpty() && link != null && !link.startsWith("{") && "://" !in text
        return if (safe) "Engine: ${text.take(160)}" else "Engine could not start (${e.javaClass.simpleName})"
    }

    private fun showNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "VPN connection", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("FreeConnect VPN is running")
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else {
            startForeground(1, notification)
        }
    }

    companion object {
        private const val ACTION_CONNECT = "com.kuweera.freeconnectvpn.CONNECT"
        private const val ACTION_DISCONNECT = "com.kuweera.freeconnectvpn.DISCONNECT"
        private const val CHANNEL = "vpn"
        private val CHECK_URL = "https://${XrayConfig.CHECK_HOST}/generate_204"

        fun connect(context: Context) {
            context.startForegroundService(
                Intent(context, FreeVpnService::class.java).setAction(ACTION_CONNECT),
            )
        }

        fun disconnect(context: Context) {
            context.startService(Intent(context, FreeVpnService::class.java).setAction(ACTION_DISCONNECT))
        }
    }
}
