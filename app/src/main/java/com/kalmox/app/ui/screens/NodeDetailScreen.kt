package com.kalmox.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kalmox.app.api.Session
import com.kalmox.app.api.a
import com.kalmox.app.api.arr
import com.kalmox.app.api.asStr
import com.kalmox.app.api.b
import com.kalmox.app.api.d
import com.kalmox.app.api.l
import com.kalmox.app.api.o
import com.kalmox.app.api.obj
import com.kalmox.app.api.objList
import com.kalmox.app.api.s
import com.kalmox.app.api.str
import com.kalmox.app.ui.LocalNav
import com.kalmox.app.ui.Routes
import com.kalmox.app.ui.components.Chip
import com.kalmox.app.ui.components.ConfirmDialog
import com.kalmox.app.ui.components.Divider
import com.kalmox.app.ui.components.EmptyBox
import com.kalmox.app.ui.components.Field
import com.kalmox.app.ui.components.FieldType
import com.kalmox.app.ui.components.FormDialog
import com.kalmox.app.ui.components.KV
import com.kalmox.app.ui.components.ListRow
import com.kalmox.app.ui.components.LoadColumn
import com.kalmox.app.ui.components.LoadList
import com.kalmox.app.ui.components.Loading
import com.kalmox.app.ui.components.LocalActions
import com.kalmox.app.ui.components.MonoText
import com.kalmox.app.ui.components.RrdCharts
import com.kalmox.app.ui.components.SectionCard
import com.kalmox.app.ui.components.StatusDot
import com.kalmox.app.ui.components.UsageBar
import com.kalmox.app.ui.components.fmtBytes
import com.kalmox.app.ui.components.fmtPct
import com.kalmox.app.ui.components.fmtUptime
import com.kalmox.app.ui.components.ratio
import com.kalmox.app.ui.components.rememberLoad
import com.kalmox.app.ui.theme.Danger
import com.kalmox.app.ui.theme.Running
import kotlinx.serialization.json.JsonObject

@Composable
fun NodeDetailScreen(node: String) {
    val nav = LocalNav.current
    val actions = LocalActions.current
    val base = "/nodes/$node"
    var tab by rememberSaveable { mutableStateOf(0) }
    var power by remember { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var migrateAll by remember { mutableStateOf(false) }
    val tabs = listOf("Summary", "Guests", "Services", "Network", "Disks", "Updates", "Logs")

    Screen(
        title = node,
        subtitle = "Node",
        actions = {
            IconButton(onClick = { nav.navigate(Routes.console(node, "shell")) }) { Icon(Icons.Default.Terminal, "Shell") }
            Box {
                IconButton(onClick = { power = true }) { Icon(Icons.Default.PowerSettingsNew, "Power") }
                DropdownMenu(power, { power = false }) {
                    DropdownMenuItem(text = { Text("Reboot node") }, onClick = { power = false; confirm = "reboot" })
                    DropdownMenuItem(text = { Text("Shutdown node") }, onClick = { power = false; confirm = "shutdown" })
                    DropdownMenuItem(text = { Text("Wake-on-LAN") }, onClick = { power = false; confirm = "wol" })
                }
            }
            Box {
                IconButton(onClick = { overflow = true }) { Icon(Icons.Default.MoreVert, "More") }
                DropdownMenu(overflow, { overflow = false }) {
                    DropdownMenuItem(text = { Text("Bulk start guests") }, onClick = { overflow = false; confirm = "startall" })
                    DropdownMenuItem(text = { Text("Bulk shutdown guests") }, onClick = { overflow = false; confirm = "stopall" })
                    DropdownMenuItem(text = { Text("Bulk migrate guests") }, onClick = { overflow = false; migrateAll = true })
                    DropdownMenuItem(text = { Text("Firewall") }, onClick = { overflow = false; nav.navigate(Routes.firewall(base, "Firewall $node")) })
                    DropdownMenuItem(text = { Text("Task history") }, onClick = { overflow = false; nav.navigate(Routes.tasks(node)) })
                    DropdownMenuItem(text = { Text("Create VM here") }, onClick = { overflow = false; nav.navigate(Routes.create("qemu", node)) })
                    DropdownMenuItem(text = { Text("Create container here") }, onClick = { overflow = false; nav.navigate(Routes.create("lxc", node)) })
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                tabs.forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
            }
            when (tab) {
                0 -> NodeSummary(node)
                1 -> NodeGuests(node)
                2 -> NodeServices(node)
                3 -> NodeNetwork(node)
                4 -> NodeDisks(node)
                5 -> NodeUpdates(node)
                6 -> NodeLogs(node)
            }
        }
    }

    confirm?.let { c ->
        val (title, text) = when (c) {
            "reboot" -> "Reboot $node" to "Reboot node $node? Running guests will be shut down or migrated according to HA policy."
            "shutdown" -> "Shutdown $node" to "Power off node $node?"
            "wol" -> "Wake-on-LAN" to "Send a Wake-on-LAN packet to $node (requires wakeonlan MAC configured in node options)?"
            "startall" -> "Start all" to "Start all guests on $node that are marked 'start at boot'?"
            else -> "Shutdown all" to "Shut down all guests on $node?"
        }
        ConfirmDialog(title, text, "Confirm", destructive = c == "reboot" || c == "shutdown" || c == "stopall", onDismiss = { confirm = null }) {
            actions.run(title) {
                when (c) {
                    "reboot", "shutdown" -> Session.api.post("$base/status", mapOf("command" to c))
                    "wol" -> Session.api.post("$base/wakeonlan")
                    "startall" -> Session.api.post("$base/startall")
                    else -> Session.api.post("$base/stopall")
                }
            }
        }
    }
    if (migrateAll) {
        val nodes = rememberLoad("nodes-online") {
            Session.api.get("/nodes").objList.filter { it.s("status") == "online" }.map { it.str("node") }.filter { it != node }.sorted()
        }
        val targets = nodes.data
        if (targets != null) {
            if (targets.isEmpty()) { actions.toast("No other online node"); migrateAll = false }
            else FormDialog("Migrate all from $node", listOf(
                Field("target", "Target node", targets.first(), FieldType.CHOICE, targets),
                Field("maxworkers", "Parallel jobs", "1", FieldType.NUMBER),
                Field("local", "Allow local disks", "0", FieldType.BOOL),
            ), "Migrate", onDismiss = { migrateAll = false }) { v ->
                actions.run("Migrate all → ${v["target"]}") {
                    Session.api.post("$base/migrateall", mapOf("target" to v["target"], "maxworkers" to v["maxworkers"],
                        "with-local-disks" to v["local"]))
                }
            }
        }
    }
}

private class NodeSummaryData(val status: JsonObject, val sub: JsonObject?, val dns: JsonObject?, val time: JsonObject?, val version: JsonObject?)

@Composable
private fun NodeSummary(node: String) {
    val base = "/nodes/$node"
    val h = rememberLoad(node, "summary", autoRefresh = true) {
        val api = Session.api
        NodeSummaryData(
            api.get("$base/status").obj,
            runCatching { api.get("$base/subscription").obj }.getOrNull(),
            runCatching { api.get("$base/dns").obj }.getOrNull(),
            runCatching { api.get("$base/time").obj }.getOrNull(),
            runCatching { api.get("$base/version").obj }.getOrNull(),
        )
    }
    LoadColumn(h) { d ->
        val s = d.status
        val cpu = s.o("cpuinfo")
        SectionCard("Status") {
            KV("Uptime", fmtUptime(s.l("uptime")))
            KV("Load average", s.a("loadavg").joinToString("  ") { it.asStr.orEmpty() })
            KV("PVE manager", s.s("pveversion"))
            KV("Kernel", s.o("current-kernel").s("release") ?: s.s("kversion"))
            s.o("boot-info").s("mode")?.let { KV("Boot mode", it + if (s.o("boot-info").b("secureboot")) " (Secure Boot)" else "") }
            KV("CPU", cpu.s("model"))
            KV("CPU topology", "${cpu.l("cpus")} threads · ${cpu.l("sockets")} socket(s) · ${cpu.l("cores")} cores/socket")
            d.sub?.let { sub ->
                KV("Subscription", "${sub.str("status")}${sub.s("level")?.let { " ($it)" } ?: ""}")
            }
        }
        SectionCard("Usage") {
            UsageBar("CPU", ratio(s.d("cpu"), 1.0), fmtPct(s.d("cpu")))
            if (s.d("wait") != null) UsageBar("IO delay", ratio(s.d("wait"), 1.0), fmtPct(s.d("wait")))
            val m = s.o("memory"); UsageBar("Memory", ratio(m.l("used"), m.l("total")), "${fmtBytes(m.l("used"))} / ${fmtBytes(m.l("total"))}")
            val sw = s.o("swap"); UsageBar("Swap", ratio(sw.l("used"), sw.l("total")), "${fmtBytes(sw.l("used"))} / ${fmtBytes(sw.l("total"))}")
            val r = s.o("rootfs"); UsageBar("Root FS", ratio(r.l("used"), r.l("total")), "${fmtBytes(r.l("used"))} / ${fmtBytes(r.l("total"))}")
            s.o("ksm").l("shared")?.let { KV("KSM sharing", fmtBytes(it)) }
        }
        if (d.dns != null || d.time != null) SectionCard("System") {
            d.dns?.let { dns ->
                KV("Search domain", dns.s("search"))
                listOf("dns1", "dns2", "dns3").forEach { k -> dns.s(k)?.let { KV(k.uppercase(), it) } }
            }
            d.time?.let { KV("Timezone", it.s("timezone")) }
        }
        RrdCharts(base, isNode = true)
    }
}

@Composable
private fun NodeGuests(node: String) {
    val nav = LocalNav.current
    val h = rememberLoad(node, "guests", autoRefresh = true) {
        Session.api.get("/cluster/resources", mapOf("type" to "vm")).objList.filter { it.s("node") == node }.sortedBy { it.l("vmid") }
    }
    LoadList(h) { list ->
        if (list.isEmpty()) item { EmptyBox("No guests on $node") }
        items(list, key = { it.str("id") }) { g ->
            val running = g.s("status") == "running"
            var menu by remember { mutableStateOf(false) }
            val vmid = g.l("vmid")?.toInt() ?: 0
            ListRow(
                title = "$vmid · ${g.str("name")}",
                subtitle = if (running) "CPU ${fmtPct(g.d("cpu"))} · ${fmtBytes(g.l("mem"))}/${fmtBytes(g.l("maxmem"))}" else g.str("status"),
                leading = { GuestIcon(g.str("type"), g.s("status"), g.b("template")) },
                trailing = {
                    if (!g.b("template")) Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null) }
                        GuestPowerMenu(menu, { menu = false }, node, g.str("type"), vmid, g.str("name"), g.s("status")) { h.refresh() }
                    }
                },
                onClick = { nav.navigate(Routes.guest(node, g.str("type"), vmid)) },
            )
            Divider()
        }
    }
}

@Composable
private fun NodeServices(node: String) {
    val actions = LocalActions.current
    val h = rememberLoad(node, "services", autoRefresh = true) {
        Session.api.get("/nodes/$node/services").objList.sortedBy { it.s("name") }
    }
    LoadList(h) { list ->
        items(list, key = { it.str("service", it.str("name")) }) { s ->
            var menu by remember { mutableStateOf(false) }
            val name = s.str("service", s.str("name"))
            val state = s.s("active-state") ?: s.s("state")
            ListRow(
                title = name,
                subtitle = "${s.str("desc")} · ${state ?: "-"}${s.s("unit-state")?.let { " · $it" } ?: ""}",
                leading = { StatusDot(if (state == "active" || state == "running") "running" else if (s.s("unit-state") == "disabled" || s.s("unit-state") == "not-found") "stopped" else state) },
                trailing = {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null) }
                        DropdownMenu(menu, { menu = false }) {
                            listOf("start", "stop", "restart", "reload").forEach { cmd ->
                                DropdownMenuItem(text = { Text(cmd.replaceFirstChar { it.uppercase() }) }, onClick = {
                                    menu = false
                                    actions.run("${cmd.replaceFirstChar { it.uppercase() }} $name", { h.refresh() }) {
                                        Session.api.post("/nodes/$node/services/$name/$cmd")
                                    }
                                })
                            }
                        }
                    }
                },
            )
            Divider()
        }
    }
}

@Composable
private fun NodeNetwork(node: String) {
    val actions = LocalActions.current
    val base = "/nodes/$node/network"
    val h = rememberLoad(node, "network") { Session.api.get(base).objList.sortedBy { it.s("iface") } }
    var add by remember { mutableStateOf(false) }
    var del by remember { mutableStateOf<String?>(null) }
    var revert by remember { mutableStateOf(false) }
    LoadList(h) { list ->
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(8.dp)) {
                OutlinedButton({ add = true }, Modifier.padding(4.dp)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Create") }
                OutlinedButton({ actions.run("Apply network config", { h.refresh() }) { Session.api.put(base) } }, Modifier.padding(4.dp)) { Text("Apply config") }
                OutlinedButton({ revert = true }, Modifier.padding(4.dp)) { Text("Revert") }
            }
        }
        items(list, key = { it.str("iface") }) { n ->
            var menu by remember { mutableStateOf(false) }
            val pendingChange = n.keys.any { it.endsWith("_pending") } || n.containsKey("pending")
            ListRow(
                title = n.str("iface"),
                subtitle = listOfNotNull(
                    n.s("type"),
                    n.s("cidr") ?: n.s("address")?.let { a -> n.s("netmask")?.let { "$a/$it" } ?: a },
                    n.s("gateway")?.let { "gw $it" },
                    n.s("bridge_ports")?.let { "ports: $it" },
                    n.s("slaves")?.let { "slaves: $it" },
                    n.s("vlan-raw-device")?.let { "vlan on $it" },
                    if (n.b("autostart")) "autostart" else null,
                    n.s("comments")?.trim(),
                ).joinToString(" · "),
                leading = { StatusDot(if (n.b("active")) "active" else "inactive") },
                trailing = {
                    Row {
                        if (pendingChange) Chip("pending", MaterialTheme.colorScheme.tertiary)
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; del = n.str("iface") })
                            }
                        }
                    }
                },
            )
            Divider()
        }
    }
    if (add) FormDialog("Create interface", listOf(
        Field("type", "Type", "bridge", FieldType.CHOICE, listOf("bridge", "bond", "vlan", "OVSBridge")),
        Field("iface", "Name", "vmbr1"),
        Field("cidr", "IPv4/CIDR (optional)"),
        Field("gateway", "Gateway (optional)"),
        Field("ports", "Bridge ports / bond slaves / vlan raw device"),
        Field("vlanaware", "VLAN aware (bridge)", "0", FieldType.BOOL),
        Field("bond_mode", "Bond mode", "active-backup", FieldType.CHOICE,
            listOf("active-backup", "balance-rr", "balance-xor", "broadcast", "802.3ad", "balance-tlb", "balance-alb")),
        Field("autostart", "Autostart", "1", FieldType.BOOL),
        Field("comments", "Comment"),
    ), "Create", onDismiss = { add = false }) { v ->
        val type = v["type"]!!
        actions.run("Create ${v["iface"]}", { h.refresh() }) {
            Session.api.post(base, buildMap {
                put("iface", v["iface"]); put("type", type); put("autostart", v["autostart"])
                v["cidr"]?.takeIf { it.isNotBlank() }?.let { put("cidr", it) }
                v["gateway"]?.takeIf { it.isNotBlank() }?.let { put("gateway", it) }
                v["comments"]?.takeIf { it.isNotBlank() }?.let { put("comments", it) }
                val ports = v["ports"]?.takeIf { it.isNotBlank() }
                when (type) {
                    "bridge" -> { ports?.let { put("bridge_ports", it) }; if (v["vlanaware"] == "1") put("bridge_vlan_aware", 1) }
                    "OVSBridge" -> ports?.let { put("ovs_ports", it) }
                    "bond" -> { ports?.let { put("slaves", it) }; put("bond_mode", v["bond_mode"]) }
                    "vlan" -> ports?.let { put("vlan-raw-device", it) }
                }
            })
        }
    }
    del?.let { i ->
        ConfirmDialog("Delete $i", "Delete interface $i? Changes take effect after 'Apply config'.", "Delete", true, { del = null }) {
            actions.run("Delete $i", { h.refresh() }) { Session.api.delete("$base/$i") }
        }
    }
    if (revert) ConfirmDialog("Revert", "Discard pending network changes on $node?", "Revert", true, { revert = false }) {
        actions.run("Revert network", { h.refresh() }) { Session.api.delete(base) }
    }
}

private class DisksData(val disks: List<JsonObject>, val zfs: List<JsonObject>, val lvm: List<JsonObject>, val thin: List<JsonObject>)

@Composable
private fun NodeDisks(node: String) {
    val base = "/nodes/$node/disks"
    val h = rememberLoad(node, "disks") {
        val api = Session.api
        DisksData(
            api.get("$base/list").objList.sortedBy { it.s("devpath") },
            runCatching { api.get("$base/zfs").objList }.getOrDefault(emptyList()),
            runCatching { api.get("$base/lvm").obj.a("children").map { it.obj } }.getOrDefault(emptyList()),
            runCatching { api.get("$base/lvmthin").objList }.getOrDefault(emptyList()),
        )
    }
    var smart by remember { mutableStateOf<String?>(null) }
    LoadList(h) { d ->
        item { Text("Physical disks", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)) }
        items(d.disks, key = { it.str("devpath") }) { disk ->
            val health = disk.s("health")
            ListRow(
                title = "${disk.str("devpath")} · ${fmtBytes(disk.l("size"))}",
                subtitle = listOfNotNull(
                    disk.s("type")?.uppercase(), disk.s("model"), disk.s("serial"), disk.s("used")?.let { "used: $it" },
                    disk.s("wearout")?.takeIf { it != "N/A" }?.let { "wearout: $it%" },
                ).joinToString(" · "),
                leading = { StatusDot(if (health == "PASSED" || health == "OK") "ok" else if (health == null || health == "UNKNOWN") "unknown-ish" else "error") },
                trailing = { Text(health ?: "", style = MaterialTheme.typography.labelSmall, color = if (health == "PASSED" || health == "OK") Running else Danger) },
                onClick = { smart = disk.str("devpath") },
            )
            Divider()
        }
        if (d.zfs.isNotEmpty()) {
            item { Text("ZFS pools", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)) }
            items(d.zfs, key = { "zfs-" + it.str("name") }) { z ->
                ListRow(z.str("name"), "${z.str("health")} · ${fmtBytes(z.l("alloc"))} used of ${fmtBytes(z.l("size"))} · frag ${z.str("frag")}% · dedup ${z.str("dedup")}",
                    leading = { StatusDot(if (z.s("health") == "ONLINE") "ok" else "error") },
                    bottom = { UsageBar("", ratio(z.l("alloc"), z.l("size")), "") })
                Divider()
            }
        }
        if (d.lvm.isNotEmpty()) {
            item { Text("LVM volume groups", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)) }
            items(d.lvm, key = { "lvm-" + it.str("name") }) { v ->
                ListRow(v.str("name"), "${fmtBytes((v.l("size") ?: 0) - (v.l("free") ?: 0))} used of ${fmtBytes(v.l("size"))}",
                    bottom = { UsageBar("", ratio((v.l("size") ?: 0) - (v.l("free") ?: 0), v.l("size")), "") })
                Divider()
            }
        }
        if (d.thin.isNotEmpty()) {
            item { Text("LVM-thin pools", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)) }
            items(d.thin, key = { "thin-" + it.str("vg") + it.str("lv") }) { t ->
                ListRow("${t.str("vg")}/${t.str("lv")}", "data ${fmtBytes(t.l("used"))} / ${fmtBytes(t.l("lv_size"))} · meta ${fmtBytes(t.l("metadata_used"))} / ${fmtBytes(t.l("metadata_size"))}",
                    bottom = { UsageBar("", ratio(t.l("used"), t.l("lv_size")), "") })
                Divider()
            }
        }
    }
    smart?.let { dev ->
        val s = rememberLoad(dev, "smart") { Session.api.get("$base/smart", mapOf("disk" to dev)).obj }
        AlertDialog(
            onDismissRequest = { smart = null },
            title = { Text("S.M.A.R.T. $dev") },
            text = {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    val data = s.data
                    when {
                        data != null -> {
                            KV("Health", data.s("health"))
                            data.s("text")?.let { MonoText(it) }
                            data.a("attributes").map { it.obj }.forEach { a ->
                                KV("${a.str("id")} ${a.str("name")}", "${a.str("raw")} (val ${a.str("value")}, thr ${a.str("threshold")})", mono = true)
                            }
                        }
                        s.error != null -> Text(s.error?.message ?: "", color = MaterialTheme.colorScheme.error)
                        else -> Loading()
                    }
                }
            },
            confirmButton = { TextButton({ smart = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun NodeUpdates(node: String) {
    val nav = LocalNav.current
    val actions = LocalActions.current
    val base = "/nodes/$node/apt"
    val h = rememberLoad(node, "updates") { Session.api.get("$base/update").objList.sortedBy { it.s("Package") } }
    var changelog by remember { mutableStateOf<String?>(null) }
    LoadList(h) { list ->
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(8.dp)) {
                OutlinedButton({ actions.run("Refresh package database", { h.refresh() }) { Session.api.post("$base/update") } }, Modifier.padding(4.dp)) {
                    Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(4.dp)); Text("Refresh")
                }
                OutlinedButton({ nav.navigate(Routes.console(node, "upgrade")) }, Modifier.padding(4.dp), enabled = list.isNotEmpty()) {
                    Icon(Icons.Default.Terminal, null); Spacer(Modifier.width(4.dp)); Text("Upgrade")
                }
            }
        }
        if (list.isEmpty()) item { EmptyBox("No updates available") }
        else item { Text("${list.size} package(s) can be upgraded", modifier = Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelLarge) }
        items(list, key = { it.str("Package") }) { p ->
            ListRow(
                title = p.str("Package"),
                subtitle = "${p.str("OldVersion")} → ${p.str("Version")} · ${p.str("Title")}",
                onClick = { changelog = p.str("Package") },
            )
            Divider()
        }
    }
    changelog?.let { pkg ->
        val c = rememberLoad(pkg, "changelog") { Session.api.get("$base/changelog", mapOf("name" to pkg)).asStr.orEmpty() }
        AlertDialog(
            onDismissRequest = { changelog = null },
            title = { Text("Changelog: $pkg") },
            text = {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    c.data?.let { MonoText(it.take(20000)) } ?: c.error?.let { Text(it.message ?: "") } ?: Loading()
                }
            },
            confirmButton = { TextButton({ changelog = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun NodeLogs(node: String) {
    val h = rememberLoad(node, "journal", autoRefresh = true) {
        runCatching {
            Session.api.get("/nodes/$node/journal", mapOf("lastentries" to 400)).arr.mapNotNull { it.asStr }.filterNot { it.startsWith("s=") && it.contains(";i=") }
        }.getOrElse {
            Session.api.get("/nodes/$node/syslog", mapOf("limit" to 400)).objList.map { it.str("t") }
        }
    }
    LoadList(h) { lines ->
        items(lines.reversed()) { line -> MonoText(line, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp)) }
    }
}
