package com.kalmox.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.Workspaces
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.kalmox.app.api.Session
import com.kalmox.app.api.b
import com.kalmox.app.api.d
import com.kalmox.app.api.l
import com.kalmox.app.api.objList
import com.kalmox.app.api.s
import com.kalmox.app.api.str
import com.kalmox.app.ui.LocalNav
import com.kalmox.app.ui.Routes
import com.kalmox.app.ui.components.Chip
import com.kalmox.app.ui.components.ConfirmDialog
import com.kalmox.app.ui.components.Divider
import com.kalmox.app.ui.components.EmptyBox
import com.kalmox.app.ui.components.KV
import com.kalmox.app.ui.components.ListRow
import com.kalmox.app.ui.components.LoadColumn
import com.kalmox.app.ui.components.LoadList
import com.kalmox.app.ui.components.LocalActions
import com.kalmox.app.ui.components.MiniBar
import com.kalmox.app.ui.components.SectionCard
import com.kalmox.app.ui.components.StatTile
import com.kalmox.app.ui.components.StatusDot
import com.kalmox.app.ui.components.UsageBar
import com.kalmox.app.ui.components.fmtBytes
import com.kalmox.app.ui.components.fmtPct
import com.kalmox.app.ui.components.fmtTime
import com.kalmox.app.ui.components.fmtUptime
import com.kalmox.app.ui.components.ratio
import com.kalmox.app.ui.components.rememberLoad
import com.kalmox.app.ui.components.statusColor
import com.kalmox.app.ui.theme.Danger
import com.kalmox.app.ui.theme.Running
import kotlinx.serialization.json.JsonObject

private enum class Tab(val label: String, val icon: ImageVector) {
    DASH("Dashboard", Icons.Default.Dashboard),
    GUESTS("Guests", Icons.Default.Computer),
    NODES("Nodes", Icons.Default.Dns),
    STORAGE("Storage", Icons.Default.Storage),
    MORE("More", Icons.Default.MoreHoriz),
}

@Composable
fun HomeScreen() {
    val nav = LocalNav.current
    var tab by rememberSaveable { mutableStateOf(Tab.DASH) }
    var confirmLogout by remember { mutableStateOf(false) }
    var createMenu by remember { mutableStateOf(false) }
    Screen(
        title = Session.clusterName?.let { "Cluster $it" } ?: Session.client?.profile?.name ?: "KalMox",
        subtitle = listOfNotNull(Session.client?.currentHost, Session.version?.let { "PVE $it" }).joinToString(" · "),
        back = false,
        actions = {
            IconButton(onClick = { nav.navigate(Routes.tasks()) }) { Icon(Icons.AutoMirrored.Filled.List, "Tasks") }
            IconButton(onClick = { confirmLogout = true }) { Icon(Icons.AutoMirrored.Filled.Logout, "Disconnect") }
        },
        fab = {
            if (tab == Tab.GUESTS) {
                Column(horizontalAlignment = Alignment.End) {
                    FloatingActionButton(onClick = { createMenu = true }) { Icon(Icons.Default.Add, "Create") }
                    DropdownMenu(createMenu, onDismissRequest = { createMenu = false }) {
                        DropdownMenuItem(text = { Text("Create VM") }, leadingIcon = { Icon(Icons.Default.Computer, null) },
                            onClick = { createMenu = false; nav.navigate(Routes.create("qemu")) })
                        DropdownMenuItem(text = { Text("Create container") }, leadingIcon = { Icon(Icons.Default.Inventory2, null) },
                            onClick = { createMenu = false; nav.navigate(Routes.create("lxc")) })
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(selected = tab == t, onClick = { tab = t }, icon = { Icon(t.icon, null) }, label = { Text(t.label) })
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            when (tab) {
                Tab.DASH -> DashboardTab()
                Tab.GUESTS -> GuestsTab()
                Tab.NODES -> NodesTab()
                Tab.STORAGE -> StorageTab()
                Tab.MORE -> MoreTab()
            }
        }
    }
    if (confirmLogout) ConfirmDialog("Disconnect", "Disconnect from this server?", "Disconnect", onDismiss = { confirmLogout = false }) {
        Session.disconnect()
        nav.navigate("servers") { popUpTo(0) }
    }
}

private class DashData(
    val resources: List<JsonObject>,
    val status: List<JsonObject>,
    val tasks: List<JsonObject>,
    val ha: List<JsonObject>,
)

@Composable
private fun DashboardTab() {
    val nav = LocalNav.current
    val h = rememberLoad("dash", autoRefresh = true) {
        val api = Session.api
        DashData(
            api.get("/cluster/resources").objList,
            runCatching { api.get("/cluster/status").objList }.getOrDefault(emptyList()),
            runCatching { api.get("/cluster/tasks").objList }.getOrDefault(emptyList()),
            runCatching { api.get("/cluster/ha/status/current").objList }.getOrDefault(emptyList()),
        )
    }
    LoadColumn(h) { d ->
        val nodes = d.resources.filter { it.s("type") == "node" }
        val guests = d.resources.filter { it.s("type") == "qemu" || it.s("type") == "lxc" }.filter { !it.b("template") }
        val storages = d.resources.filter { it.s("type") == "storage" }
        val cluster = d.status.firstOrNull { it.s("type") == "cluster" }
        val onlineNodes = nodes.filter { it.s("status") == "online" }

        SectionCard(if (cluster != null) "Cluster ${cluster.s("name")}" else "Server") {
            if (cluster != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (cluster.b("quorate")) "ok" else "error")
                    Spacer(Modifier.width(8.dp))
                    Text(if (cluster.b("quorate")) "Quorate" else "NOT quorate", color = if (cluster.b("quorate")) Running else Danger)
                }
                KV("Config version", cluster.s("version"))
            }
            KV("Nodes online", "${onlineNodes.size} / ${nodes.size}")
            Session.version?.let { KV("PVE version", it) }
            val haMaster = d.ha.firstOrNull { it.s("type") == "quorum" }
            if (haMaster != null) KV("HA", haMaster.s("status"))
        }

        Row(Modifier.padding(horizontal = 8.dp)) {
            val vms = guests.filter { it.s("type") == "qemu" }
            val cts = guests.filter { it.s("type") == "lxc" }
            StatTile("VMs", "${vms.count { it.s("status") == "running" }}/${vms.size}", "running", Modifier.weight(1f))
            StatTile("Containers", "${cts.count { it.s("status") == "running" }}/${cts.size}", "running", Modifier.weight(1f))
            StatTile("Nodes", "${onlineNodes.size}/${nodes.size}", "online", Modifier.weight(1f))
        }

        SectionCard("Resources") {
            val cpuUsed = onlineNodes.sumOf { (it.d("cpu") ?: 0.0) * (it.d("maxcpu") ?: 0.0) }
            val cpuTotal = onlineNodes.sumOf { it.d("maxcpu") ?: 0.0 }
            UsageBar("CPU", ratio(cpuUsed, cpuTotal), "${fmtPct(if (cpuTotal > 0) cpuUsed / cpuTotal else 0.0)} of ${cpuTotal.toInt()} CPUs")
            val memUsed = onlineNodes.sumOf { it.l("mem") ?: 0 }
            val memTotal = onlineNodes.sumOf { it.l("maxmem") ?: 0 }
            UsageBar("Memory", ratio(memUsed, memTotal), "${fmtBytes(memUsed)} / ${fmtBytes(memTotal)}")
            // Count shared storage once.
            val seen = HashSet<String>()
            var sUsed = 0L; var sTotal = 0L
            storages.filter { it.s("status") == "available" }.forEach {
                val key = if (it.b("shared")) it.str("storage") else it.str("id")
                if (seen.add(key)) { sUsed += it.l("disk") ?: 0; sTotal += it.l("maxdisk") ?: 0 }
            }
            UsageBar("Storage", ratio(sUsed, sTotal), "${fmtBytes(sUsed)} / ${fmtBytes(sTotal)}")
        }

        SectionCard("Nodes") {
            nodes.sortedBy { it.s("node") }.forEach { n ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(n.s("status"))
                    Spacer(Modifier.width(8.dp))
                    Text(n.str("node"), Modifier.weight(0.3f))
                    Column(Modifier.weight(0.7f)) {
                        MiniBar(ratio(n.d("cpu"), 1.0), Modifier.fillMaxWidth())
                        Spacer(Modifier.height(3.dp))
                        MiniBar(ratio(n.l("mem"), n.l("maxmem")), Modifier.fillMaxWidth())
                    }
                }
            }
        }

        val haRes = d.ha.filter { it.s("type") == "service" }
        if (haRes.isNotEmpty()) SectionCard("HA resources", action = { androidx.compose.material3.TextButton({ nav.navigate("ha") }) { Text("Manage") } }) {
            haRes.forEach { KV(it.str("sid"), "${it.str("state")} on ${it.str("node")}") }
        }

        SectionCard("Recent tasks", action = { androidx.compose.material3.TextButton({ nav.navigate(Routes.tasks()) }) { Text("All") } }) {
            if (d.tasks.isEmpty()) Text("No recent tasks", color = MaterialTheme.colorScheme.onSurfaceVariant)
            d.tasks.sortedByDescending { it.l("starttime") }.take(8).forEach { t -> TaskRow(t) }
        }
    }
}

@Composable
fun TaskRow(t: JsonObject) {
    val nav = LocalNav.current
    val status = t.s("status")
    val running = t.l("endtime") == null && status == null
    val ok = status == "OK"
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .let { m -> t.s("upid")?.let { u -> m.clickable { nav.navigate(Routes.task(t.str("node"), u)) } } ?: m },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(if (running) "paused" else if (ok) "ok" else if (status?.startsWith("WARNINGS") == true) "warn" else "error")
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(taskDescription(t), style = MaterialTheme.typography.bodyMedium)
            Text("${t.str("node")} · ${t.str("user")} · ${fmtTime(t.l("starttime"), "MM-dd HH:mm:ss")}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!running && !ok && status != null) Text(status, style = MaterialTheme.typography.labelSmall, color = statusColor("error"), maxLines = 1)
    }
}

private val taskNames = mapOf(
    "qmstart" to "VM start", "qmstop" to "VM stop", "qmshutdown" to "VM shutdown", "qmreboot" to "VM reboot",
    "qmsuspend" to "VM pause", "qmresume" to "VM resume", "qmreset" to "VM reset", "qmcreate" to "VM create",
    "qmclone" to "VM clone", "qmdestroy" to "VM destroy", "qmigrate" to "VM migrate", "qmsnapshot" to "VM snapshot",
    "qmrollback" to "VM rollback", "qmdelsnapshot" to "VM delete snapshot", "qmtemplate" to "VM to template",
    "qmmove" to "VM move disk", "qmrestore" to "VM restore", "qmconfig" to "VM configure", "resize" to "Resize disk",
    "vzstart" to "CT start", "vzstop" to "CT stop", "vzshutdown" to "CT shutdown", "vzreboot" to "CT reboot",
    "vzcreate" to "CT create", "vzdestroy" to "CT destroy", "vzmigrate" to "CT migrate", "vzsnapshot" to "CT snapshot",
    "vzrollback" to "CT rollback", "vzdelsnapshot" to "CT delete snapshot", "vzclone" to "CT clone",
    "vztemplate" to "CT to template", "vzrestore" to "CT restore", "vzdump" to "Backup", "vncproxy" to "Console",
    "vncshell" to "Shell", "termproxy" to "Console", "spiceproxy" to "SPICE", "aptupdate" to "Update package database",
    "startall" to "Start all guests", "stopall" to "Stop all guests", "migrateall" to "Migrate all",
    "imgdel" to "Delete image", "download" to "Download", "srvrestart" to "Restart service", "srvstart" to "Start service",
    "srvstop" to "Stop service", "srvreload" to "Reload service", "hamigrate" to "HA migrate", "hastart" to "HA start",
    "hastop" to "HA stop", "cephcreateosd" to "Ceph create OSD", "reboot" to "Reboot node", "shutdown" to "Shutdown node",
)

fun taskDescription(t: JsonObject): String = taskDescription(t.str("type"), t.str("id"))

fun taskDescription(type: String, id: String): String {
    val name = taskNames[type] ?: type
    return if (id.isNotEmpty()) "$name $id" else name
}

@Composable
private fun GuestsTab() {
    val nav = LocalNav.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var sort by rememberSaveable { mutableStateOf("ID") }
    val h = rememberLoad("guests", autoRefresh = true) {
        Session.api.get("/cluster/resources", mapOf("type" to "vm")).objList
    }
    Column {
        OutlinedTextField(
            query, { query = it },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            placeholder = { Text("Search name, ID, node, tag…") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("All", "VMs", "Containers", "Running", "Stopped", "Templates").forEach {
                FilterChip(filter == it, { filter = it }, label = { Text(it) })
            }
            var sortMenu by remember { mutableStateOf(false) }
            Box {
                FilterChip(true, { sortMenu = true }, label = { Text("Sort: $sort") })
                DropdownMenu(sortMenu, { sortMenu = false }) {
                    listOf("ID", "Name", "Node", "CPU", "Memory").forEach { s ->
                        DropdownMenuItem(text = { Text(s) }, onClick = { sort = s; sortMenu = false })
                    }
                }
            }
        }
        LoadList(h) { all ->
            val q = query.trim().lowercase()
            val list = all.filter { g ->
                when (filter) {
                    "VMs" -> g.s("type") == "qemu" && !g.b("template")
                    "Containers" -> g.s("type") == "lxc" && !g.b("template")
                    "Running" -> g.s("status") == "running"
                    "Stopped" -> g.s("status") == "stopped" && !g.b("template")
                    "Templates" -> g.b("template")
                    else -> true
                }
            }.filter { g ->
                q.isEmpty() || listOf(g.str("name"), g.str("vmid"), g.str("node"), g.str("tags"), g.str("pool"))
                    .any { it.lowercase().contains(q) }
            }.let { l ->
                when (sort) {
                    "Name" -> l.sortedBy { it.str("name").lowercase() }
                    "Node" -> l.sortedWith(compareBy({ it.str("node") }, { it.l("vmid") }))
                    "CPU" -> l.sortedByDescending { it.d("cpu") ?: 0.0 }
                    "Memory" -> l.sortedByDescending { it.l("mem") ?: 0 }
                    else -> l.sortedBy { it.l("vmid") }
                }
            }
            if (list.isEmpty()) item { EmptyBox("No guests match") }
            items(list, key = { it.str("id") }) { g -> GuestRow(g) { h.refresh() } }
        }
    }
}

@Composable
private fun GuestRow(g: JsonObject, onChanged: () -> Unit) {
    val nav = LocalNav.current
    val type = g.str("type")
    val vmid = g.l("vmid")?.toInt() ?: 0
    val node = g.str("node")
    val status = g.s("status")
    val running = status == "running"
    var menu by remember { mutableStateOf(false) }
    ListRow(
        title = "$vmid · ${g.str("name", "unnamed")}",
        subtitle = buildString {
            append(node)
            if (running) {
                append(" · CPU ${fmtPct(g.d("cpu"))}")
                append(" · ${fmtBytes(g.l("mem"))}/${fmtBytes(g.l("maxmem"))}")
                append(" · up ${fmtUptime(g.l("uptime"))}")
            } else append(" · ${status ?: "unknown"}")
            g.s("lock")?.let { append(" · locked: $it") }
        },
        leading = { GuestIcon(type, status, g.b("template")) },
        trailing = {
            if (!g.b("template")) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Actions") }
                GuestPowerMenu(menu, { menu = false }, node, type, vmid, g.str("name"), status, onChanged)
            }
        },
        onClick = { nav.navigate(Routes.guest(node, type, vmid)) },
        bottom = {
            val tags = g.str("tags").split(';', ',', ' ').filter { it.isNotBlank() }
            if (tags.isNotEmpty() || g.s("hastate") != null) Row(
                Modifier.padding(start = 38.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                g.s("hastate")?.let { Chip("HA: $it", MaterialTheme.colorScheme.tertiary) }
                tags.take(5).forEach { Chip(it) }
            }
        },
    )
    Divider()
}

@Composable
private fun NodesTab() {
    val nav = LocalNav.current
    val h = rememberLoad("nodes", autoRefresh = true) {
        Session.api.get("/cluster/resources", mapOf("type" to "node")).objList.sortedBy { it.s("node") }
    }
    LoadList(h) { nodes ->
        items(nodes, key = { it.str("id") }) { n ->
            val online = n.s("status") == "online"
            ListRow(
                title = n.str("node"),
                subtitle = if (online) "${n.l("maxcpu")} CPUs · ${fmtBytes(n.l("maxmem"))} RAM · up ${fmtUptime(n.l("uptime"))}" else "offline",
                leading = {
                    Box {
                        Icon(Icons.Default.Dns, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        StatusDot(n.s("status"), Modifier.align(Alignment.BottomEnd), size = 9)
                    }
                },
                onClick = { nav.navigate(Routes.node(n.str("node"))) },
                bottom = {
                    if (online) Column(Modifier.padding(start = 38.dp, top = 6.dp)) {
                        UsageBar("CPU", ratio(n.d("cpu"), 1.0), fmtPct(n.d("cpu")))
                        UsageBar("Memory", ratio(n.l("mem"), n.l("maxmem")), "${fmtBytes(n.l("mem"))} / ${fmtBytes(n.l("maxmem"))}")
                        UsageBar("Root disk", ratio(n.l("disk"), n.l("maxdisk")), "${fmtBytes(n.l("disk"))} / ${fmtBytes(n.l("maxdisk"))}")
                    }
                },
            )
            Divider()
        }
    }
}

@Composable
private fun StorageTab() {
    val nav = LocalNav.current
    val h = rememberLoad("storage", autoRefresh = true) {
        Session.api.get("/cluster/resources", mapOf("type" to "storage")).objList
            .sortedWith(compareBy({ it.s("node") }, { it.s("storage") }))
    }
    LoadList(h) { list ->
        list.groupBy { it.str("node") }.forEach { (node, items) ->
            item(key = "h-$node") {
                Text(node, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
            }
            items(items, key = { it.str("id") }) { s ->
                val avail = s.s("status") == "available"
                ListRow(
                    title = s.str("storage"),
                    subtitle = "${s.str("plugintype")} · ${s.str("content").replace(",", ", ")}${if (s.b("shared")) " · shared" else ""}",
                    leading = {
                        Box {
                            Icon(Icons.Default.Storage, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            StatusDot(if (avail) "ok" else "error", Modifier.align(Alignment.BottomEnd), size = 9)
                        }
                    },
                    onClick = { nav.navigate(Routes.storage(node, s.str("storage"))) },
                    bottom = {
                        if (avail) Box(Modifier.padding(start = 38.dp, top = 4.dp)) {
                            UsageBar("Usage", ratio(s.l("disk"), s.l("maxdisk")), "${fmtBytes(s.l("disk"))} / ${fmtBytes(s.l("maxdisk"))}")
                        }
                    },
                )
                Divider()
            }
        }
    }
}

@Composable
private fun MoreTab() {
    val nav = LocalNav.current
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
        data class Entry(val title: String, val sub: String, val icon: ImageVector, val route: String)
        val entries = listOf(
            Entry("Tasks", "Cluster task history and logs", Icons.AutoMirrored.Filled.List, Routes.tasks()),
            Entry("High availability", "HA resources and manager status", Icons.Default.Hub, "ha"),
            Entry("Backup jobs", "Scheduled vzdump jobs, run now", Icons.Default.Backup, "backupjobs"),
            Entry("Replication", "Storage replication jobs", Icons.Default.SyncAlt, "replication"),
            Entry("Pools", "Resource pools", Icons.Default.Workspaces, "pools"),
            Entry("Users & permissions", "Users, groups, roles, ACLs, tokens, realms", Icons.Default.AdminPanelSettings, "access"),
            Entry("Datacenter firewall", "Cluster-wide firewall rules and options", Icons.Default.Security, Routes.firewall("/cluster", "Datacenter firewall")),
            Entry("Ceph", "Ceph health, OSDs, monitors and pools", Icons.Default.Folder, "ceph"),
            Entry("Cluster log", "Recent cluster log entries", Icons.AutoMirrored.Filled.Notes, "clusterlog"),
            Entry("Settings", "Theme, refresh, app lock", Icons.Default.Settings, "settings"),
        )
        items(entries) { e ->
            ListRow(e.title, e.sub, leading = { Icon(e.icon, null, tint = MaterialTheme.colorScheme.primary) }, onClick = { nav.navigate(e.route) })
            Divider()
        }
        item {
            Spacer(Modifier.height(12.dp))
            Text("Connected as ${Session.client?.profile?.userId ?: ""}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        }
    }
}
