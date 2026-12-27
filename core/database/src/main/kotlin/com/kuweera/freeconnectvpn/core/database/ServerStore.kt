package com.kuweera.freeconnectvpn.core.database

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.kuweera.freeconnectvpn.core.config.SavedServer
import com.kuweera.freeconnectvpn.core.config.ServerList
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

/** The server list as one AES-GCM encrypted file; the key stays in Android Keystore. */
class ServerStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "servers.bin"))

    /** Throws if saved data exists but cannot be read. Callers must not then save over it. */
    fun load(): ServerList {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".new").exists()) return ServerList()
        val bytes = file.readFully()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
        val json = JSONObject(String(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE), Charsets.UTF_8))
        val array = json.getJSONArray("servers")
        val servers = (0 until array.length()).map {
            val item = array.getJSONObject(it)
            SavedServer(item.getString("id"), item.getString("name"), item.getString("link"))
        }
        val selected = if (json.isNull("selected")) null else json.getString("selected")
        return ServerList(servers, selected)
    }

    fun save(list: ServerList) {
        val array = JSONArray()
        list.servers.forEach {
            array.put(JSONObject().put("id", it.id).put("name", it.name).put("link", it.link))
        }
        val json = JSONObject().put("servers", array).put("selected", list.selectedId)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "freeconnect.servers"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
