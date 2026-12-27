package com.kuweera.freeconnectvpn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.kuweera.freeconnectvpn.core.common.ConnectionState
import com.kuweera.freeconnectvpn.core.config.ParseResult
import com.kuweera.freeconnectvpn.core.config.ShareLinkParser
import com.kuweera.freeconnectvpn.feature.home.HomeScreen
import com.kuweera.freeconnectvpn.feature.importer.ImportPanel
import com.kuweera.freeconnectvpn.feature.servers.ServersScreen
import com.kuweera.freeconnectvpn.feature.settings.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Tab(val label: String, val icon: Int) {
    Home("Home", R.drawable.ic_home),
    Servers("Servers", R.drawable.ic_servers),
    Tools("Tools", R.drawable.ic_tools),
    Settings("Settings", R.drawable.ic_settings),
}

class MainActivity : ComponentActivity() {
    private val servers: ServersViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colors = if (isSystemInDarkTheme()) {
                darkColorScheme(primary = Color(0xFF6FD6C4))
            } else {
                lightColorScheme(primary = Color(0xFF00695C))
            }
            MaterialTheme(colorScheme = colors) {
                var tab by rememberSaveable { mutableStateOf(Tab.Home) }
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            Tab.entries.forEach { item ->
                                NavigationBarItem(
                                    selected = tab == item,
                                    onClick = { tab = item },
                                    icon = { Icon(painterResource(item.icon), contentDescription = null) },
                                    label = { Text(item.label) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    val modifier = Modifier.padding(padding)
                    when (tab) {
                        Tab.Home -> {
                            val selected = servers.list.selected
                            val parsed = selected?.let { ShareLinkParser.parse(it.link) } as? ParseResult.Success
                            HomeScreen(
                                ConnectionState.Disconnected,
                                selected?.name,
                                parsed?.profile?.protocol?.label,
                                modifier,
                            )
                        }
                        Tab.Servers -> ServersScreen(
                            list = servers.list,
                            message = servers.message,
                            tests = servers.tests,
                            importPanel = { ImportPanel(servers::importText, servers::importFile) },
                            onTest = servers::test,
                            onRefresh = servers::refresh,
                            onRemoveSubscription = servers::removeSubscription,
                            onSelect = servers::select,
                            onRename = servers::rename,
                            onDelete = servers::delete,
                            modifier = modifier,
                        )
                        Tab.Tools -> Text("Tools are not built yet.", modifier)
                        Tab.Settings -> {
                            val engine by produceState("Checking Xray engine...") {
                                value = withContext(Dispatchers.IO) { XrayEngine.status() }
                            }
                            SettingsScreen(engine, modifier)
                        }
                    }
                }
            }
        }
    }
}
