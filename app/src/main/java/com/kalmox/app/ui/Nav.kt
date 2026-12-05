package com.kalmox.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kalmox.app.api.Session
import com.kalmox.app.ui.components.Actions
import com.kalmox.app.ui.components.LocalActions
import com.kalmox.app.ui.screens.AccessScreen
import com.kalmox.app.ui.screens.BackupJobsScreen
import com.kalmox.app.ui.screens.CephScreen
import com.kalmox.app.ui.screens.ClusterLogScreen
import com.kalmox.app.ui.screens.ConsoleScreen
import com.kalmox.app.ui.screens.CreateGuestScreen
import com.kalmox.app.ui.screens.FirewallScreen
import com.kalmox.app.ui.screens.GuestDetailScreen
import com.kalmox.app.ui.screens.HaScreen
import com.kalmox.app.ui.screens.HomeScreen
import com.kalmox.app.ui.screens.NodeDetailScreen
import com.kalmox.app.ui.screens.PoolsScreen
import com.kalmox.app.ui.screens.ReplicationScreen
import com.kalmox.app.ui.screens.ServerEditScreen
import com.kalmox.app.ui.screens.ServersScreen
import com.kalmox.app.ui.screens.SettingsScreen
import com.kalmox.app.ui.screens.StorageContentScreen
import com.kalmox.app.ui.screens.TaskLogScreen
import com.kalmox.app.ui.screens.TasksScreen

object Routes {
    fun enc(s: String): String = Uri.encode(s)
    fun serverEdit(id: String? = null) = "server_edit?id=${enc(id ?: "")}"
    fun guest(node: String, type: String, vmid: Any) = "guest/${enc(node)}/$type/$vmid"
    fun node(node: String) = "node/${enc(node)}"
    fun storage(node: String, storage: String) = "storage/${enc(node)}/${enc(storage)}"
    fun tasks(node: String? = null, vmid: Any? = null) = "tasks?node=${enc(node ?: "")}&vmid=${vmid ?: ""}"
    fun task(node: String, upid: String) = "task/${enc(node)}/${enc(upid)}"
    fun console(node: String, type: String, vmid: Any? = null) = "console?node=${enc(node)}&type=$type&vmid=${vmid ?: ""}"
    fun create(type: String, node: String? = null) = "create/$type?node=${enc(node ?: "")}"
    fun firewall(path: String, title: String) = "firewall?path=${enc(path)}&title=${enc(title)}"
}

val LocalNav = staticCompositionLocalOf<NavHostController> { error("no nav") }

private fun NavBackStackEntry.arg(name: String): String = arguments?.getString(name).orEmpty()

@Composable
fun KalMoxRoot(nav: NavHostController = rememberNavController()) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val actions = remember { Actions(snackbar, scope) { node, upid -> nav.navigate(Routes.task(node, upid)) } }

    // Return to server list if the session is lost (e.g. process death).
    LaunchedEffect(Session.client) {
        if (Session.client == null) {
            val current = nav.currentDestination?.route
            if (current != null && current != "servers" && !current.startsWith("server_edit") && current != "settings") {
                nav.navigate("servers") { popUpTo(0) }
            }
        }
    }

    CompositionLocalProvider(LocalActions provides actions, LocalNav provides nav) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            contentWindowInsets = WindowInsets(0),
        ) { _ ->
            NavHost(nav, startDestination = "servers", modifier = Modifier.fillMaxSize()) {
                composable("servers") { ServersScreen() }
                composable(
                    "server_edit?id={id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" })
                ) { ServerEditScreen(it.arg("id").ifEmpty { null }) }
                composable("settings") { SettingsScreen() }
                composable("home") { Guarded { HomeScreen() } }
                composable("guest/{node}/{type}/{vmid}") {
                    Guarded { GuestDetailScreen(it.arg("node"), it.arg("type"), it.arg("vmid").toInt()) }
                }
                composable("node/{node}") { Guarded { NodeDetailScreen(it.arg("node")) } }
                composable("storage/{node}/{storage}") { Guarded { StorageContentScreen(it.arg("node"), it.arg("storage")) } }
                composable(
                    "tasks?node={node}&vmid={vmid}",
                    arguments = listOf(
                        navArgument("node") { type = NavType.StringType; defaultValue = "" },
                        navArgument("vmid") { type = NavType.StringType; defaultValue = "" },
                    )
                ) { Guarded { TasksScreen(it.arg("node").ifEmpty { null }, it.arg("vmid").toIntOrNull()) } }
                composable("task/{node}/{upid}") { Guarded { TaskLogScreen(it.arg("node"), it.arg("upid")) } }
                composable(
                    "console?node={node}&type={type}&vmid={vmid}",
                    arguments = listOf(
                        navArgument("node") { type = NavType.StringType; defaultValue = "" },
                        navArgument("type") { type = NavType.StringType; defaultValue = "shell" },
                        navArgument("vmid") { type = NavType.StringType; defaultValue = "" },
                    )
                ) { Guarded { ConsoleScreen(it.arg("node"), it.arg("type"), it.arg("vmid").toIntOrNull()) } }
                composable(
                    "create/{type}?node={node}",
                    arguments = listOf(navArgument("node") { type = NavType.StringType; defaultValue = "" })
                ) { Guarded { CreateGuestScreen(it.arg("type"), it.arg("node").ifEmpty { null }) } }
                composable("ha") { Guarded { HaScreen() } }
                composable("backupjobs") { Guarded { BackupJobsScreen() } }
                composable("replication") { Guarded { ReplicationScreen() } }
                composable("pools") { Guarded { PoolsScreen() } }
                composable("access") { Guarded { AccessScreen() } }
                composable("clusterlog") { Guarded { ClusterLogScreen() } }
                composable("ceph") { Guarded { CephScreen() } }
                composable(
                    "firewall?path={path}&title={title}",
                    arguments = listOf(
                        navArgument("path") { type = NavType.StringType; defaultValue = "/cluster" },
                        navArgument("title") { type = NavType.StringType; defaultValue = "Firewall" },
                    )
                ) { Guarded { FirewallScreen(it.arg("path"), it.arg("title")) } }
            }
        }
    }
}

@Composable
private fun Guarded(content: @Composable () -> Unit) {
    if (Session.client != null) content()
}
