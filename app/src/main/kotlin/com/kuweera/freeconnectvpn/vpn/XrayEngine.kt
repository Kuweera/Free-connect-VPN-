package com.kuweera.freeconnectvpn.vpn

import android.net.VpnService
import libXray.DialerController
import libXray.LibXray
import org.json.JSONObject

/** The only file that talks to libXray. */
object XrayEngine {
    @Volatile private var service: VpnService? = null
    private var registered = false

    // Keeps Xray's own sockets outside the tunnel, which would otherwise loop.
    private val controller = object : DialerController {
        override fun protectFd(fd: Long): Boolean = service?.protect(fd.toInt()) ?: false
    }

    /** Blocking. Throws if Xray refuses the config. */
    @Synchronized
    fun start(vpn: VpnService, config: String) {
        service = vpn
        if (!registered) {
            LibXray.registerDialerController(controller)
            registered = true
        }
        LibXray.setDNS(controller, "1.1.1.1:53")
        call("runXray", JSONObject().put("xrayJson", config))
    }

    @Synchronized
    fun stop() {
        runCatching { call("stopXray") }
        runCatching { LibXray.resetDNS() }
        service = null
    }

    /** Blocking. Loads the native library without starting a connection. */
    fun status(): String = try {
        "Xray engine loaded: ${call("xrayVersion")}"
    } catch (e: Throwable) {
        // Throwable: a missing native library raises an Error, not an Exception.
        "Xray engine problem (${e.javaClass.simpleName})"
    }

    private fun call(method: String, payload: JSONObject = JSONObject()): String {
        val request = JSONObject().put("apiVersion", 3).put("method", method).put("payload", payload)
        val response = JSONObject(LibXray.invoke(request.toString()))
        check(response.optBoolean("success")) { response.optString("error") }
        return response.opt("data")?.toString().orEmpty()
    }
}
