package com.kuweera.freeconnectvpn.feature.servers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kuweera.freeconnectvpn.core.config.ParseResult
import com.kuweera.freeconnectvpn.core.config.SavedServer
import com.kuweera.freeconnectvpn.core.config.ServerList
import com.kuweera.freeconnectvpn.core.config.ShareLinkParser
import com.kuweera.freeconnectvpn.core.config.Subscription
import com.kuweera.freeconnectvpn.core.config.XrayConfig

@Composable
fun ServersScreen(
    list: ServerList,
    message: String?,
    tests: Map<String, String>,
    importPanel: @Composable () -> Unit,
    onTest: (String) -> Unit,
    onRefresh: (Subscription) -> Unit,
    onRemoveSubscription: (String) -> Unit,
    onSelect: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var renaming by remember { mutableStateOf<SavedServer?>(null) }
    var deleting by remember { mutableStateOf<SavedServer?>(null) }

    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Servers", style = MaterialTheme.typography.headlineMedium) }
        item { importPanel() }
        if (message != null) item { Text(message) }
        items(list.subscriptions, key = { "sub-" + it.id }) { subscription ->
            Text("Subscription: ${subscription.name}")
            Row {
                TextButton(onClick = { onRefresh(subscription) }) { Text("Refresh") }
                TextButton(onClick = { onRemoveSubscription(subscription.id) }) { Text("Remove with its servers") }
            }
        }
        if (list.servers.isEmpty()) item { Text("No saved servers.") }
        items(list.servers, key = { it.id }) { server ->
            val profile = remember(server.link) {
                (ShareLinkParser.parse(server.link) as? ParseResult.Success)?.profile
            }
            // What connecting would do: notes and UDP support, or why it would be refused.
            val details = remember(server.link) {
                runCatching { XrayConfig.build(server.link, 0) }.fold(
                    { it.notes + it.udp },
                    { listOf("Will not connect: ${(it as? IllegalArgumentException)?.message ?: "config error"}") },
                )
            }
            ListItem(
                leadingContent = {
                    RadioButton(selected = server.id == list.selectedId, onClick = { onSelect(server.id) })
                },
                headlineContent = { Text(server.name) },
                supportingContent = {
                    Text(
                        if (profile == null) "Cannot be read by this version"
                        else (listOf("${profile.protocol.label}, ${profile.transport}, ${profile.security}",
                            "${profile.host}:${profile.port}") + profile.warnings + details).joinToString("\n"),
                    )
                },
            )
            Row {
                TextButton(onClick = { onTest(server.id) }) { Text("Test port") }
                TextButton(onClick = { renaming = server }) { Text("Rename") }
                TextButton(onClick = { deleting = server }) { Text("Delete") }
            }
            tests[server.id]?.let { Text(it) }
            HorizontalDivider()
        }
    }

    renaming?.let { server ->
        var name by remember(server.id) { mutableStateOf(server.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename server") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { onRename(server.id, name); renaming = null }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { server ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${server.name}?") },
            confirmButton = {
                TextButton(onClick = { onDelete(server.id); deleting = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}
