package com.kuweera.freeconnectvpn

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kuweera.freeconnectvpn.core.config.ParseResult
import com.kuweera.freeconnectvpn.core.config.ServerList
import com.kuweera.freeconnectvpn.core.config.ShareLinkParser
import com.kuweera.freeconnectvpn.core.config.Subscription
import com.kuweera.freeconnectvpn.core.config.applySubscription
import com.kuweera.freeconnectvpn.core.config.importLinks
import com.kuweera.freeconnectvpn.core.database.ServerStore
import com.kuweera.freeconnectvpn.core.network.fetchSubscription
import com.kuweera.freeconnectvpn.core.network.tcpConnectMillis
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ServersViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ServerStore(app)
    private val lock = Mutex()
    private var loaded = false

    var list by mutableStateOf(ServerList())
        private set
    var message by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            lock.withLock {
                runCatching { withContext(Dispatchers.IO) { store.load() } }
                    .onSuccess { list = it; loaded = true }
                    .onFailure { message = "Saved servers could not be read. Nothing has been overwritten." }
            }
        }
    }

    /** Port test results by server ID. Not saved. */
    val tests = mutableStateMapOf<String, String>()

    fun importText(text: String) {
        val trimmed = text.trim()
        if (trimmed.startsWith("https://", ignoreCase = true) && trimmed.none { it.isWhitespace() }) {
            val host = Uri.parse(trimmed).host ?: "Subscription"
            val existing = list.subscriptions.firstOrNull { it.url == trimmed }
            refresh(existing ?: Subscription(UUID.randomUUID().toString(), host, trimmed))
        } else {
            change { current ->
                val report = current.importLinks(trimmed) { UUID.randomUUID().toString() }
                report.list to summary(report.added, report.duplicates, report.errors)
            }
        }
    }

    fun importFile(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { readLimited(uri) }.getOrNull() }
            if (text == null) {
                message = "Could not read that file (limit 1 MB)."
                return@launch
            }
            importText(text)
        }
    }

    private fun readLimited(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        return resolver.openInputStream(uri)!!.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                check(out.size() + read <= 1_000_000)
                out.write(buffer, 0, read)
            }
            out.toString("UTF-8")
        }
    }

    fun refresh(subscription: Subscription) {
        message = "Downloading subscription..."
        viewModelScope.launch {
            val body = runCatching { withContext(Dispatchers.IO) { fetchSubscription(subscription.url) } }
                .getOrElse {
                    message = "Download failed. Saved servers were kept."
                    return@launch
                }
            change { current ->
                val report = current.applySubscription(subscription, body) { UUID.randomUUID().toString() }
                val note = if (report.added == 0) {
                    "No new usable servers in the download. Saved servers were kept."
                } else {
                    summary(report.added, report.duplicates, report.errors)
                }
                report.list to note
            }
        }
    }

    fun removeSubscription(id: String) = change { it.removeSubscription(id) to null }

    fun test(id: String) {
        val server = list.servers.firstOrNull { it.id == id } ?: return
        val profile = (ShareLinkParser.parse(server.link) as? ParseResult.Success)?.profile ?: return
        if (profile.transport == "kcp") {
            tests[id] = "mKCP uses UDP, so a TCP port test does not apply"
            return
        }
        tests[id] = "Testing..."
        viewModelScope.launch {
            val millis = withContext(Dispatchers.IO) {
                runCatching { tcpConnectMillis(profile.host, profile.port) }.getOrNull()
            }
            tests[id] = if (millis == null) "Port did not answer" else "Port open, $millis ms (VPN not tested)"
        }
    }

    private fun summary(added: Int, duplicates: Int, errors: List<String>) =
        (listOf("Loaded $added, already saved $duplicates, rejected ${errors.size}") + errors.take(5))
            .joinToString("\n")

    fun rename(id: String, name: String) = change { it.rename(id, name) to null }
    fun delete(id: String) = change { it.delete(id) to null }
    fun select(id: String) = change { it.select(id) to null }

    /** The screen only shows a change after it has been written to storage. */
    private fun change(edit: (ServerList) -> Pair<ServerList, String?>) {
        viewModelScope.launch {
            lock.withLock {
                if (!loaded) return@withLock
                val (next, note) = edit(list)
                runCatching { withContext(Dispatchers.IO) { store.save(next) } }
                    .onSuccess { list = next; message = note }
                    .onFailure { message = "Could not save. Your change was not applied." }
            }
        }
    }
}
