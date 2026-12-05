package com.kalmox.app.data

import kotlinx.serialization.Serializable

@Serializable
enum class AuthType { PASSWORD, TOKEN }

@Serializable
data class ServerProfile(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 8006,
    val authType: AuthType = AuthType.PASSWORD,
    val username: String = "root",
    val realm: String = "pam",
    val password: String = "",
    val tokenId: String = "",
    val tokenSecret: String = "",
    /** Extra cluster node addresses used as failover when [host] is unreachable. */
    val fallbackHosts: List<String> = emptyList(),
    /** SHA-256 fingerprints of certificates the user explicitly trusted. */
    val trustedFingerprints: Set<String> = emptySet(),
) {
    val userId: String get() = "$username@$realm"
    val allHosts: List<String> get() = (listOf(host) + fallbackHosts).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}
