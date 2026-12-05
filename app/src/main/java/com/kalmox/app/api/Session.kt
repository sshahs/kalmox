package com.kalmox.app.api

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Holds the active connection. */
object Session {
    var client by mutableStateOf<ProxmoxClient?>(null)
    var clusterName by mutableStateOf<String?>(null)
    var version by mutableStateOf<String?>(null)

    val api: ProxmoxClient get() = client ?: throw IllegalStateException("Not connected")

    fun disconnect() {
        client = null
        clusterName = null
        version = null
    }
}

/** UPID:node:pid:pstart:starttime:type:id:user: */
data class Upid(val raw: String) {
    private val parts = raw.split(':')
    val node: String get() = parts.getOrElse(1) { "" }
    val type: String get() = parts.getOrElse(5) { "" }
    val id: String get() = parts.getOrElse(6) { "" }
    val user: String get() = parts.getOrElse(7) { "" }
    val startTime: Long get() = parts.getOrElse(4) { "0" }.toLongOrNull(16) ?: 0L

    companion object {
        fun parse(s: String?): Upid? = if (s != null && s.startsWith("UPID:")) Upid(s) else null
    }
}
