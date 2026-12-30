package com.kuweera.freeconnectvpn.core.config

import java.io.File
import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class ProtocolMatrixTest {
    // All values here are made up.
    private val id = "11111111-2222-3333-4444-555555555555"
    private val pin = "a".repeat(64)

    private fun config(link: String) = JSONObject(XrayConfig.build(link, 7).json)
    private fun proxy(link: String) = config(link).getJSONArray("outbounds").getJSONObject(0)

    /** Written without the TUN parts, which only exist on Android. */
    private fun sample(name: String, link: String) {
        val json = config(link).apply { remove("inbounds"); remove("env") }
        File("build/xray-samples").apply { mkdirs() }.resolve("$name.json").writeText(json.toString())
    }

    @Test fun everyProtocolAndTransport() {
        for (protocol in listOf("vless", "vmess", "trojan")) {
            for (transport in listOf("tcp", "raw", "ws", "grpc")) {
                val link = "$protocol://$id@example.com:443?security=tls&type=$transport&sni=s.example.com" +
                    "&host=h.example.com&path=%2Fp&serviceName=svc"
                val out = proxy(link)
                assertEquals(protocol, out.getString("protocol"))
                val stream = out.getJSONObject("streamSettings")
                assertEquals(if (transport == "raw") "tcp" else transport, stream.getString("network"))
                assertEquals("s.example.com", stream.getJSONObject("tlsSettings").getString("serverName"))
                if (transport == "ws") {
                    assertEquals("h.example.com", stream.getJSONObject("wsSettings").getString("host"))
                }
                if (transport == "grpc") {
                    assertEquals("svc", stream.getJSONObject("grpcSettings").getString("serviceName"))
                }
                assertTrue(XrayConfig.build(link, 1).udp.contains("not verified"))
                sample("$protocol-$transport", link)
            }
        }
    }

    @Test fun pinsAndVerifyNames() {
        val link = "vless://$id@example.com:443?security=tls&pcs=$pin,$pin&vcn=a.example.com"
        val tls = proxy(link).getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertEquals("$pin,$pin", tls.getString("pinnedPeerCertSha256"))
        assertEquals("a.example.com", tls.getString("verifyPeerCertByName"))
        sample("pinned", link)
    }

    @Test fun refusesUnsafeOrBadSettings() {
        listOf(
            "vless://$id@example.com:443?security=tls&allowInsecure=1&pcs=$pin",
            "vless://$id@example.com:443?security=tls&pcs=abc",
            "vless://$id@example.com:443?pcs=$pin",
            "trojan://pw@example.com:443?security=none",
        ).forEach { assertThrows(IllegalArgumentException::class.java) { XrayConfig.build(it, 1) } }
    }

    private fun json(extra: String, stream: String = """"network":"ws","security":"tls"""") =
        """{"outbounds":[
            {"tag":"main","protocol":"vless",
             "settings":{"vnext":[{"address":"example.com","port":443,"users":[{"id":"$id","encryption":"none"}]}]},
             "streamSettings":{$stream}},
            {"tag":"direct","protocol":"freedom"}]$extra}"""

    @Test fun keepsHeadersAndUnknownProperties() {
        val stream = """"network":"ws","security":"tls","wsSettings":{"headers":{"X-Test":"1"}},"custom":5"""
        val result = proxy(json("", stream)).getJSONObject("streamSettings")
        assertEquals("1", result.getJSONObject("wsSettings").getJSONObject("headers").getString("X-Test"))
        assertEquals(5, result.getInt("custom"))
        sample("json-headers", json("", stream))
    }

    @Test fun wiresDnsAndRouting() {
        val text = json(
            ""","inbounds":[{"tag":"socks"}],"policy":{},
            "dns":{"servers":["1.1.1.1"]},
            "routing":{"rules":[{"type":"field","inboundTag":["socks"],"domain":["full:a.example.com"],"outboundTag":"direct"}]}""",
        )
        val built = XrayConfig.build(text, 1)
        val result = JSONObject(built.json)
        val rules = result.getJSONObject("routing").getJSONArray("rules")
        assertEquals(3, rules.length())
        assertEquals("main", rules.getJSONObject(0).getString("outboundTag"))
        assertEquals("53", rules.getJSONObject(1).getString("port"))
        assertEquals("tun-in", rules.getJSONObject(2).getJSONArray("inboundTag").getString(0))
        assertTrue(result.has("dns"))
        assertTrue(built.notes.any { it.startsWith("Not used: inbounds, policy") })
        sample("json-dns-routing", text)
    }

    @Test fun refusesWhatCannotBeHonoured() {
        listOf(
            json(""","routing":{"rules":[{"ip":["geoip:private"],"outboundTag":"direct"}]}"""),
            json(""","dns":{"servers":["localhost"]}"""),
            json(""","routing":{"balancers":[{"tag":"b"}]}"""),
        ).forEach { assertThrows(IllegalArgumentException::class.java) { XrayConfig.build(it, 1) } }
    }

    @Test fun buildsReality() {
        val key = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 1 })
        sample("vless-reality", "vless://$id@example.com:443?security=reality&pbk=$key&sid=ab&sni=example.com")
    }
}
