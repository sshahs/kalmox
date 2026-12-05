package com.kalmox.app.api

import com.kalmox.app.data.AuthType
import com.kalmox.app.data.ServerProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

class ApiException(val code: Int, message: String, val errors: JsonObject? = null) : IOException(message) {
    override val message: String
        get() {
            val base = super.message ?: "HTTP $code"
            val errs = errors?.entries?.joinToString("\n") { "${it.key}: ${it.value.asStr}" }
            return if (errs.isNullOrBlank()) base else "$base\n$errs"
        }
}

class UntrustedCertificateException(
    val fingerprint: String,
    val subject: String,
    val issuer: String,
    val host: String,
    cause: Throwable?,
) : CertificateException("Untrusted certificate for $host", cause)

class TfaRequiredException(val challengeTicket: String, val types: List<String>) : IOException("Two-factor authentication required")

fun Throwable.findUntrusted(): UntrustedCertificateException? {
    var t: Throwable? = this
    while (t != null) {
        if (t is UntrustedCertificateException) return t
        t = t.cause
    }
    return null
}

fun sha256Fingerprint(cert: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }

private class PinningTrustManager(
    private val trusted: Set<String>,
    private val hostProvider: () -> String,
) : X509TrustManager {
    private val default: X509TrustManager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply { init(null as KeyStore?) }
        .trustManagers.filterIsInstance<X509TrustManager>().first()

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) =
        default.checkClientTrusted(chain, authType)

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        try {
            default.checkServerTrusted(chain, authType)
        } catch (e: CertificateException) {
            val leaf = chain.first()
            val fp = sha256Fingerprint(leaf)
            if (trusted.any { it.equals(fp, ignoreCase = true) }) return
            // Also accept when any certificate in the chain (e.g. the cluster CA) is trusted.
            if (chain.any { c -> trusted.any { it.equals(sha256Fingerprint(c), true) } }) return
            throw UntrustedCertificateException(
                fp, leaf.subjectX500Principal.name, leaf.issuerX500Principal.name, hostProvider(), e
            )
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = default.acceptedIssuers
}

/**
 * Thin client for the Proxmox VE REST API (api2/json).
 * Supports ticket (password + optional TFA) and API token authentication, certificate pinning for
 * self-signed setups, and failover across multiple cluster nodes.
 */
class ProxmoxClient(val profile: ServerProfile) {
    val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Volatile var currentHost: String = profile.allHosts.first()
        private set
    @Volatile var ticket: String? = null
        private set
    @Volatile var csrfToken: String? = null
        private set
    private var ticketTime = 0L
    private val authMutex = Mutex()

    private val trustManager = PinningTrustManager(profile.trustedFingerprints) { currentHost }

    val http: OkHttpClient = run {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf(trustManager), null)
        val defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
        OkHttpClient.Builder()
            .sslSocketFactory(ctx.socketFactory, trustManager)
            .hostnameVerifier { host, session ->
                if (defaultVerifier.verify(host, session)) return@hostnameVerifier true
                val cert = runCatching { session.peerCertificates.first() as X509Certificate }.getOrNull()
                    ?: return@hostnameVerifier false
                val fp = sha256Fingerprint(cert)
                profile.trustedFingerprints.any { it.equals(fp, true) }
            }
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    val isTokenAuth get() = profile.authType == AuthType.TOKEN
    val baseWebUrl get() = "https://${hostForUrl(currentHost)}:${profile.port}"

    private fun hostForUrl(h: String) = if (h.contains(':') && !h.startsWith("[")) "[$h]" else h

    private fun url(host: String, path: String, query: Map<String, Any?> = emptyMap()): HttpUrl {
        val b = HttpUrl.Builder().scheme("https").host(host.trim('[', ']')).port(profile.port)
            .addPathSegments("api2/json")
        path.trim('/').split('/').filter { it.isNotEmpty() }.forEach { b.addPathSegment(it) }
        query.forEach { (k, v) -> paramString(v)?.let { b.addQueryParameter(k, it) } }
        return b.build()
    }

    private fun paramString(v: Any?): String? = when (v) {
        null -> null
        is Boolean -> if (v) "1" else "0"
        else -> v.toString()
    }

    // ---------- Authentication ----------

    /** Logs in. Throws [TfaRequiredException] if a second factor is needed. */
    suspend fun login(): JsonObject = withContext(Dispatchers.IO) {
        if (isTokenAuth) {
            // Validate token by fetching version.
            return@withContext request("GET", "/version", emptyMap(), allowReauth = false).obj
        }
        val data = rawTicket(
            mapOf("username" to profile.userId, "password" to profile.password, "new-format" to 1)
        )
        if (data.containsKey("NeedTFA") || data.str("ticket").contains("!tfa!")) {
            throw TfaRequiredException(data.str("ticket"), tfaTypes(data.str("ticket")))
        }
        applyTicket(data)
        data
    }

    private fun tfaTypes(ticket: String): List<String> {
        val raw = ticket.substringAfter("!tfa!", "").substringBefore(":")
        val decoded = runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault("")
        val o = runCatching { json.parseToJsonElement(decoded).obj }.getOrNull() ?: return listOf("totp")
        val supported = listOf("totp", "yubico", "recovery")
        val types = supported.filter { k ->
            val v = o[k] ?: return@filter false
            val sv = v.asStr
            sv == "true" || sv == "available" || sv == "1"
        }
        return types.ifEmpty { listOf("totp") }
    }

    suspend fun completeTfa(challenge: String, type: String, code: String): JsonObject = withContext(Dispatchers.IO) {
        val data = rawTicket(
            mapOf(
                "username" to profile.userId,
                "password" to "$type:$code",
                "tfa-challenge" to challenge,
                "new-format" to 1,
            )
        )
        applyTicket(data)
        data
    }

    private fun applyTicket(data: JsonObject) {
        ticket = data.s("ticket")
        csrfToken = data.s("CSRFPreventionToken")
        ticketTime = System.currentTimeMillis()
    }

    private fun rawTicket(params: Map<String, Any?>): JsonObject {
        val form = FormBody.Builder()
        params.forEach { (k, v) -> paramString(v)?.let { form.add(k, it) } }
        return withFailover { host ->
            val req = Request.Builder().url(url(host, "/access/ticket")).post(form.build()).build()
            http.newCall(req).execute().use { parse(it) }.obj
        }
    }

    /** Renews the ticket using the current ticket as password (works with TFA accounts too). */
    private suspend fun renewTicket() {
        val t = ticket ?: return
        runCatching {
            val data = rawTicket(mapOf("username" to profile.userId, "password" to t))
            applyTicket(data)
        }.onFailure {
            if (profile.password.isNotEmpty()) login()
        }
    }

    // ---------- Requests ----------

    private inline fun <T> withFailover(block: (String) -> T): T {
        val hosts = listOf(currentHost) + profile.allHosts.filter { it != currentHost }
        var last: Exception? = null
        for (h in hosts) {
            try {
                val r = block(h)
                currentHost = h
                return r
            } catch (e: ApiException) {
                throw e
            } catch (e: IOException) {
                if (e.findUntrusted() != null) { currentHost = h; throw e }
                last = e
            }
        }
        throw last ?: IOException("No host reachable")
    }

    private fun parse(resp: Response): JsonElement {
        val body = resp.body?.string().orEmpty()
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull()
        if (!resp.isSuccessful) {
            val msg = resp.message.ifBlank {
                root?.obj?.s("message") ?: when (resp.code) {
                    400 -> "Parameter verification failed"
                    401 -> "Authentication failure"
                    403 -> "Permission denied"
                    404 -> "Not found"
                    else -> "HTTP ${resp.code}"
                }
            }
            throw ApiException(resp.code, msg, root?.obj?.get("errors") as? JsonObject)
        }
        return root?.obj?.get("data") ?: JsonNull
    }

    private fun authorize(b: Request.Builder, method: String) {
        if (isTokenAuth) {
            b.header("Authorization", "PVEAPIToken=${profile.userId}!${profile.tokenId}=${profile.tokenSecret}")
        } else {
            ticket?.let { b.header("Cookie", "PVEAuthCookie=$it") }
            if (method != "GET") csrfToken?.let { b.header("CSRFPreventionToken", it) }
        }
    }

    private suspend fun request(
        method: String,
        path: String,
        params: Map<String, Any?>,
        allowReauth: Boolean = true,
    ): JsonElement = withContext(Dispatchers.IO) {
        if (!isTokenAuth && ticket != null && System.currentTimeMillis() - ticketTime > 60 * 60 * 1000L) {
            authMutex.withLock {
                if (System.currentTimeMillis() - ticketTime > 60 * 60 * 1000L) renewTicket()
            }
        }
        try {
            execute(method, path, params)
        } catch (e: ApiException) {
            if (e.code == 401 && allowReauth && !isTokenAuth) {
                authMutex.withLock { renewTicket() }
                execute(method, path, params)
            } else throw e
        }
    }

    private fun execute(method: String, path: String, params: Map<String, Any?>): JsonElement = withFailover { host ->
        val b = Request.Builder()
        when (method) {
            "GET", "DELETE" -> {
                b.url(url(host, path, params))
                if (method == "DELETE") b.delete()
            }
            else -> {
                b.url(url(host, path))
                val form = FormBody.Builder()
                params.forEach { (k, v) -> paramString(v)?.let { form.add(k, it) } }
                b.method(method, form.build())
            }
        }
        authorize(b, method)
        http.newCall(b.build()).execute().use { parse(it) }
    }

    suspend fun get(path: String, params: Map<String, Any?> = emptyMap()) = request("GET", path, params)
    suspend fun post(path: String, params: Map<String, Any?> = emptyMap()) = request("POST", path, params)
    suspend fun put(path: String, params: Map<String, Any?> = emptyMap()) = request("PUT", path, params)
    suspend fun delete(path: String, params: Map<String, Any?> = emptyMap()) = request("DELETE", path, params)
}
