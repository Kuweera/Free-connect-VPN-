package com.kuweera.freeconnectvpn.core.database

import com.kuweera.freeconnectvpn.core.config.SavedServer
import com.kuweera.freeconnectvpn.core.config.ServerList
import com.kuweera.freeconnectvpn.core.config.Subscription
import org.json.JSONArray
import org.json.JSONObject

// Files written by 0.2.0 have no subscription fields, so those are optional.
internal fun ServerList.toJson(): JSONObject {
    val serverArray = JSONArray()
    servers.forEach {
        serverArray.put(
            JSONObject().put("id", it.id).put("name", it.name).put("link", it.link)
                .put("subscription", it.subscriptionId),
        )
    }
    val subscriptionArray = JSONArray()
    subscriptions.forEach {
        subscriptionArray.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url))
    }
    return JSONObject().put("servers", serverArray).put("selected", selectedId)
        .put("subscriptions", subscriptionArray)
}

internal fun serverListFromJson(json: JSONObject): ServerList {
    fun JSONObject.optional(key: String) = if (isNull(key)) null else getString(key)
    fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    val servers = json.getJSONArray("servers").objects().map {
        SavedServer(it.getString("id"), it.getString("name"), it.getString("link"), it.optional("subscription"))
    }
    val subscriptions = json.optJSONArray("subscriptions")?.objects().orEmpty().map {
        Subscription(it.getString("id"), it.getString("name"), it.getString("url"))
    }
    return ServerList(servers, json.optional("selected"), subscriptions)
}
