package com.kuweera.freeconnectvpn.core.config

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigTest {
    // All values here are made up.
    private val id = "11111111-2222-3333-4444-555555555555"
    private val vless = "vless://$id@example.com:443?type=ws&security=tls&path=%2Fws#My%20Server"
    private fun vmess(json: String) = "vmess://" + Base64.getEncoder().encodeToString(json.toByteArray())

    private fun ok(link: String) = (ShareLinkParser.parse(link) as ParseResult.Success).profile
    private fun rejected(link: String) = assertTrue(ShareLinkParser.parse(link) is ParseResult.Failure)

    @Test fun parsesVless() {
        val p = ok(vless)
        assertEquals("My Server", p.name)
        assertEquals("example.com", p.host)
        assertEquals(443, p.port)
        assertEquals("ws", p.transport)
        assertEquals("tls", p.security)
        assertEquals(vless, p.link)
    }

    @Test fun parsesIpv6() = assertEquals("2001:db8::1", ok("vless://$id@[2001:db8::1]:443").host)

    @Test fun warnsWithoutTls() = assertTrue(ok("vless://$id@example.com:80").warnings.isNotEmpty())

    @Test fun parsesVmess() {
        val p = ok(vmess("""{"v":"2","ps":"Test","add":"example.com","port":8443,"id":"$id","aid":"0","net":"ws","tls":"tls"}"""))
        assertEquals(Protocol.VMESS, p.protocol)
        assertEquals(8443, p.port)
        assertTrue(p.warnings.isEmpty())
    }

    @Test fun rejectsBadLinks() {
        rejected("")
        rejected("trojan://x@example.com:443")
        rejected("vless://example.com:443")
        rejected("vless://$id@example.com:70000")
        rejected("vless://$id@example.com")
        rejected("vless://$id@example.com:443?type=quic")
        rejected("vless://$id@example.com:443?security=reality")
        rejected("vmess://not-base64!!")
        rejected(vmess("""{"add":"example.com","port":"443"}"""))
    }

    @Test fun toStringHidesCredential() = assertFalse(ok(vless).toString().contains(id))

    @Test fun importKeepsGoodLinesAndReportsBad() {
        var n = 0
        val report = ServerList().importLinks("$vless\n\nrubbish\n$vless") { "${n++}" }
        assertEquals(1, report.added)
        assertEquals(1, report.duplicates)
        assertEquals(1, report.errors.size)
        assertTrue(report.errors[0].startsWith("Line 3"))
    }

    @Test fun renameSelectDelete() {
        val list = ServerList().importLinks(vless) { "a" }.list.select("a")
        assertEquals("New", list.rename("a", " New ").servers[0].name)
        assertEquals("My Server", list.rename("a", "  ").servers[0].name)
        assertEquals("a", list.selected?.id)
        assertNull(list.delete("a").selectedId)
    }
}
