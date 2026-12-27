package com.kuweera.freeconnectvpn.core.network

import java.net.ServerSocket
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NetworkTest {
    @Test(expected = IllegalArgumentException::class)
    fun rejectsPlainHttp() {
        fetchSubscription("http://example.com/sub")
    }

    @Test fun detectsOpenAndClosedPorts() {
        val server = ServerSocket(0)
        val port = server.localPort
        assertNotNull(tcpConnectMillis("127.0.0.1", port))
        server.close()
        assertNull(tcpConnectMillis("127.0.0.1", port))
    }
}
