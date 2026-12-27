package com.kuweera.freeconnectvpn.core.config

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubscriptionTest {
    // All values here are made up.
    private val id = "11111111-2222-3333-4444-555555555555"
    private val a = "vless://$id@a.example.com:443?security=tls#A"
    private val b = "vless://$id@b.example.com:443?security=tls#B"
    private val sub = Subscription("s", "Test", "https://example.com/sub")
    private var n = 0
    private val newId = { "${n++}" }

    private val json = """{"remarks":"J","outbounds":[{"protocol":"vless",
        "settings":{"vnext":[{"address":"example.com","port":443,"users":[{"id":"$id"}]}]},
        "streamSettings":{"network":"ws","security":"tls"}}]}"""

    @Test fun importsJsonUnchanged() {
        val report = ServerList().importLinks(json, newId = newId)
        assertEquals(1, report.added)
        assertEquals("J", report.list.servers[0].name)
        assertEquals(json, report.list.servers[0].link)
    }

    @Test fun importsJsonArray() =
        assertEquals(1, ServerList().importLinks("[$json]", newId = newId).added)

    @Test fun importsBase64List() {
        val body = Base64.getEncoder().encodeToString("$a\n$b".toByteArray())
        assertEquals(2, ServerList().applySubscription(sub, body, newId).added)
    }

    @Test fun badRefreshKeepsSavedServers() {
        val saved = ServerList().applySubscription(sub, a, newId).list
        listOf("", "<html>error</html>", "[]", "{}").forEach {
            assertEquals(saved, saved.applySubscription(sub, it, newId).list)
        }
    }

    @Test fun refreshKeepsNameAndSelection() {
        var list = ServerList().applySubscription(sub, a, newId).list
        val first = list.servers[0].id
        list = list.select(first).rename(first, "Mine")
        list = list.applySubscription(sub, "$a\n$b", newId).list
        assertEquals("Mine", list.selected?.name)
        assertEquals(2, list.servers.size)
        list = list.applySubscription(sub, b, newId).list
        assertNull(list.selectedId)
        assertEquals(1, list.servers.size)
    }

    @Test fun removingSubscriptionKeepsManualServers() {
        val manual = ServerList().importLinks(a, newId = newId).list
        val both = manual.applySubscription(sub, b, newId).list
        assertEquals(manual, both.removeSubscription("s"))
    }
}
