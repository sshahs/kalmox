package com.kalmox.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.kalmox.app.api.ProxmoxClient
import com.kalmox.app.api.Session
import com.kalmox.app.api.sha256Fingerprint
import com.kalmox.app.data.ServerProfile
import com.kalmox.app.data.ServerStore
import com.kalmox.app.data.Settings
import com.kalmox.app.data.ThemeMode
import com.kalmox.app.ui.KalMoxRoot
import com.kalmox.app.ui.Routes
import com.kalmox.app.ui.theme.KalMoxTheme
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.net.InetAddress

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val server = MockWebServer()

    @Before
    fun setUp() {
        val cert = HeldCertificate.Builder().commonName("pve1").build()
        server.protocols = listOf(Protocol.HTTP_1_1)
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(), false)
        server.dispatcher = FakePve()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val p = ServerProfile("1", "Homelab", "127.0.0.1", server.port, username = "root", realm = "pam", password = "x",
            fallbackHosts = listOf("10.0.0.12"), trustedFingerprints = setOf(sha256Fingerprint(cert.certificate)))
        ServerStore.servers.clear()
        ServerStore.servers.add(p)
        ServerStore.servers.add(p.copy(id = "2", name = "Office PVE", host = "pve.office.example", authType = com.kalmox.app.data.AuthType.TOKEN, tokenId = "kalmox"))
        Settings.updateDynamic(false)
        Settings.updateRefresh(0)
        Settings.updateTheme(ThemeMode.DARK)
        val client = ProxmoxClient(p)
        runBlocking { client.login() }
        Session.client = client
        Session.clusterName = "homelab"
        Session.version = "8.3.2"
    }

    @After
    fun tearDown() = server.shutdown()

    private lateinit var nav: NavHostController

    private fun waitText(text: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shot(name: String, route: String? = null, wait: String? = null) {
        if (route != null) compose.runOnUiThread { nav.navigate(route) }
        wait?.let { waitText(it) }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun click(text: String) {
        compose.onAllNodesWithText(text).onFirst().performClick()
        compose.waitForIdle()
    }

    @Test
    fun powerActionFollowsTask() {
        compose.setContent {
            KalMoxTheme { Surface(Modifier.fillMaxSize()) { nav = rememberNavController(); KalMoxRoot(nav) } }
        }
        compose.runOnUiThread { nav.navigate("home") }
        waitText("Quorate")
        click("Guests")
        waitText("win11-desktop")
        compose.onAllNodesWithContentDescription("Actions")[2].performClick() // 102 win11-desktop (stopped)
        compose.waitForIdle()
        click("Start")
        waitText("Start 102: completed")
        compose.onRoot().captureRoboImage("screenshots/50_action_snackbar.png")
        val start = server.takeRequestsUntil { it.requestUrl!!.encodedPath.endsWith("/nodes/pve1/qemu/102/status/start") }
        org.junit.Assert.assertEquals("POST", start.method)
        org.junit.Assert.assertEquals("6750A1B2:csrf", start.getHeader("CSRFPreventionToken"))
    }

    private fun MockWebServer.takeRequestsUntil(pred: (okhttp3.mockwebserver.RecordedRequest) -> Boolean): okhttp3.mockwebserver.RecordedRequest {
        while (true) {
            val r = takeRequest(5, java.util.concurrent.TimeUnit.SECONDS) ?: error("request not found")
            if (pred(r)) return r
        }
    }

    @Test
    fun allScreens() {
        compose.setContent {
            KalMoxTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    nav = rememberNavController()
                    KalMoxRoot(nav)
                }
            }
        }
        shot("01_servers", wait = "Homelab")
        shot("02_server_edit", Routes.serverEdit("1"), "Display name")
        shot("03_dashboard", "home", "Quorate")
        click("Guests"); shot("04_guests", wait = "web-frontend")
        click("Nodes"); shot("05_nodes", wait = "pve2")
        click("Storage"); shot("06_storage", wait = "local-lvm")
        click("More"); shot("07_more", wait = "High availability")

        shot("10_guest_summary", Routes.guest("pve1", "qemu", 100), "Debian GNU/Linux")
        click("Config"); shot("11_guest_config", wait = "scsi0")
        click("Snapshots"); shot("12_guest_snapshots", wait = "before-upgrade")
        click("Backups"); shot("13_guest_backups", wait = "vma.zst")

        shot("20_node_summary", Routes.node("pve1"), "AMD Ryzen")
        click("Services"); shot("21_node_services", wait = "pveproxy")
        click("Network"); shot("22_node_network", wait = "vmbr0")
        click("Disks"); shot("23_node_disks", wait = "Samsung")
        click("Updates"); shot("24_node_updates", wait = "pve-manager")
        click("Logs"); shot("25_node_logs", wait = "pvedaemon")

        shot("30_storage_content", Routes.storage("pve1", "local"), "debian-12")
        shot("31_tasks", Routes.tasks(), "VM start")
        shot("32_task_log", Routes.task("pve1", "UPID:pve1:0001A2B3:0ABCDEF0:6750A1B2:qmstart:100:root@pam:"), "TASK OK")
        shot("33_ha", "ha", "frontend")
        shot("34_backup_jobs", "backupjobs", "Nightly")
        shot("35_replication", "replication", "101-0")
        shot("36_pools", "pools", "production")
        shot("37_access", "access", "alice@pve")
        shot("38_cluster_log", "clusterlog", "unable to read")
        shot("39_ceph", "ceph", "HEALTH_WARN")
        shot("40_firewall", Routes.firewall("/cluster", "Datacenter firewall"), "admin ssh")
        shot("41_create_vm", Routes.create("qemu"), "ISO image")
        shot("42_create_ct", Routes.create("lxc"), "Template")
        shot("43_settings", "settings", "Appearance")
        shot("44_console_token_notice", Routes.console("pve1", "qemu", 100))
    }
}
