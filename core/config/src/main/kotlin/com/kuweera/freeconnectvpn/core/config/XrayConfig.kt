package com.kuweera.freeconnectvpn.core.config

import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds the config handed to Xray. Settings that cannot be carried over exactly are
 * refused with [IllegalArgumentException] instead of being dropped.
 */
object XrayConfig {
    fun build(link: String, tunFd: Int): String {
        val parsed = ShareLinkParser.parse(link)
        require(parsed is ParseResult.Success) { "Saved server could not be read" }
        val profile = parsed.profile
        val text = profile.link
        val outbound = when {
            text.startsWith("{") -> fromJson(text)
            profile.protocol == Protocol.VMESS && '@' !in text.substringBefore('#') -> fromLegacyVmess(profile)
            else -> fromUri(profile)
        }.put("tag", "proxy")

        val inbound = JSONObject()
            .put("tag", "tun-in")
            .put("protocol", "tun")
            .put("settings", JSONObject().put("name", "tun0").put("mtu", 1500))
        return JSONObject()
            .put("env", JSONObject().put("xray.tun.fd", tunFd.toString()))
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("inbounds", JSONArray().put(inbound))
            .put("outbounds", JSONArray().put(outbound))
            .toString()
    }

    private fun fromJson(text: String): JSONObject {
        val outbounds = JSONObject(text).getJSONArray("outbounds")
        val outbound = (0 until outbounds.length()).map { outbounds.getJSONObject(it) }
            .first { it.optString("protocol") in setOf("vless", "vmess") }
        val sockopt = outbound.optJSONObject("streamSettings")?.optJSONObject("sockopt")
        require(sockopt?.optString("dialerProxy").isNullOrEmpty()) { "Chained proxies are not supported yet" }
        require(!outbound.has("proxySettings")) { "Chained proxies are not supported yet" }
        return outbound
    }

    private fun fromUri(profile: ServerProfile): JSONObject {
        val params = ShareLinkParser.queryParams(profile.link)
        listOf("fm", "ech", "pcs", "vcn", "pqv").forEach {
            require(params[it].isNullOrEmpty()) { "Link option '$it' is not supported yet" }
        }
        require(params["allowInsecure"] !in setOf("1", "true")) { "Skipping certificate checks is not allowed" }
        val user = JSONObject().put("id", ShareLinkParser.uriUserId(profile.link))
        if (profile.protocol == Protocol.VLESS) {
            user.put("encryption", params["encryption"].orEmpty().ifEmpty { "none" })
            params["flow"]?.takeIf { it.isNotEmpty() }?.let { user.put("flow", it) }
        } else {
            user.put("security", params["encryption"].orEmpty().ifEmpty { "auto" })
        }
        return outbound(profile, user, params)
    }

    private fun fromLegacyVmess(profile: ServerProfile): JSONObject {
        val json = ShareLinkParser.legacyVmessJson(profile.link)
        fun text(key: String) = if (json.isNull(key)) "" else json.opt(key).toString()
        val user = JSONObject().put("id", text("id")).put("security", text("scy").ifEmpty { "auto" })
        val params = mutableMapOf(
            "host" to text("host"), "path" to text("path"), "sni" to text("sni"),
            "alpn" to text("alpn"), "fp" to text("fp"),
        )
        // In this format "path" and "type" mean different things for gRPC.
        if (profile.transport == "grpc") {
            params["serviceName"] = text("path")
            params["mode"] = text("type")
        } else {
            params["headerType"] = text("type")
        }
        return outbound(profile, user, params)
    }

    private fun outbound(profile: ServerProfile, user: JSONObject, params: Map<String, String>): JSONObject {
        fun value(key: String) = params[key]?.takeIf { it.isNotEmpty() }
        fun JSONObject.copy(from: String, to: String = from) = apply { value(from)?.let { put(to, it) } }

        val transport = if (profile.transport == "raw") "tcp" else profile.transport
        if (transport == "tcp" || transport == "kcp") {
            require(value("headerType") in setOf(null, "none")) { "Header disguise is not supported yet" }
            require(value("seed") == null) { "mKCP seed is not supported" }
        }
        val stream = JSONObject().put("network", transport).put("security", profile.security)
        when (transport) {
            "ws" -> stream.put("wsSettings", JSONObject().copy("path").copy("host"))
            "httpupgrade" -> stream.put("httpupgradeSettings", JSONObject().copy("path").copy("host"))
            "grpc" -> stream.put(
                "grpcSettings",
                JSONObject().copy("serviceName").copy("authority").put("multiMode", value("mode") == "multi"),
            )
            "xhttp" -> {
                val xhttp = JSONObject().copy("path").copy("host").copy("mode")
                value("extra")?.let { xhttp.put("extra", JSONObject(it)) }
                stream.put("xhttpSettings", xhttp)
            }
        }
        when (profile.security) {
            "tls" -> {
                val tls = JSONObject().copy("fp", "fingerprint")
                (value("sni") ?: value("host"))?.let { tls.put("serverName", it) }
                value("alpn")?.let { tls.put("alpn", JSONArray(it.split(','))) }
                stream.put("tlsSettings", tls)
            }
            "reality" -> stream.put(
                "realitySettings",
                JSONObject().put("fingerprint", value("fp") ?: "chrome")
                    .copy("sni", "serverName").copy("pbk", "publicKey")
                    .copy("sid", "shortId").copy("spx", "spiderX"),
            )
        }
        val server = JSONObject().put("address", profile.host).put("port", profile.port)
            .put("users", JSONArray().put(user))
        return JSONObject()
            .put("protocol", if (profile.protocol == Protocol.VLESS) "vless" else "vmess")
            .put("settings", JSONObject().put("vnext", JSONArray().put(server)))
            .put("streamSettings", stream)
    }
}
