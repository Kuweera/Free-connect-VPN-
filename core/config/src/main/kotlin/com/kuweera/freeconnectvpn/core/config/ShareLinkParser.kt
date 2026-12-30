package com.kuweera.freeconnectvpn.core.config

import java.net.URLDecoder
import java.util.Base64
import org.json.JSONObject

enum class Protocol(val label: String) { VLESS("VLESS"), VMESS("VMess"), TROJAN("Trojan") }

/** A validated view of a share link. [link] is kept unchanged and is what gets stored. */
data class ServerProfile(
    val protocol: Protocol,
    val name: String,
    val host: String,
    val port: Int,
    val transport: String,
    val security: String,
    val warnings: List<String>,
    val link: String,
) {
    // Never print the link: it contains the credential.
    override fun toString() = "ServerProfile(${protocol.label}, $transport, $security)"
}

sealed interface ParseResult {
    data class Success(val profile: ServerProfile) : ParseResult
    data class Failure(val reason: String) : ParseResult
}

object ShareLinkParser {
    private const val MAX_LENGTH = 16_384
    private const val MAX_JSON_LENGTH = 200_000
    private val TRANSPORTS = setOf("tcp", "raw", "ws", "grpc", "httpupgrade", "xhttp", "kcp")
    private val UUID = Regex("[0-9a-fA-F]{8}-?([0-9a-fA-F]{4}-?){3}[0-9a-fA-F]{12}")

    private const val INSECURE_WARNING = "Relies on allowInsecure, which is not allowed"

    internal fun asksInsecure(value: String?) = value?.lowercase() in setOf("1", "true")

    private class Invalid(message: String) : Exception(message)

    fun parse(input: String): ParseResult {
        val link = input.trim()
        return try {
            val isJson = link.startsWith("{")
            check(link.length <= if (isJson) MAX_JSON_LENGTH else MAX_LENGTH, "Entry is too long")
            ParseResult.Success(
                when {
                    isJson -> xrayJson(link)
                    link.startsWith("vless://", ignoreCase = true) -> uri(link, Protocol.VLESS)
                    link.startsWith("vmess://", ignoreCase = true) ->
                        if ('@' in link.substringBefore('#')) uri(link, Protocol.VMESS) else vmess(link)
                    link.startsWith("trojan://", ignoreCase = true) -> uri(link, Protocol.TROJAN)
                    else -> throw Invalid("Only vless://, vmess:// and trojan:// links are supported")
                },
            )
        } catch (e: Invalid) {
            ParseResult.Failure(e.message!!)
        } catch (e: Exception) {
            // Library messages can echo the input, so they are not passed on.
            ParseResult.Failure("Link is damaged or incomplete")
        }
    }

    private fun check(ok: Boolean, message: String) {
        if (!ok) throw Invalid(message)
    }

    private fun uri(link: String, protocol: Protocol): ServerProfile {
        val body = link.substringAfter("://")
        val fragment = body.substringAfter('#', "")
        val noFragment = body.substringBefore('#')
        val authority = noFragment.substringBefore('?').removeSuffix("/")
        val params = queryParams(link)

        check('@' in authority, "Missing user ID")
        val id = decode(authority.substringBeforeLast('@'))
        if (protocol == Protocol.TROJAN) check(id.isNotEmpty(), "Password is missing") else checkId(id)
        val hostPort = authority.substringAfterLast('@')
        val host: String
        val portText: String
        if (hostPort.startsWith('[')) {
            check("]:" in hostPort, "Missing port")
            host = hostPort.substring(1, hostPort.indexOf(']'))
            portText = hostPort.substringAfter("]:")
        } else {
            check(hostPort.count { it == ':' } == 1, "Host or port is invalid")
            host = hostPort.substringBefore(':')
            portText = hostPort.substringAfter(':')
        }

        // Trojan links leave "security" out when they mean TLS.
        val security = params["security"]?.ifEmpty { null }
            ?: if (protocol == Protocol.TROJAN) "tls" else "none"
        check(security in setOf("none", "tls", "reality"), "Unsupported security type")
        if (protocol == Protocol.TROJAN) check(security != "none", "Trojan without TLS is not supported")
        if (security == "reality") check(!params["pbk"].isNullOrEmpty(), "REALITY link has no public key")
        val warnings = buildList {
            if (security == "none") add("No TLS: traffic to this server may be readable")
            if (asksInsecure(params["allowInsecure"]) || asksInsecure(params["insecure"])) add(INSECURE_WARNING)
        }
        return build(
            protocol, decode(fragment), host, portText,
            params["type"]?.ifEmpty { null } ?: "tcp", security, warnings, link,
        )
    }

    internal fun queryParams(link: String): Map<String, String> = link.substringBefore('#')
        .substringAfter('?', "").split('&')
        .filter { '=' in it }
        .associate { it.substringBefore('=') to decode(it.substringAfter('=')) }

    internal fun uriUserId(link: String): String =
        decode(link.substringAfter("://").substringBefore('#').substringBefore('?').substringBeforeLast('@'))

    internal fun legacyVmessJson(link: String): JSONObject {
        val encoded = link.substring("vmess://".length).trim()
            .replace('-', '+').replace('_', '/').trimEnd('=')
        val padded = encoded + "=".repeat((4 - encoded.length % 4) % 4)
        return JSONObject(String(Base64.getDecoder().decode(padded), Charsets.UTF_8))
    }

    private fun vmess(link: String): ServerProfile {
        val json = legacyVmessJson(link)
        fun text(key: String) = if (json.isNull(key)) "" else json.opt(key).toString()

        checkId(text("id"))
        val tls = text("tls")
        check(tls in setOf("", "none", "tls"), "Unsupported security type")
        val security = if (tls == "tls") "tls" else "none"
        val warnings = buildList {
            if (security == "none") add("No TLS on the transport")
            if (asksInsecure(text("allowInsecure")) || asksInsecure(text("insecure"))) add(INSECURE_WARNING)
            if (text("aid") !in setOf("", "0")) add("Uses legacy alterId, which current Xray may not accept")
        }
        return build(
            Protocol.VMESS, text("ps"), text("add"), text("port"),
            text("net").ifEmpty { "tcp" }, security, warnings, link,
        )
    }

    /** Reads only the first VLESS/VMess outbound. The JSON itself is stored unchanged. */
    private fun xrayJson(text: String): ServerProfile {
        val root = JSONObject(text)
        val outbounds = root.optJSONArray("outbounds")
        check(outbounds != null, "JSON has no outbounds")
        val outbound = (0 until outbounds!!.length())
            .mapNotNull { outbounds.optJSONObject(it) }
            .firstOrNull { it.optString("protocol") in setOf("vless", "vmess", "trojan") }
        check(outbound != null, "JSON has no VLESS, VMess or Trojan outbound")
        val protocol = Protocol.valueOf(outbound!!.optString("protocol").uppercase())

        val settings = outbound.getJSONObject("settings")
        val list = if (protocol == Protocol.TROJAN) "servers" else "vnext"
        val server = settings.optJSONArray(list)?.getJSONObject(0) ?: settings
        if (protocol == Protocol.TROJAN) {
            check(server.optString("password").isNotEmpty(), "Password is missing")
        } else {
            checkId((server.optJSONArray("users")?.getJSONObject(0) ?: server).optString("id"))
        }

        val stream = outbound.optJSONObject("streamSettings")
        val transport = when (val network = stream?.optString("network").orEmpty()) {
            "" -> "tcp"
            "websocket" -> "ws"
            "mkcp" -> "kcp"
            "splithttp" -> "xhttp"
            else -> network
        }
        val security = stream?.optString("security").orEmpty().ifEmpty { "none" }
        check(security in setOf("none", "tls", "reality"), "Unsupported security type")
        val warnings = buildList {
            if (security == "none") add("No TLS on the transport")
            if (stream?.optJSONObject("tlsSettings")?.optBoolean("allowInsecure") == true) add(INSECURE_WARNING)
        }
        return build(
            protocol, root.optString("remarks"), server.optString("address"), server.optString("port"),
            transport, security, warnings, text,
        )
    }

    private fun checkId(id: String) {
        check(
            UUID.matches(id) || id.toByteArray().size in 1..30,
            "User ID is missing or invalid",
        )
    }

    private fun build(
        protocol: Protocol, name: String, host: String, portText: String,
        transport: String, security: String, warnings: List<String>, link: String,
    ): ServerProfile {
        check(host.isNotEmpty() && host.none { it.isWhitespace() || it in "/?#@" }, "Server address is invalid")
        val port = portText.toIntOrNull()
        check(port != null && port in 1..65535, "Port is invalid")
        check(transport in TRANSPORTS, "Unsupported transport")
        return ServerProfile(
            protocol, name.trim().ifEmpty { "$host:$port" }, host, port!!,
            transport, security, warnings, link,
        )
    }

    // URLDecoder treats '+' as a space, which is wrong inside URIs.
    private fun decode(value: String) = URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
}
