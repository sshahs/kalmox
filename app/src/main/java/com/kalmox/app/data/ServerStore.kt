package com.kalmox.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Persists server profiles encrypted with a Keystore key. */
object ServerStore {
    private lateinit var prefs: SharedPreferences
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val servers: SnapshotStateList<ServerProfile> = mutableStateListOf()

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("servers", Context.MODE_PRIVATE)
        servers.clear()
        servers.addAll(load())
    }

    private fun load(): List<ServerProfile> {
        val enc = prefs.getString("data", null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(ServerProfile.serializer()), Crypto.decrypt(enc))
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        val s = json.encodeToString(ListSerializer(ServerProfile.serializer()), servers.toList())
        prefs.edit().putString("data", Crypto.encrypt(s)).apply()
    }

    fun get(id: String): ServerProfile? = servers.firstOrNull { it.id == id }

    fun save(p: ServerProfile) {
        val i = servers.indexOfFirst { it.id == p.id }
        if (i >= 0) servers[i] = p else servers.add(p)
        persist()
    }

    fun delete(id: String) {
        servers.removeAll { it.id == id }
        persist()
    }

    fun trust(id: String, fingerprint: String): ServerProfile? {
        val p = get(id) ?: return null
        val np = p.copy(trustedFingerprints = p.trustedFingerprints + fingerprint.uppercase())
        save(np)
        return np
    }
}
