package com.kuweera.freeconnectvpn

import libXray.LibXray
import org.json.JSONObject

/** Loads the native engine and asks for its version. This does not start a connection. */
object XrayEngine {
    /** Blocking; call off the main thread. */
    fun status(): String = try {
        val request = JSONObject()
            .put("apiVersion", 3)
            .put("method", "xrayVersion")
            .put("payload", JSONObject())
        val response = JSONObject(LibXray.invoke(request.toString()))
        if (response.optBoolean("success")) {
            "Xray engine loaded: ${response.opt("data")}"
        } else {
            "Xray engine error: ${response.optString("error")}"
        }
    } catch (e: Throwable) {
        // Throwable: a missing native library raises an Error, not an Exception.
        "Xray engine failed to load (${e.javaClass.simpleName})"
    }
}
