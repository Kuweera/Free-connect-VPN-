package com.kuweera.freeconnectvpn.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kuweera.freeconnectvpn.core.common.ConnectionState

@Composable
fun HomeScreen(
    state: ConnectionState,
    serverName: String?,
    protocol: String?,
    duration: String?,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("FreeConnect VPN", style = MaterialTheme.typography.titleMedium)
        Text(state.label(), style = MaterialTheme.typography.displaySmall)
        Text(
            if (state == ConnectionState.Connected) "A test request passed through your server."
            else "Your traffic is not confirmed to be protected.",
        )
        val active = state == ConnectionState.Connecting || state == ConnectionState.Connected ||
            state == ConnectionState.Reconnecting
        Button(
            onClick = if (active) onDisconnect else onConnect,
            enabled = active || serverName != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (active) "Disconnect" else "Connect")
        }
        HorizontalDivider()
        listOf(
            "Server" to (serverName ?: "None selected"),
            "Protocol" to (protocol ?: "Not available"),
            "Duration" to (duration ?: "Not available"),
            "Upload speed" to "Not available",
            "Download speed" to "Not available",
            "Data used" to "Not available",
        ).forEach { (name, value) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(name)
                    Text(value)
                }
            }
    }
}

private fun ConnectionState.label(): String = when (this) {
    ConnectionState.Disconnected -> "Disconnected"
    ConnectionState.Connecting -> "Connecting"
    ConnectionState.Connected -> "Connected"
    ConnectionState.Reconnecting -> "Reconnecting"
    is ConnectionState.Error -> "Error: $message"
}
