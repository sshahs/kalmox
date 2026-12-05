package com.kalmox.app

import com.kalmox.app.api.ApiException
import com.kalmox.app.api.ProxmoxClient
import com.kalmox.app.api.TfaRequiredException
import com.kalmox.app.api.Upid
import com.kalmox.app.api.findUntrusted
import com.kalmox.app.api.asStr
import com.kalmox.app.api.objList
import com.kalmox.app.api.s
import com.kalmox.app.api.sha256Fingerprint
import com.kalmox.app.data.AuthType
import com.kalmox.app.data.ServerProfile
import com.kalmox.app.ui.components.parsePropString
import com.kalmox.app.ui.components.parseSize
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.CopyOnWriteArrayList

class ProxmoxClientTest {
    private lateinit var server: MockWebServer
    private lateinit var cert: HeldCertificate
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private var ticketCounter = 0
    private var expireNext = false
    private var tfaEnabled = false

    private fun form(r: RecordedRequest): Map<String, String> = r.body.clone().readUtf8().split('&').filter { it.contains('=') }
        .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }

    @Before
    fun setUp() {
        // Self-signed cert for a hostname that does not match 127.0.0.1, like a default Proxmox install.
        cert = HeldCertificate.Builder().commonName("pve.local").addSubjectAlternativeName("pve.local").build()
        server = MockWebServer()
        server.protocols = listOf(okhttp3.Protocol.HTTP_1_1)
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(), false)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests.add(request)
                val path = request.requestUrl!!.encodedPath
                return when {
                    path == "/api2/json/access/ticket" -> {
                        val f = form(request)
                        if (f["password"] == "wrong") return MockResponse().setResponseCode(401).setStatus("HTTP/1.1 401 authentication failure")
                        if (tfaEnabled && f["tfa-challenge"] == null && f["password"]?.startsWith("PVE:") != true) {
                            val challenge = URLEncoder.encode("""{"totp":true,"recovery":"available","webauthn":null}""", "UTF-8")
                            return json("""{"data":{"username":"root@pam","ticket":"PVE:root@pam:!tfa!$challenge:ABC","CSRFPreventionToken":"csrf0","NeedTFA":1}}""")
                        }
                        if (f["tfa-challenge"] != null && f["password"] != "totp:123456") return MockResponse().setResponseCode(401)
                        ticketCounter++
                        json("""{"data":{"username":"root@pam","ticket":"PVE:root@pam:T$ticketCounter::sig","CSRFPreventionToken":"csrf$ticketCounter"}}""")
                    }
                    path == "/api2/json/version" -> json("""{"data":{"version":"8.3.0","release":"8.3"}}""")
                    path == "/api2/json/cluster/resources" -> {
                        if (expireNext) { expireNext = false; return MockResponse().setResponseCode(401).setStatus("HTTP/1.1 401 No ticket") }
                        json("""{"data":[{"type":"qemu","vmid":100,"name":"web","node":"pve1","status":"running","cpu":0.12,"maxmem":"4294967296","template":0}]}""")
                    }
                    path.endsWith("/status/start") -> json("""{"data":"UPID:pve1:0000ABCD:00112233:6750A1B2:qmstart:100:root@pam:"}""")
                    path == "/api2/json/nodes/pve1/qemu" -> MockResponse().setResponseCode(400)
                        .setStatus("HTTP/1.1 400 Parameter verification failed.")
                        .setBody("""{"data":null,"errors":{"vmid":"VM 100 already exists"}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    private fun json(s: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(s)

    @After
    fun tearDown() = server.shutdown()

    private fun profile(
        trusted: Set<String> = emptySet(),
        host: String = "127.0.0.1",
        fallback: List<String> = emptyList(),
        auth: AuthType = AuthType.PASSWORD,
        password: String = "secret",
    ) = ServerProfile(
        id = "t", name = "test", host = host, port = server.port, authType = auth, username = "root", realm = "pam",
        password = password, tokenId = "kalmox", tokenSecret = "0000-1111", fallbackHosts = fallback, trustedFingerprints = trusted,
    )

    private val fp get() = sha256Fingerprint(cert.certificate)

    @Test
    fun untrustedCertificateIsReportedWithFingerprint() = runBlocking {
        try {
            ProxmoxClient(profile()).login()
            fail("expected certificate error")
        } catch (e: Exception) {
            val u = e.findUntrusted()
            assertNotNull("UntrustedCertificateException in cause chain: $e", u)
            assertEquals(fp, u!!.fingerprint)
            assertTrue(u.subject.contains("pve.local"))
        }
    }

    @Test
    fun pinnedCertificateLoginAndAuthenticatedCalls() = runBlocking {
        val c = ProxmoxClient(profile(trusted = setOf(fp.lowercase())))
        c.login()
        assertEquals("PVE:root@pam:T1::sig", c.ticket)
        val login = requests.first { it.requestUrl!!.encodedPath.endsWith("/access/ticket") }
        assertEquals("root@pam", form(login)["username"])
        assertEquals("secret", form(login)["password"])

        val res = c.get("/cluster/resources").objList
        assertEquals("web", res.first().s("name"))
        val get = requests.last()
        assertEquals("PVEAuthCookie=PVE:root@pam:T1::sig", get.getHeader("Cookie"))
        assertEquals(null, get.getHeader("CSRFPreventionToken"))

        val upid = Upid.parse(c.post("/nodes/pve1/qemu/100/status/start").asStr)
        assertNotNull(upid)
        assertEquals("pve1", upid!!.node)
        assertEquals("qmstart", upid.type)
        assertEquals("100", upid.id)
        assertEquals("csrf1", requests.last().getHeader("CSRFPreventionToken"))
    }

    @Test
    fun apiErrorsIncludeFieldMessages() = runBlocking {
        val c = ProxmoxClient(profile(trusted = setOf(fp)))
        c.login()
        try {
            c.post("/nodes/pve1/qemu", mapOf("vmid" to 100))
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(400, e.code)
            assertTrue(e.message.contains("Parameter verification failed"))
            assertTrue(e.message.contains("vmid: VM 100 already exists"))
        }
    }

    @Test
    fun wrongPasswordFails() = runBlocking {
        try {
            ProxmoxClient(profile(trusted = setOf(fp), password = "wrong")).login()
            fail("expected failure")
        } catch (e: ApiException) {
            assertEquals(401, e.code)
        }
    }

    @Test
    fun twoFactorFlow() = runBlocking {
        tfaEnabled = true
        val c = ProxmoxClient(profile(trusted = setOf(fp)))
        try {
            c.login()
            fail("expected TFA")
        } catch (e: TfaRequiredException) {
            assertEquals(listOf("totp", "recovery"), e.types)
            c.completeTfa(e.challengeTicket, "totp", "123456")
            val last = form(requests.last())
            assertEquals("totp:123456", last["password"])
            assertTrue(last["tfa-challenge"]!!.contains("!tfa!"))
            assertEquals("PVE:root@pam:T1::sig", c.ticket)
        }
    }

    @Test
    fun expiredTicketIsRenewedTransparently() = runBlocking {
        val c = ProxmoxClient(profile(trusted = setOf(fp)))
        c.login()
        expireNext = true
        val res = c.get("/cluster/resources").objList
        assertEquals(1, res.size)
        assertEquals("PVE:root@pam:T2::sig", c.ticket)
        // Renewal uses the old ticket as password.
        val renew = requests.filter { it.requestUrl!!.encodedPath.endsWith("/access/ticket") }.last()
        assertEquals("PVE:root@pam:T1::sig", form(renew)["password"])
    }

    @Test
    fun apiTokenHeader() = runBlocking {
        val c = ProxmoxClient(profile(trusted = setOf(fp), auth = AuthType.TOKEN))
        c.login()
        assertEquals("PVEAPIToken=root@pam!kalmox=0000-1111", requests.last().getHeader("Authorization"))
    }

    @Test
    fun failsOverToNextClusterNode() = runBlocking {
        // 127.0.0.3 is loopback but nothing listens there on this port -> connection refused.
        val c = ProxmoxClient(profile(trusted = setOf(fp), host = "127.0.0.3", fallback = listOf("127.0.0.1")))
        c.login()
        assertEquals("127.0.0.1", c.currentHost)
        c.get("/version")
        assertEquals("127.0.0.1", c.currentHost)
    }

    @Test
    fun helpers() {
        val p = parsePropString("local-lvm:vm-100-disk-0,size=32G,ssd=1")
        assertEquals("local-lvm:vm-100-disk-0", p["_"])
        assertEquals("32G", p["size"])
        assertEquals(32L shl 30, parseSize("32G"))
        assertEquals(512L shl 20, parseSize("512M"))
    }
}
