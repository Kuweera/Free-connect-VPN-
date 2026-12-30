package com.kuweera.freeconnectvpn.core.config

import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class XrayConfigTest {
    // All values here are made up.
    private val id = "11111111-2222-3333-4444-555555555555"

    private fun outbound(link: String) =
        JSONObject(XrayConfig.build(link, 7).json).getJSONArray("outbounds").getJSONObject(0)

    @Test fun passesTunDescriptor() {
        val config = JSONObject(XrayConfig.build("vless://$id@example.com:443?security=tls", 42).json)
        assertEquals("42", config.getJSONObject("env").getString("xray.tun.fd"))
    }

    @Test fun buildsVlessWebSocketTls() {
        val stream = outbound("vless://$id@example.com:443?type=ws&security=tls&path=%2Fa&host=h.example.com")
            .getJSONObject("streamSettings")
        assertEquals("/a", stream.getJSONObject("wsSettings").getString("path"))
        assertEquals("h.example.com", stream.getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test fun buildsReality() {
        val reality = outbound("vless://$id@example.com:443?security=reality&pbk=KEY&sid=ab&sni=s.example.com")
            .getJSONObject("streamSettings").getJSONObject("realitySettings")
        assertEquals("KEY", reality.getString("publicKey"))
        assertEquals("s.example.com", reality.getString("serverName"))
    }

    @Test fun buildsBothVmessFormats() {
        val legacy = """{"add":"example.com","port":"443","id":"$id","net":"ws","tls":"tls"}"""
        val encoded = "vmess://" + Base64.getEncoder().encodeToString(legacy.toByteArray())
        assertEquals("vmess", outbound(encoded).getString("protocol"))
        assertEquals("vmess", outbound("vmess://$id@example.com:443?security=tls").getString("protocol"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesSkippingCertificateChecks() {
        XrayConfig.build("vless://$id@example.com:443?security=tls&allowInsecure=1", 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesHeaderDisguise() {
        XrayConfig.build("vless://$id@example.com:80?headerType=http", 1)
    }
}
