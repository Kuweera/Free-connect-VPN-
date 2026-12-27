package com.kuweera.freeconnectvpn.core.config

/** What is saved for each server. */
data class SavedServer(val id: String, val name: String, val link: String) {
    override fun toString() = "SavedServer($id)"
}

data class ServerList(val servers: List<SavedServer> = emptyList(), val selectedId: String? = null) {
    val selected: SavedServer? get() = servers.firstOrNull { it.id == selectedId }

    fun rename(id: String, name: String): ServerList =
        if (name.isBlank()) this
        else copy(servers = servers.map { if (it.id == id) it.copy(name = name.trim()) else it })

    fun delete(id: String) = ServerList(
        servers.filterNot { it.id == id },
        selectedId.takeUnless { it == id },
    )

    fun select(id: String) = if (servers.any { it.id == id }) copy(selectedId = id) else this
}

data class ImportReport(val list: ServerList, val added: Int, val duplicates: Int, val errors: List<String>)

/** One link per line. Bad lines are reported and never affect servers already saved. */
fun ServerList.importLinks(text: String, newId: () -> String): ImportReport {
    var result = this
    var added = 0
    var duplicates = 0
    val errors = mutableListOf<String>()
    text.lines().forEachIndexed { index, line ->
        if (line.isBlank()) return@forEachIndexed
        when (val parsed = ShareLinkParser.parse(line)) {
            is ParseResult.Failure -> errors += "Line ${index + 1}: ${parsed.reason}"
            is ParseResult.Success -> {
                val profile = parsed.profile
                if (result.servers.any { it.link == profile.link }) {
                    duplicates++
                } else {
                    result = result.copy(servers = result.servers + SavedServer(newId(), profile.name, profile.link))
                    added++
                }
            }
        }
    }
    return ImportReport(result, added, duplicates, errors)
}
