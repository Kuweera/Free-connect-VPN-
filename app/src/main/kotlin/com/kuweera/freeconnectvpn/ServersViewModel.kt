package com.kuweera.freeconnectvpn

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kuweera.freeconnectvpn.core.config.ServerList
import com.kuweera.freeconnectvpn.core.config.importLinks
import com.kuweera.freeconnectvpn.core.database.ServerStore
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

    fun importLinks(text: String) = change { current ->
        val report = current.importLinks(text) { UUID.randomUUID().toString() }
        val summary = "Added ${report.added}, already saved ${report.duplicates}, rejected ${report.errors.size}"
        report.list to (listOf(summary) + report.errors.take(5)).joinToString("\n")
    }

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
