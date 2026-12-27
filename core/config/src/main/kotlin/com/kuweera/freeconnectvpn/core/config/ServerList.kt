package com.kuweera.freeconnectvpn.core.config

import java.util.Base64
import org.json.JSONArray

/** What is saved for each server. [link] is a share link or an Xray JSON config. */
data class SavedServer(
    val id: String,
    val name: String,
    val link: String,
    val subscriptionId: String? = null,
) {
    override fun toString() = "SavedServer($id)"
}

data class Subscription(val id: String, val name: String, val url: String) {
    // The URL usually contains a private token.
    override fun toString() = "Subscription($id)"
}

data class ServerList(
    val servers: List<SavedServer> = emptyList(),
    val selectedId: String? = null,
    val subscriptions: List<Subscription> = emptyList(),
) {
    val selected: SavedServer? get() = servers.firstOrNull { it.id == selectedId }

    fun rename(id: String, name: String): ServerList =
        if (name.isBlank()) this
        else copy(servers = servers.map { if (it.id == id) it.copy(name = name.trim()) else it })

    fun delete(id: String) = copy(
        servers = servers.filterNot { it.id == id },
        selectedId = selectedId.takeUnless { it == id },
    )

    fun select(id: String) = if (servers.any { it.id == id }) copy(selectedId = id) else this

    fun removeSubscription(subscriptionId: String): ServerList {
        val kept = servers.filterNot { it.subscriptionId == subscriptionId }
        return ServerList(
            kept,
            selectedId.takeIf { selected -> kept.any { it.id == selected } },
            subscriptions.filterNot { it.id == subscriptionId },
        )
    }
}

data class ImportReport(val list: ServerList, val added: Int, val duplicates: Int, val errors: List<String>)

private data class Entry(val label: String, val text: String)

/** Accepts one JSON config, a JSON array, one link per line, or a base64 list of links. */
private fun entries(input: String): List<Entry> {
    var text = input.trim().removePrefix("\uFEFF")
    if (text.isNotEmpty() && !text.startsWith("{") && !text.startsWith("[") && "://" !in text) {
        runCatching {
            val compact = text.filterNot { it.isWhitespace() }.replace('-', '+').replace('_', '/')
            String(Base64.getDecoder().decode(compact), Charsets.UTF_8)
        }.onSuccess { if ("://" in it) text = it.trim() }
    }
    if (text.startsWith("{")) return listOf(Entry("Config", text))
    if (text.startsWith("[")) {
        runCatching {
            val array = JSONArray(text)
            (0 until array.length()).map { Entry("Item ${it + 1}", array.get(it).toString()) }
        }.onSuccess { return it }
    }
    return text.lines().mapIndexedNotNull { index, line ->
        if (line.isBlank()) null else Entry("Line ${index + 1}", line.trim())
    }
}

fun ServerList.importLinks(
    text: String,
    subscriptionId: String? = null,
    newId: () -> String,
): ImportReport {
    var result = this
    var added = 0
    var duplicates = 0
    val errors = mutableListOf<String>()
    entries(text).forEach { entry ->
        when (val parsed = ShareLinkParser.parse(entry.text)) {
            is ParseResult.Failure -> errors += "${entry.label}: ${parsed.reason}"
            is ParseResult.Success -> {
                val profile = parsed.profile
                if (result.servers.any { it.link == profile.link }) {
                    duplicates++
                } else {
                    val server = SavedServer(newId(), profile.name, profile.link, subscriptionId)
                    result = result.copy(servers = result.servers + server)
                    added++
                }
            }
        }
    }
    return ImportReport(result, added, duplicates, errors)
}

/**
 * Replaces one subscription's servers. If the download has no usable server the list is
 * returned unchanged. Unchanged entries keep their ID, name and selection.
 */
fun ServerList.applySubscription(
    subscription: Subscription,
    body: String,
    newId: () -> String,
): ImportReport {
    val old = servers.filter { it.subscriptionId == subscription.id }.associateBy { it.link }
    val others = copy(servers = servers.filterNot { it.subscriptionId == subscription.id })
    val report = others.importLinks(body, subscription.id, newId)
    if (report.added == 0) return report.copy(list = this)

    val merged = report.list.servers.map { server ->
        if (server.subscriptionId == subscription.id) old[server.link] ?: server else server
    }
    val list = ServerList(
        merged,
        selectedId.takeIf { selected -> merged.any { it.id == selected } },
        subscriptions.filterNot { it.id == subscription.id } + subscription,
    )
    return report.copy(list = list)
}
