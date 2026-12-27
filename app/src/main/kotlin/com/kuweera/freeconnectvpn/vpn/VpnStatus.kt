package com.kuweera.freeconnectvpn.vpn

import android.os.SystemClock
import com.kuweera.freeconnectvpn.core.common.ConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VpnSnapshot(
    val state: ConnectionState = ConnectionState.Disconnected,
    val serverName: String? = null,
    val connectedAt: Long? = null,
)

/** Written only by the VPN service; the screen only reads it. */
object VpnStatus {
    private val mutable = MutableStateFlow(VpnSnapshot())
    val snapshot = mutable.asStateFlow()

    @Synchronized
    fun move(next: ConnectionState, serverName: String? = mutable.value.serverName) {
        val current = mutable.value
        if (current.state != next && !current.state.canMoveTo(next)) return
        val since = when {
            next != ConnectionState.Connected -> null
            else -> current.connectedAt ?: SystemClock.elapsedRealtime()
        }
        mutable.value = VpnSnapshot(next, serverName, since)
    }
}
