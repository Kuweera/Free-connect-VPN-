package com.kuweera.freeconnectvpn.core.config

import org.json.JSONArray
import org.json.JSONObject

/** [notes] say what differs from the saved profile; [udp] what is known about UDP. */
data class BuiltConfig(val json: String, val notes: List<String>, val udp: String) {
    override fun toString() = "BuiltConfig" // the JSON holds credentials
}

/**
 * Builds the config handed to Xray. Anything that would change where traffic goes, and
 * cannot be carried over, is refused with [IllegalArgumentException].
 * Schema notes: docs/XRAY.md.
 */
object XrayConfig {
    const val TUN_TAG = "tun-in"
    private const val DNS_TAG = "fc-dns"
    const val CHECK_HOST = "cp.cloudflare.com"
    private val PROXIES = setOf("vless", "vmess", "trojan")
    private val OUTBOUNDS = PROXIES + setOf("freedom", "blackhole", "dns")
    private val HEX_SHA256 = Regex("[0-9a-fA-F]{64}")

    fun build(link: String, tunFd: Int): BuiltConfig {
        val parsed = ShareLinkParser.parse(link)
        require(parsed is ParseResult.Success) { "Saved server could not be read" }
        val profile = parsed.profile
        val text = profile.link
        val notes = mutableListOf<String>()
        val inbound = JSONObject().put("tag", TUN_TAG).put("protocol", "tun")
            .put("settings", JSONObject().put("name", "tun0").put("mtu", 1500))
        val config = JSONObject()
            .put("env", JSONObject().put("xray.tun.fd", tunFd.toString()))
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("inbounds", JSONArray().put(inbound))

        val proxy: JSONObject
        if (text.startsWith("{")) {
            proxy = applyJson(JSONObject(text), config, inbound, notes)
        } else {
            proxy = if (profile.protocol == Protocol.VMESS && '@' !in text.substringBefore('#')) {
                fromLegacyVmess(profile)
            } else {
                fromUri(profile)
            }.put("tag", "proxy")
            config.put("outbounds", JSONArray().put(proxy))
        }
        validate(proxy)
        return BuiltConfig(config.toString(), notes, udpNote(proxy, profile.transport))
    }

    private fun udpNote(proxy: JSONObject, transport: String): String {
        val settings = proxy.getJSONObject("settings")
        val server = settings.optJSONArray("vnext")?.getJSONObject(0) ?: settings
        val flow = (server.optJSONArray("users")?.getJSONObject(0) ?: server).optString("flow")
        val protocol = proxy.getString("protocol")
        val quic = if (flow == "xtls-rprx-vision") " This flow blocks UDP 443 (QUIC)." else ""
        return "UDP: $protocol carries it over $transport; not verified, and the server must allow it.$quic"
    }

    /** Checks shared by links and JSON. */
    private fun validate(outbound: JSONObject) {
        val stream = outbound.optJSONObject("streamSettings") ?: return
        val tls = stream.optJSONObject("tlsSettings")
        if (tls != null) {
            require(!tls.optBoolean("allowInsecure")) {
                "allowInsecure is not allowed. Use pinnedPeerCertSha256 instead"
            }
            val pins = tls.optString("pinnedPeerCertSha256")
            require(pins.isEmpty() || pins.split(',').all { HEX_SHA256.matches(it) }) {
                "A certificate pin must be 64 hex characters; separate several with commas"
            }
        }
        listOf("wsSettings", "httpupgradeSettings", "xhttpSettings").forEach { key ->
            val headers = stream.optJSONObject(key)?.optJSONObject("headers") ?: return@forEach
            headers.keys().forEach {
                require(headers.get(it) is String) { "HTTP header values must be text" }
            }
        }
        val sockopt = stream.optJSONObject("sockopt")
        require(sockopt?.optString("dialerProxy").isNullOrEmpty() && !outbound.has("proxySettings")) {
            "Chained proxies are not supported yet"
        }
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    private fun JSONObject.strings(key: String): List<String> = when (val value = opt(key)) {
        is JSONArray -> (0 until value.length()).map { value.getString(it) }
        is String -> value.split(',')
        else -> emptyList()
    }

    private fun usesGeoData(values: List<String>) =
        values.any { it.startsWith("geosite:") || it.startsWith("geoip:") || it.startsWith("ext:") }

    /** Copies outbounds, DNS and routing from an imported config. Returns the proxy outbound. */
    private fun applyJson(
        source: JSONObject,
        config: JSONObject,
        inbound: JSONObject,
        notes: MutableList<String>,
    ): JSONObject {
        val outbounds = source.getJSONArray("outbounds").objects()
        val proxy = outbounds.first()
        require(proxy.optString("protocol") in PROXIES) {
            "The first outbound must be the proxy server"
        }
        outbounds.forEach {
            require(it.optString("protocol") in OUTBOUNDS) {
                "Outbound '${it.optString("protocol")}' is not supported"
            }
            validate(it)
            if (it.optString("protocol") == "freedom") notes += "Config has a direct route outside the VPN"
        }
        if (proxy.optString("tag").isEmpty()) proxy.put("tag", "proxy")
        val out = JSONArray()
        outbounds.forEach { out.put(it) }

        val unused = source.keys().asSequence()
            .filter { it !in setOf("outbounds", "dns", "routing", "remarks") }.toList().sorted()
        if (unused.isNotEmpty()) notes += "Not used: ${unused.joinToString()}"

        val dns = source.optJSONObject("dns")
        if (dns != null) {
            checkDns(dns, notes)
            config.put("dns", dns)
        }

        val routing = source.optJSONObject("routing")
        val rules = routing?.optJSONArray("rules")?.objects().orEmpty()
        require((routing?.optJSONArray("balancers")?.length() ?: 0) == 0) { "Balancers are not supported yet" }
        val inboundTags = source.optJSONArray("inbounds")?.objects().orEmpty()
            .map { it.optString("tag") }.filter { it.isNotEmpty() }.toSet()
        val dnsTag = dns?.optString("tag").orEmpty()
        rules.forEach { rule ->
            require(!usesGeoData(rule.strings("domain") + rule.strings("domains") + rule.strings("ip"))) {
                "geosite/geoip routing rules need data files that are not included yet"
            }
            require(!rule.has("process") && !rule.has("balancerTag")) {
                "Per-app and balancer rules are not supported yet"
            }
            val tags = rule.strings("inboundTag")
            if (tags.isNotEmpty()) {
                require(tags.all { it in inboundTags || it == dnsTag || it == TUN_TAG }) {
                    "A routing rule names an unknown inbound"
                }
                // The app's tunnel stands in for the config's own inbounds.
                val mapped = tags.map { if (it in inboundTags) TUN_TAG else it }.distinct()
                if (mapped != tags) notes += "Rules for the config's inbounds apply to the tunnel"
                rule.put("inboundTag", JSONArray(mapped))
            }
        }

        val all = mutableListOf<JSONObject>()
        if (rules.isNotEmpty()) {
            // Without this a direct rule could make the health check pass without the server.
            all += rule(proxy.getString("tag")).put("domain", JSONArray().put("full:$CHECK_HOST"))
            inbound.put(
                "sniffing",
                JSONObject().put("enabled", true).put("routeOnly", true)
                    .put("destOverride", JSONArray(listOf("http", "tls", "quic"))),
            )
            notes += "Connection test host is always sent through the server"
        }
        if (dns != null && rules.none { it.optString("port") == "53" }) {
            out.put(JSONObject().put("tag", DNS_TAG).put("protocol", "dns"))
            all += rule(DNS_TAG).put("port", "53")
        }
        all += rules
        config.put("outbounds", out)
        if (routing != null || all.isNotEmpty()) {
            val result = JSONObject()
            routing?.keys()?.forEach { result.put(it, routing.get(it)) }
            result.put("rules", JSONArray().apply { all.forEach { put(it) } })
            config.put("routing", result)
        }
        return proxy
    }

    private fun rule(outboundTag: String) = JSONObject().put("type", "field")
        .put("inboundTag", JSONArray().put(TUN_TAG)).put("outboundTag", outboundTag)

    private fun checkDns(dns: JSONObject, notes: MutableList<String>) {
        val servers = dns.optJSONArray("servers") ?: JSONArray()
        (0 until servers.length()).forEach { index ->
            val item = servers.get(index)
            val server = item as? JSONObject
            val address = server?.optString("address") ?: item.toString()
            require(address != "localhost") { "DNS 'localhost' would leak lookups outside the VPN" }
            require(address != "fakedns") { "FakeDNS is not supported yet" }
            if (address.contains("+local")) notes += "A DNS server is reached outside the VPN"
            if (server != null) {
                require(!usesGeoData(server.strings("domains") + server.strings("expectIPs") + server.strings("expectedIPs"))) {
                    "geosite/geoip DNS rules need data files that are not included yet"
                }
            }
        }
    }

    private fun fromUri(profile: ServerProfile): JSONObject {
        val params = ShareLinkParser.queryParams(profile.link)
        listOf("fm", "ech", "pqv").forEach {
            require(params[it].isNullOrEmpty()) { "Link option '$it' is not supported yet" }
        }
        refuseInsecure(params["allowInsecure"], params["insecure"])
        val secret = ShareLinkParser.uriUserId(profile.link)
        val user = JSONObject()
        when (profile.protocol) {
            Protocol.VLESS -> {
                user.put("id", secret).put("encryption", params["encryption"].orEmpty().ifEmpty { "none" })
                params["flow"]?.takeIf { it.isNotEmpty() }?.let { user.put("flow", it) }
            }
            Protocol.VMESS ->
                user.put("id", secret).put("security", params["encryption"].orEmpty().ifEmpty { "auto" })
            Protocol.TROJAN -> {
                require(params["flow"].isNullOrEmpty()) { "Trojan flow is not supported" }
                user.put("password", secret)
            }
        }
        return outbound(profile, user, params)
    }

    private fun refuseInsecure(vararg values: String?) =
        require(values.none { ShareLinkParser.asksInsecure(it) }) {
            "allowInsecure is not allowed. Use a certificate pin (pcs) instead"
        }

    private fun fromLegacyVmess(profile: ServerProfile): JSONObject {
        val json = ShareLinkParser.legacyVmessJson(profile.link)
        fun text(key: String) = if (json.isNull(key)) "" else json.opt(key).toString()
        refuseInsecure(text("allowInsecure"), text("insecure"))
        val user = JSONObject().put("id", text("id")).put("security", text("scy").ifEmpty { "auto" })
        val params = listOf("host", "path", "sni", "alpn", "fp", "pcs", "vcn")
            .associateWith { text(it) }.toMutableMap()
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
        if (profile.security != "tls") {
            require(value("pcs") == null && value("vcn") == null) { "Certificate pinning needs TLS" }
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
                    .copy("pcs", "pinnedPeerCertSha256").copy("vcn", "verifyPeerCertByName")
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
        val settings = if (profile.protocol == Protocol.TROJAN) {
            server.put("password", user.getString("password"))
            JSONObject().put("servers", JSONArray().put(server))
        } else {
            server.put("users", JSONArray().put(user))
            JSONObject().put("vnext", JSONArray().put(server))
        }
        return JSONObject()
            .put("protocol", profile.protocol.name.lowercase())
            .put("settings", settings)
            .put("streamSettings", stream)
    }
}
