package com.kalmox.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Terminal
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kalmox.app.api.Session
import com.kalmox.app.api.a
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
import com.kalmox.app.ui.components.LocalActions
import com.kalmox.app.ui.components.MonoText
import com.kalmox.app.ui.components.RrdCharts
import com.kalmox.app.ui.components.SectionCard
import com.kalmox.app.ui.components.StatusDot
import com.kalmox.app.ui.components.UsageBar
import com.kalmox.app.ui.components.fmtBytes
import com.kalmox.app.ui.components.fmtPct
import com.kalmox.app.ui.components.fmtTime
import com.kalmox.app.ui.components.fmtUptime
import com.kalmox.app.ui.components.ratio
import com.kalmox.app.ui.components.rememberLoad
import com.kalmox.app.ui.components.statusColor
import kotlinx.serialization.json.JsonObject

private enum class GDialog { NONE, MIGRATE, CLONE, BACKUP, TEMPLATE, DELETE, HA_ADD, HA_REMOVE, NOTES, RESTORE_INFO }

@Composable
fun GuestDetailScreen(node: String, type: String, vmid: Int) {
    val nav = LocalNav.current
    val actions = LocalActions.current
    val base = "/nodes/$node/$type/$vmid"
    var tab by rememberSaveable { mutableStateOf(0) }
    var powerMenu by remember { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf(GDialog.NONE) }

    val status = rememberLoad(base, autoRefresh = true) { Session.api.get("$base/status/current").obj }
    val config = rememberLoad(base, "config") { Session.api.get("$base/config").obj }
    val st = status.data
    val name = st?.s("name") ?: config.data?.s("name") ?: config.data?.s("hostname") ?: ""
    val isTemplate = config.data?.b("template") == true
    val tabs = listOf("Summary", "Config", "Snapshots", "Backups")

    Screen(
        title = "$vmid ${name}".trim(),
        subtitle = "${if (type == "qemu") "VM" else "Container"} on $node · ${st?.s("status") ?: "…"}",
        actions = {
            if (!isTemplate) {
                IconButton(onClick = { nav.navigate(Routes.console(node, type, vmid)) }) { Icon(Icons.Default.Terminal, "Console") }
                Box {
                    IconButton(onClick = { powerMenu = true }) { Icon(Icons.Default.PowerSettingsNew, "Power") }
                    GuestPowerMenu(powerMenu, { powerMenu = false }, node, type, vmid, name, st?.s("qmpstatus") ?: st?.s("status")) { status.refresh() }
                }
            }
            Box {
                IconButton(onClick = { overflow = true }) { Icon(Icons.Default.MoreVert, "More") }
                DropdownMenu(overflow, { overflow = false }) {
                    val haManaged = st?.o("ha")?.b("managed") == true
                    val items = buildList<Pair<String, () -> Unit>> {
                        add("Migrate" to { dialog = GDialog.MIGRATE })
                        add("Clone" to { dialog = GDialog.CLONE })
                        if (!isTemplate) add("Backup now" to { dialog = GDialog.BACKUP })
                        if (!isTemplate) add("Convert to template" to { dialog = GDialog.TEMPLATE })
                        if (haManaged) add("Remove from HA" to { dialog = GDialog.HA_REMOVE })
                        else add("Add to HA" to { dialog = GDialog.HA_ADD })
                        add("Edit notes" to { dialog = GDialog.NOTES })
                        add("Firewall" to { nav.navigate(Routes.firewall(base, "Firewall $vmid")) })
                        add("Task history" to { nav.navigate(Routes.tasks(node, vmid)) })
                        add("Delete" to { dialog = GDialog.DELETE })
                    }
                    items.forEach { (label, onClick) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { overflow = false; onClick() })
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                tabs.forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
            }
            when (tab) {
                0 -> GuestSummary(node, type, vmid, status, config)
                1 -> GuestConfig(node, type, vmid, config)
                2 -> GuestSnapshots(node, type, vmid)
                3 -> GuestBackups(node, type, vmid)
            }
        }
    }

    val close = { dialog = GDialog.NONE }
    when (dialog) {
        GDialog.MIGRATE -> MigrateDialog(node, type, vmid, st?.s("status") == "running", close) { nav.popBackStack() }
        GDialog.CLONE -> CloneDialog(node, type, vmid, name, close)
        GDialog.BACKUP -> BackupNowDialog(node, vmid, close)
        GDialog.TEMPLATE -> ConfirmDialog("Convert to template", "Convert $vmid to a template? This cannot be undone.", "Convert",
            onDismiss = close) { actions.run("Template $vmid", { config.refresh() }) { Session.api.post("$base/template") } }
        GDialog.DELETE -> FormDialog(
            "Delete $vmid", listOf(
                Field("confirm", "Type $vmid to confirm"),
                Field("purge", "Remove from jobs, HA, replication", "1", FieldType.BOOL),
                Field("unref", "Destroy unreferenced disks", "1", FieldType.BOOL),
            ), "Delete", onDismiss = close
        ) { v ->
            if (v["confirm"]?.trim() != vmid.toString()) actions.toast("Confirmation did not match")
            else actions.run("Delete $vmid", { nav.popBackStack() }) {
                Session.api.delete(base, mapOf("purge" to v["purge"], "destroy-unreferenced-disks" to v["unref"]))
            }
        }
        GDialog.HA_ADD -> FormDialog(
            "Add to HA", listOf(
                Field("state", "Requested state", "started", FieldType.CHOICE, listOf("started", "stopped", "disabled", "ignored")),
                Field("max_restart", "Max restarts", "1", FieldType.NUMBER),
                Field("max_relocate", "Max relocations", "1", FieldType.NUMBER),
                Field("comment", "Comment"),
            ), "Add", onDismiss = close
        ) { v ->
            actions.run("HA add $vmid", { status.refresh() }) {
                Session.api.post("/cluster/ha/resources", mapOf(
                    "sid" to "${if (type == "qemu") "vm" else "ct"}:$vmid", "state" to v["state"],
                    "max_restart" to v["max_restart"], "max_relocate" to v["max_relocate"],
                    "comment" to v["comment"]?.ifBlank { null },
                ))
            }
        }
        GDialog.HA_REMOVE -> ConfirmDialog("Remove from HA", "Stop managing $vmid with HA?", "Remove", onDismiss = close) {
            actions.run("HA remove $vmid", { status.refresh() }) {
                Session.api.delete("/cluster/ha/resources/${if (type == "qemu") "vm" else "ct"}:$vmid")
            }
        }
        GDialog.NOTES -> FormDialog("Notes", listOf(Field("description", "Notes", config.data?.s("description") ?: "", FieldType.MULTILINE)),
            "Save", onDismiss = close) { v ->
            actions.run("Save notes", { config.refresh() }) { Session.api.put("$base/config", mapOf("description" to v["description"])) }
        }
        else -> {}
    }
}

@Composable
private fun GuestSummary(
    node: String, type: String, vmid: Int,
    status: com.kalmox.app.ui.components.LoadHandle<JsonObject>,
    config: com.kalmox.app.ui.components.LoadHandle<JsonObject>,
) {
    val base = "/nodes/$node/$type/$vmid"
    val running = status.data?.s("status") == "running"
    val agentEnabled = config.data?.s("agent")?.let { it.startsWith("1") || it.contains("enabled=1") } == true
    val net = rememberLoad(base, running, agentEnabled) {
        if (!running) null
        else if (type == "lxc") Session.api.get("$base/interfaces").objList.map { i ->
            i.str("name") to listOfNotNull(i.s("inet"), i.s("inet6")).joinToString(", ")
        }
        else if (agentEnabled) runCatching {
            Session.api.get("$base/agent/network-get-interfaces").obj.a("result").map { it.obj }.filter { it.str("name") != "lo" }.map { i ->
                i.str("name") to i.a("ip-addresses").map { it.obj }.filter { !it.str("ip-address").startsWith("fe80") }
                    .joinToString(", ") { "${it.str("ip-address")}/${it.str("prefix")}" }
            }
        }.getOrNull()
        else null
    }
    val osinfo = rememberLoad(base, running, agentEnabled, "os") {
        if (type == "qemu" && running && agentEnabled)
            runCatching { Session.api.get("$base/agent/get-osinfo").obj.o("result") }.getOrNull()
        else null
    }
    LoadColumn(status) { s ->
        SectionCard("Status") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(s.s("qmpstatus") ?: s.s("status"))
                Spacer(Modifier.width(8.dp))
                Text((s.s("qmpstatus") ?: s.str("status")).replaceFirstChar { it.uppercase() }, color = statusColor(s.s("status")))
                s.s("lock")?.let { Spacer(Modifier.width(8.dp)); Chip("locked: $it", MaterialTheme.colorScheme.error) }
            }
            KV("Node", node)
            KV("Uptime", fmtUptime(s.l("uptime")))
            if (s.o("ha").b("managed")) KV("HA state", s.o("ha").s("state"))
            if (type == "qemu") KV("Guest agent", if (agentEnabled) (if (s.b("agent")) "enabled, running" else "enabled") else "disabled")
            osinfo.data?.let { KV("Guest OS", it.s("pretty-name") ?: it.s("name")); it.s("kernel-release")?.let { k -> KV("Kernel", k) } }
            s.s("running-qemu")?.let { KV("QEMU", it) }
            s.s("running-machine")?.let { KV("Machine", it) }
            val tags = config.data?.str("tags").orEmpty().split(';', ',', ' ').filter { it.isNotBlank() }
            if (tags.isNotEmpty()) Row(Modifier.padding(top = 6.dp)) { tags.forEach { Chip(it); Spacer(Modifier.width(4.dp)) } }
        }
        SectionCard("Usage") {
            UsageBar("CPU (${s.l("cpus") ?: "-"} vCPU)", ratio(s.d("cpu"), 1.0), fmtPct(s.d("cpu")))
            UsageBar("Memory", ratio(s.l("mem"), s.l("maxmem")), "${fmtBytes(s.l("mem"))} / ${fmtBytes(s.l("maxmem"))}")
            if (type == "lxc") {
                UsageBar("Swap", ratio(s.l("swap"), s.l("maxswap")), "${fmtBytes(s.l("swap"))} / ${fmtBytes(s.l("maxswap"))}")
                UsageBar("Root disk", ratio(s.l("disk"), s.l("maxdisk")), "${fmtBytes(s.l("disk"))} / ${fmtBytes(s.l("maxdisk"))}")
            } else KV("Boot disk size", fmtBytes(s.l("maxdisk")))
            KV("Net in / out", "${fmtBytes(s.l("netin"))} / ${fmtBytes(s.l("netout"))}")
            KV("Disk read / write", "${fmtBytes(s.l("diskread"))} / ${fmtBytes(s.l("diskwrite"))}")
        }
        net.data?.takeIf { it.isNotEmpty() }?.let { ifaces ->
            SectionCard("Network") { ifaces.forEach { (n, ips) -> KV(n, ips.ifBlank { "-" }, mono = true) } }
        }
        config.data?.s("description")?.takeIf { it.isNotBlank() }?.let { SectionCard("Notes") { Text(it) } }
        RrdCharts(base, isNode = false)
    }
}

private val diskKey = Regex("^(scsi|virtio|sata|ide|efidisk|tpmstate|rootfs|mp|unused)\\d*$")
private val netKey = Regex("^net\\d+$")

@Composable
private fun GuestConfig(node: String, type: String, vmid: Int, config: com.kalmox.app.ui.components.LoadHandle<JsonObject>) {
    val actions = LocalActions.current
    val base = "/nodes/$node/$type/$vmid"
    var edit by remember { mutableStateOf(false) }
    var rawEdit by remember { mutableStateOf<Pair<String, String>?>(null) }
    var resize by remember { mutableStateOf<String?>(null) }
    var deleteKey by remember { mutableStateOf<String?>(null) }
    var addRaw by remember { mutableStateOf(false) }
    val pending = rememberLoad(base, "pending") {
        runCatching { Session.api.get("$base/pending").objList.filter { it.containsKey("pending") || it.containsKey("delete") } }.getOrDefault(emptyList())
    }

    LoadList(config) { c ->
        item {
            Row(Modifier.fillMaxWidth().padding(8.dp)) {
                OutlinedButton(onClick = { edit = true }, modifier = Modifier.padding(4.dp)) {
                    Icon(Icons.Default.Edit, null); Spacer(Modifier.width(6.dp)); Text("Edit resources")
                }
                OutlinedButton(onClick = { addRaw = true }, modifier = Modifier.padding(4.dp)) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Set option")
                }
            }
        }
        pending.data?.takeIf { it.isNotEmpty() }?.let { p ->
            item {
                SectionCard("Pending changes (apply on reboot)") {
                    p.forEach { KV(it.str("key"), if (it.b("delete")) "<delete>" else it.s("pending"), mono = true) }
                }
            }
        }
        val entries = c.entries.filter { it.key != "digest" && it.key != "description" }.sortedBy { it.key }
        val groups = listOf(
            "Disks" to entries.filter { diskKey.matches(it.key) },
            "Network" to entries.filter { netKey.matches(it.key) },
            "General" to entries.filter { !diskKey.matches(it.key) && !netKey.matches(it.key) },
        )
        groups.forEach { (title, list) ->
            if (list.isEmpty()) return@forEach
            item(key = "h-$title") {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
            }
            items(list, key = { it.key }) { e ->
                var menu by remember { mutableStateOf(false) }
                val value = e.value.asStr.orEmpty()
                ListRow(
                    title = e.key,
                    subtitle = value,
                    onClick = { menu = true },
                    trailing = {
                        Box {
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text("Edit value") }, onClick = { menu = false; rawEdit = e.key to value })
                                if (diskKey.matches(e.key) && !e.key.startsWith("unused") && !value.contains("media=cdrom"))
                                    DropdownMenuItem(text = { Text("Resize disk") }, onClick = { menu = false; resize = e.key })
                                DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; deleteKey = e.key })
                            }
                        }
                    },
                )
                Divider()
            }
        }
    }

    val c = config.data
    if (edit && c != null) {
        val fields = if (type == "qemu") listOf(
            Field("name", "Name", c.str("name")),
            Field("cores", "Cores", c.str("cores", "1"), FieldType.NUMBER),
            Field("sockets", "Sockets", c.str("sockets", "1"), FieldType.NUMBER),
            Field("memory", "Memory (MiB)", c.str("memory", "512"), FieldType.NUMBER),
            Field("balloon", "Min. memory / balloon (MiB, 0 = off)", c.str("balloon", ""), FieldType.NUMBER),
            Field("cpu", "CPU type", c.str("cpu", "x86-64-v2-AES")),
            Field("onboot", "Start at boot", if (c.b("onboot")) "1" else "0", FieldType.BOOL),
            Field("protection", "Protection", if (c.b("protection")) "1" else "0", FieldType.BOOL),
            Field("agent", "QEMU guest agent", c.str("agent", "0"), hint = "1 or enabled=1,fstrim_cloned_disks=1"),
            Field("boot", "Boot order", c.str("boot"), hint = "order=scsi0;ide2;net0"),
            Field("tags", "Tags (; separated)", c.str("tags")),
        ) else listOf(
            Field("hostname", "Hostname", c.str("hostname")),
            Field("cores", "Cores", c.str("cores", ""), FieldType.NUMBER),
            Field("memory", "Memory (MiB)", c.str("memory", "512"), FieldType.NUMBER),
            Field("swap", "Swap (MiB)", c.str("swap", "512"), FieldType.NUMBER),
            Field("cpulimit", "CPU limit (0 = unlimited)", c.str("cpulimit", "0")),
            Field("onboot", "Start at boot", if (c.b("onboot")) "1" else "0", FieldType.BOOL),
            Field("protection", "Protection", if (c.b("protection")) "1" else "0", FieldType.BOOL),
            Field("nameserver", "DNS server", c.str("nameserver")),
            Field("searchdomain", "DNS domain", c.str("searchdomain")),
            Field("tags", "Tags (; separated)", c.str("tags")),
        )
        FormDialog("Edit resources", fields, "Save", onDismiss = { edit = false }) { v ->
            val changed = v.filter { (k, nv) -> nv != (fields.first { it.key == k }.initial) }
            val toDelete = changed.filter { it.value.isBlank() }.keys
            val toSet = changed.filter { it.value.isNotBlank() }
            actions.run("Update config", { config.refresh(); pending.refresh() }) {
                Session.api.put("$base/config", toSet + (if (toDelete.isNotEmpty()) mapOf("delete" to toDelete.joinToString(",")) else emptyMap()))
            }
        }
    }
    rawEdit?.let { (k, v) ->
        FormDialog("Edit $k", listOf(Field("v", k, v, FieldType.MULTILINE)), "Save", onDismiss = { rawEdit = null }) { r ->
            actions.run("Set $k", { config.refresh(); pending.refresh() }) { Session.api.put("$base/config", mapOf(k to r["v"])) }
        }
    }
    if (addRaw) FormDialog("Set option", listOf(
        Field("k", "Key", hint = "e.g. net1, ide2, scsi1, args"),
        Field("v", "Value", hint = "e.g. virtio,bridge=vmbr0 or local-lvm:32"),
    ), "Set", onDismiss = { addRaw = false }) { r ->
        val k = r["k"].orEmpty().trim()
        if (k.isNotEmpty()) actions.run("Set $k", { config.refresh(); pending.refresh() }) { Session.api.put("$base/config", mapOf(k to r["v"])) }
    }
    resize?.let { disk ->
        FormDialog("Resize $disk", listOf(Field("size", "Size increment", "+10G", hint = "+10G or absolute 64G")), "Resize",
            onDismiss = { resize = null }) { r ->
            actions.run("Resize $disk", { config.refresh() }) { Session.api.put("$base/resize", mapOf("disk" to disk, "size" to r["size"])) }
        }
    }
    deleteKey?.let { k ->
        ConfirmDialog("Remove $k", "Remove '$k' from the configuration? Disks become 'unused' first; removing an unused disk destroys it.",
            "Remove", destructive = true, onDismiss = { deleteKey = null }) {
            actions.run("Remove $k", { config.refresh(); pending.refresh() }) { Session.api.put("$base/config", mapOf("delete" to k)) }
        }
    }
}

@Composable
private fun GuestSnapshots(node: String, type: String, vmid: Int) {
    val actions = LocalActions.current
    val base = "/nodes/$node/$type/$vmid"
    val h = rememberLoad(base, "snapshots") { Session.api.get("$base/snapshot").objList }
    var create by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Pair<String, String>?>(null) }
    LoadList(h) { list ->
        item {
            OutlinedButton(onClick = { create = true }, modifier = Modifier.padding(12.dp)) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Take snapshot")
            }
        }
        val snaps = list.filter { it.str("name") != "current" }.sortedByDescending { it.l("snaptime") ?: 0 }
        if (snaps.isEmpty()) item { EmptyBox("No snapshots") }
        items(snaps, key = { it.str("name") }) { s ->
            var menu by remember { mutableStateOf(false) }
            ListRow(
                title = s.str("name"),
                subtitle = listOfNotNull(
                    fmtTime(s.l("snaptime")),
                    s.s("description")?.takeIf { it.isNotBlank() },
                    if (s.b("vmstate")) "includes RAM" else null,
                    s.s("parent")?.let { "parent: $it" },
                ).joinToString(" · "),
                onClick = { menu = true },
                trailing = {
                    Box {
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Rollback") }, onClick = { menu = false; target = "rollback" to s.str("name") })
                            DropdownMenuItem(text = { Text("Edit description") }, onClick = { menu = false; target = "edit" to s.str("name") })
                            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; target = "delete" to s.str("name") })
                        }
                    }
                },
            )
            Divider()
        }
    }
    if (create) FormDialog("Take snapshot", buildList {
        add(Field("name", "Name", "snap-${System.currentTimeMillis() / 1000}"))
        add(Field("description", "Description", type = FieldType.MULTILINE))
        if (type == "qemu") add(Field("vmstate", "Include RAM", "0", FieldType.BOOL))
    }, "Take", onDismiss = { create = false }) { v ->
        actions.run("Snapshot ${v["name"]}", { h.refresh() }) {
            Session.api.post("$base/snapshot", mapOf("snapname" to v["name"], "description" to v["description"]?.ifBlank { null },
                "vmstate" to v["vmstate"]?.takeIf { type == "qemu" }))
        }
    }
    target?.let { (what, name) ->
        when (what) {
            "rollback" -> ConfirmDialog("Rollback", "Roll back $vmid to '$name'? Current state will be lost.", "Rollback", true, { target = null }) {
                actions.run("Rollback $name", { h.refresh() }) { Session.api.post("$base/snapshot/$name/rollback") }
            }
            "delete" -> ConfirmDialog("Delete snapshot", "Delete snapshot '$name'?", "Delete", true, { target = null }) {
                actions.run("Delete snapshot $name", { h.refresh() }) { Session.api.delete("$base/snapshot/$name") }
            }
            else -> {
                val cur = h.data?.firstOrNull { it.s("name") == name }?.s("description") ?: ""
                FormDialog("Edit $name", listOf(Field("d", "Description", cur, FieldType.MULTILINE)), "Save", { target = null }) { v ->
                    actions.run("Update snapshot", { h.refresh() }) { Session.api.put("$base/snapshot/$name/config", mapOf("description" to v["d"])) }
                }
            }
        }
    }
}

@Composable
private fun GuestBackups(node: String, type: String, vmid: Int) {
    val actions = LocalActions.current
    var backupNow by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Pair<String, JsonObject>?>(null) }
    val h = rememberLoad(node, vmid, "backups") {
        val storages = Session.api.get("/nodes/$node/storage", mapOf("content" to "backup", "enabled" to 1)).objList
        storages.flatMap { s ->
            runCatching {
                Session.api.get("/nodes/$node/storage/${s.str("storage")}/content", mapOf("content" to "backup", "vmid" to vmid)).objList
                    .map { JsonObject(it + ("storage" to kotlinx.serialization.json.JsonPrimitive(s.str("storage")))) }
            }.getOrDefault(emptyList())
        }.sortedByDescending { it.l("ctime") ?: 0 }
    }
    LoadList(h) { list ->
        item {
            OutlinedButton(onClick = { backupNow = true }, modifier = Modifier.padding(12.dp)) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Backup now")
            }
        }
        if (list.isEmpty()) item { EmptyBox("No backups found on storages reachable from $node") }
        items(list, key = { it.str("volid") }) { b ->
            var menu by remember { mutableStateOf(false) }
            ListRow(
                title = fmtTime(b.l("ctime")),
                subtitle = listOfNotNull(
                    b.str("storage"), fmtBytes(b.l("size")), b.s("format"),
                    b.s("notes")?.takeIf { it.isNotBlank() },
                    if (b.b("protected")) "protected" else null,
                    b.o("verification").s("state")?.let { "verify: $it" },
                ).joinToString(" · "),
                onClick = { menu = true },
                trailing = {
                    Box {
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Restore (overwrite)") }, onClick = { menu = false; target = "restore" to b })
                            DropdownMenuItem(text = { Text(if (b.b("protected")) "Unprotect" else "Protect") }, onClick = { menu = false; target = "protect" to b })
                            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; target = "delete" to b })
                        }
                    }
                },
            )
            Divider()
        }
    }
    if (backupNow) BackupNowDialog(node, vmid, { backupNow = false }) { h.refresh() }
    target?.let { (what, b) ->
        val volid = b.str("volid")
        val storage = b.str("storage")
        when (what) {
            "restore" -> ConfirmDialog("Restore backup", "Restore $volid over guest $vmid? The guest must be stopped and its current disks will be replaced.",
                "Restore", true, { target = null }) {
                actions.run("Restore $vmid") {
                    if (type == "qemu") Session.api.post("/nodes/$node/qemu", mapOf("vmid" to vmid, "archive" to volid, "force" to 1))
                    else Session.api.post("/nodes/$node/lxc", mapOf("vmid" to vmid, "ostemplate" to volid, "restore" to 1, "force" to 1))
                }
            }
            "protect" -> {
                target = null
                actions.run("Update backup", { h.refresh() }) {
                    Session.api.put("/nodes/$node/storage/$storage/content/$volid", mapOf("protected" to !b.b("protected")))
                }
            }
            else -> ConfirmDialog("Delete backup", "Delete $volid?", "Delete", true, { target = null }) {
                actions.run("Delete backup", { h.refresh() }) { Session.api.delete("/nodes/$node/storage/$storage/content/$volid") }
            }
        }
    }
}

@Composable
fun BackupNowDialog(node: String, vmid: Int, onDismiss: () -> Unit, onDone: () -> Unit = {}) {
    val actions = LocalActions.current
    val storages = rememberLoad(node, "backup-storages") {
        Session.api.get("/nodes/$node/storage", mapOf("content" to "backup", "enabled" to 1)).objList.map { it.str("storage") }
    }
    val list = storages.data
    if (list == null) {
        if (storages.error != null) { actions.toast("No backup storage: ${storages.error?.message}"); onDismiss() }
        return
    }
    if (list.isEmpty()) { actions.toast("No storage with backup content on $node"); onDismiss(); return }
    FormDialog("Backup $vmid", listOf(
        Field("storage", "Storage", list.first(), FieldType.CHOICE, list),
        Field("mode", "Mode", "snapshot", FieldType.CHOICE, listOf("snapshot", "suspend", "stop")),
        Field("compress", "Compression", "zstd", FieldType.CHOICE, listOf("zstd", "lzo", "gzip", "0")),
        Field("notes", "Notes", "{{guestname}}"),
        Field("protected", "Protected", "0", FieldType.BOOL),
    ), "Backup", onDismiss = onDismiss) { v ->
        actions.run("Backup $vmid", onDone) {
            Session.api.post("/nodes/$node/vzdump", mapOf(
                "vmid" to vmid, "storage" to v["storage"], "mode" to v["mode"], "compress" to v["compress"],
                "notes-template" to v["notes"]?.ifBlank { null }, "protected" to v["protected"],
            ))
        }
    }
}

@Composable
private fun MigrateDialog(node: String, type: String, vmid: Int, running: Boolean, onDismiss: () -> Unit, onDone: () -> Unit) {
    val actions = LocalActions.current
    val nodes = rememberLoad("nodes-online") {
        Session.api.get("/nodes").objList.filter { it.s("status") == "online" }.map { it.str("node") }.sorted()
    }
    val targets = nodes.data?.filter { it != node } ?: return
    if (targets.isEmpty()) { actions.toast("No other online node to migrate to"); onDismiss(); return }
    FormDialog("Migrate $vmid", buildList {
        add(Field("target", "Target node", targets.first(), FieldType.CHOICE, targets))
        if (type == "qemu") {
            add(Field("online", "Online (live) migration", if (running) "1" else "0", FieldType.BOOL))
            add(Field("local", "With local disks", "0", FieldType.BOOL))
            add(Field("targetstorage", "Target storage (optional)"))
        } else {
            add(Field("restart", "Restart mode (for running CT)", if (running) "1" else "0", FieldType.BOOL))
            add(Field("targetstorage", "Target storage (optional)"))
        }
    }, "Migrate", onDismiss = onDismiss) { v ->
        actions.run("Migrate $vmid → ${v["target"]}", onDone) {
            Session.api.post("/nodes/$node/$type/$vmid/migrate", buildMap {
                put("target", v["target"])
                if (type == "qemu") {
                    if (v["online"] == "1") put("online", 1)
                    if (v["local"] == "1") put("with-local-disks", 1)
                } else if (v["restart"] == "1") put("restart", 1)
                v["targetstorage"]?.takeIf { it.isNotBlank() }?.let { put(if (type == "qemu") "targetstorage" else "target-storage", it) }
            })
        }
    }
}

@Composable
private fun CloneDialog(node: String, type: String, vmid: Int, name: String, onDismiss: () -> Unit) {
    val actions = LocalActions.current
    val info = rememberLoad("clone-info", node) {
        Session.api.get("/cluster/nextid").asStr to Session.api.get("/nodes").objList.filter { it.s("status") == "online" }.map { it.str("node") }.sorted()
    }
    val (nextId, nodes) = info.data ?: return
    FormDialog("Clone $vmid", listOf(
        Field("newid", "New ID", nextId ?: "", FieldType.NUMBER),
        Field("name", if (type == "qemu") "Name" else "Hostname", "$name-clone"),
        Field("target", "Target node", node, FieldType.CHOICE, nodes),
        Field("full", "Full clone", "1", FieldType.BOOL),
        Field("storage", "Target storage (full clone, optional)"),
        Field("description", "Description"),
    ), "Clone", onDismiss = onDismiss) { v ->
        actions.run("Clone $vmid → ${v["newid"]}") {
            Session.api.post("/nodes/$node/$type/$vmid/clone", mapOf(
                "newid" to v["newid"],
                (if (type == "qemu") "name" else "hostname") to v["name"]?.ifBlank { null },
                "target" to v["target"]?.takeIf { it != node },
                "full" to v["full"],
                "storage" to v["storage"]?.ifBlank { null },
                "description" to v["description"]?.ifBlank { null },
            ))
        }
    }
}

