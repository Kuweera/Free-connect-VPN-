package com.kuweera.freeconnectvpn.core.config

import java.net.URLDecoder
import java.util.Base64
import org.json.JSONObject

enum class Protocol(val label: String) { VLESS("VLESS"), VMESS("VMess") }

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
    private val TRANSPORTS = setOf("tcp", "raw", "ws", "grpc", "httpupgrade", "xhttp", "kcp")
    private val UUID = Regex("[0-9a-fA-F]{8}-?([0-9a-fA-F]{4}-?){3}[0-9a-fA-F]{12}")

    private class Invalid(message: String) : Exception(message)

    fun parse(input: String): ParseResult {
        val link = input.trim()
        return try {
            check(link.length <= MAX_LENGTH, "Link is too long")
            ParseResult.Success(
                when {
                    link.startsWith("vless://", ignoreCase = true) -> vless(link)
                    link.startsWith("vmess://", ignoreCase = true) -> vmess(link)
                    else -> throw Invalid("Only vless:// and vmess:// links are supported")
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

    private fun vless(link: String): ServerProfile {
        val body = link.substring("vless://".length)
        val fragment = body.substringAfter('#', "")
        val noFragment = body.substringBefore('#')
        val authority = noFragment.substringBefore('?').removeSuffix("/")
        val params = noFragment.substringAfter('?', "").split('&')
            .filter { '=' in it }
            .associate { it.substringBefore('=') to decode(it.substringAfter('=')) }

        check('@' in authority, "Missing user ID")
        val id = decode(authority.substringBeforeLast('@'))
        checkId(id)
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

        val security = params["security"]?.ifEmpty { null } ?: "none"
        check(security in setOf("none", "tls", "reality"), "Unsupported security type")
        if (security == "reality") check(!params["pbk"].isNullOrEmpty(), "REALITY link has no public key")
        val warnings = buildList {
            if (security == "none") add("No TLS: traffic to this server may be readable")
            if (params["allowInsecure"] in setOf("1", "true")) add("Asks to skip certificate checks")
        }
        return build(
            Protocol.VLESS, decode(fragment), host, portText,
            params["type"]?.ifEmpty { null } ?: "tcp", security, warnings, link,
        )
    }

    private fun vmess(link: String): ServerProfile {
        val encoded = link.substring("vmess://".length).trim()
            .replace('-', '+').replace('_', '/').trimEnd('=')
        val padded = encoded + "=".repeat((4 - encoded.length % 4) % 4)
        val json = JSONObject(String(Base64.getDecoder().decode(padded), Charsets.UTF_8))
        fun text(key: String) = if (json.isNull(key)) "" else json.opt(key).toString()

        checkId(text("id"))
        val tls = text("tls")
        check(tls in setOf("", "none", "tls"), "Unsupported security type")
        val security = if (tls == "tls") "tls" else "none"
        val warnings = buildList {
            if (security == "none") add("No TLS on the transport")
            if (text("aid") !in setOf("", "0")) add("Uses legacy alterId, which current Xray may not accept")
        }
        return build(
            Protocol.VMESS, text("ps"), text("add"), text("port"),
            text("net").ifEmpty { "tcp" }, security, warnings, link,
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
