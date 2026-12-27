package com.kuweera.freeconnectvpn.core.network

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private const val MAX_BYTES = 1_000_000

/** Blocking; call off the main thread. Error messages never contain the URL. */
fun fetchSubscription(address: String): String {
    require(address.startsWith("https://", ignoreCase = true)) { "Only https:// subscriptions are allowed" }
    val connection = URL(address).openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("User-Agent", "FreeConnectVPN")
        if (connection.responseCode != 200) throw IOException("Server answered ${connection.responseCode}")
        val out = ByteArrayOutputStream()
        connection.inputStream.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (out.size() + read > MAX_BYTES) throw IOException("Subscription is too large")
                out.write(buffer, 0, read)
            }
        }
        return out.toString("UTF-8")
    } finally {
        connection.disconnect()
    }
}

/** Time to open a TCP connection in milliseconds, or null. This does not test the VPN protocol. */
fun tcpConnectMillis(host: String, port: Int, timeoutMillis: Int = 5_000): Long? = try {
    Socket().use { socket ->
        val address = InetSocketAddress(host, port)
        val start = System.nanoTime()
        socket.connect(address, timeoutMillis)
        (System.nanoTime() - start) / 1_000_000
    }
} catch (e: IOException) {
    null
}
