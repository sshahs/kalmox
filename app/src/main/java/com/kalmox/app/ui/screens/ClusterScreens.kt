package com.kalmox.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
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
import com.kalmox.app.ui.components.SectionCard
import com.kalmox.app.ui.components.StatusDot
import com.kalmox.app.ui.components.UsageBar
import com.kalmox.app.ui.components.fmtBytes
import com.kalmox.app.ui.components.fmtDuration
import com.kalmox.app.ui.components.fmtRate
import com.kalmox.app.ui.components.fmtTime
import com.kalmox.app.ui.components.ratio
import com.kalmox.app.ui.components.rememberLoad
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

@Composable
private fun MenuItems(vararg items: Pair<String, () -> Unit>, onDismiss: () -> Unit) {
    items.forEach { (label, onClick) -> DropdownMenuItem(text = { Text(label) }, onClick = { onDismiss(); onClick() }) }
}

@Composable
private fun RowMenu(content: @Composable (dismiss: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, null) }
        DropdownMenu(open, { open = false }) { content { open = false } }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp))
}

private suspend fun onlineNodes(): List<String> =
    Session.api.get("/nodes").objList.filter { it.s("status") == "online" }.map { it.str("node") }.sorted()

// ---------------------------------------------------------------- HA

private class HaData(val status: List<JsonObject>, val resources: List<JsonObject>, val groups: List<JsonObject>, val rules: List<JsonObject>)

@Composable
fun HaScreen() {
    val actions = LocalActions.current
    var add by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Pair<String, JsonObject>?>(null) }
    val h = rememberLoad("ha", autoRefresh = true) {
        val api = Session.api
        HaData(
            api.get("/cluster/ha/status/current").objList,
            api.get("/cluster/ha/resources").objList.sortedBy { it.s("sid") },
            runCatching { api.get("/cluster/ha/groups").objList }.getOrDefault(emptyList()),
            runCatching { api.get("/cluster/ha/rules").objList }.getOrDefault(emptyList()),
        )
    }
    val nodes = rememberLoad("ha-nodes") { onlineNodes() }
    Screen("High availability", fab = { FloatingActionButton({ add = true }) { Icon(Icons.Default.Add, "Add") } }) { pad ->
        Column(Modifier.padding(pad)) {
            LoadList(h) { d ->
                item { SectionTitle("Status") }
                items(d.status.filter { it.s("type") != "service" }, key = { "st-" + it.str("id") }) { s ->
                    ListRow(s.str("id"), s.str("status"), leading = { StatusDot(if (s.str("status").contains("active") || s.str("status") == "OK") "ok" else s.s("status")) })
                }
                item { SectionTitle("Resources") }
                if (d.resources.isEmpty()) item { EmptyBox("No HA resources") }
                items(d.resources, key = { it.str("sid") }) { r ->
                    val sid = r.str("sid")
                    val st = d.status.firstOrNull { it.s("sid") == sid }
                    ListRow(
                        title = sid,
                        subtitle = listOfNotNull(
                            "requested: ${r.str("state", "started")}",
                            st?.let { "current: ${it.str("state")} on ${it.str("node")}" },
                            r.s("group")?.let { "group $it" },
                            "restart ${r.str("max_restart", "1")} / relocate ${r.str("max_relocate", "1")}",
                            r.s("comment"),
                        ).joinToString(" · "),
                        leading = { StatusDot(st?.s("state") ?: r.s("state")) },
                        trailing = {
                            RowMenu { dismiss ->
                                MenuItems(
                                    "Set state" to { target = "state" to r },
                                    "Migrate (live)" to { target = "migrate" to r },
                                    "Relocate (restart)" to { target = "relocate" to r },
                                    "Remove" to { target = "remove" to r },
                                    onDismiss = dismiss,
                                )
                            }
                        },
                    )
                    Divider()
                }
                if (d.groups.isNotEmpty()) {
                    item { SectionTitle("Groups") }
                    items(d.groups, key = { "g-" + it.str("group") }) { g ->
                        ListRow(g.str("group"), "nodes: ${g.str("nodes")}${if (g.b("restricted")) " · restricted" else ""}${if (g.b("nofailback")) " · nofailback" else ""}")
                        Divider()
                    }
                }
                if (d.rules.isNotEmpty()) {
                    item { SectionTitle("Rules") }
                    items(d.rules, key = { "r-" + it.str("rule") }) { r ->
                        ListRow(r.str("rule"), "${r.str("type")} · ${r.str("resources")}${r.s("nodes")?.let { " · nodes $it" } ?: ""}${if (r.b("disable")) " · disabled" else ""}")
                        Divider()
                    }
                }
            }
        }
    }
    if (add) FormDialog("Add HA resource", listOf(
        Field("sid", "Resource ID", hint = "vm:100 or ct:101"),
        Field("state", "State", "started", FieldType.CHOICE, listOf("started", "stopped", "disabled", "ignored")),
        Field("max_restart", "Max restarts", "1", FieldType.NUMBER),
        Field("max_relocate", "Max relocations", "1", FieldType.NUMBER),
        Field("comment", "Comment"),
    ), "Add", onDismiss = { add = false }) { v ->
        actions.run("Add ${v["sid"]}", { h.refresh() }) {
            Session.api.post("/cluster/ha/resources", mapOf("sid" to v["sid"], "state" to v["state"], "max_restart" to v["max_restart"],
                "max_relocate" to v["max_relocate"], "comment" to v["comment"]?.ifBlank { null }))
        }
    }
    target?.let { (what, r) ->
        val sid = r.str("sid")
        val close = { target = null }
        when (what) {
            "state" -> FormDialog("State of $sid", listOf(Field("state", "State", r.str("state", "started"), FieldType.CHOICE,
                listOf("started", "stopped", "disabled", "ignored"))), "Set", onDismiss = close) { v ->
                actions.run("Set $sid ${v["state"]}", { h.refresh() }) { Session.api.put("/cluster/ha/resources/$sid", mapOf("state" to v["state"])) }
            }
            "migrate", "relocate" -> {
                val list = nodes.data ?: emptyList()
                FormDialog("${what.replaceFirstChar { it.uppercase() }} $sid", listOf(Field("node", "Target node", list.firstOrNull() ?: "", FieldType.CHOICE, list)),
                    "Go", onDismiss = close) { v ->
                    actions.run("HA $what $sid", { h.refresh() }) { Session.api.post("/cluster/ha/resources/$sid/$what", mapOf("node" to v["node"])) }
                }
            }
            else -> ConfirmDialog("Remove $sid", "Remove $sid from HA management?", "Remove", true, close) {
                actions.run("Remove $sid", { h.refresh() }) { Session.api.delete("/cluster/ha/resources/$sid") }
            }
        }
    }
}

// ---------------------------------------------------------------- Backup jobs

private val jobInternalKeys = setOf("id", "type", "schedule", "enabled", "next-run", "comment", "node", "starttime", "dow", "repeat-missed")

@Composable
fun BackupJobsScreen() {
    val actions = LocalActions.current
    var add by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Pair<String, JsonObject>?>(null) }
    val h = rememberLoad("backupjobs") {
        Session.api.get("/cluster/backup").objList to
            runCatching { Session.api.get("/cluster/backup-info/not-backed-up").objList }.getOrDefault(emptyList())
    }
    val storages = rememberLoad("backup-storages-all") {
        Session.api.get("/storage", mapOf("type" to null)).objList.filter { it.str("content").contains("backup") }.map { it.str("storage") }
    }

    fun runNow(job: JsonObject) {
        actions.run("Backup job ${job.str("id")}") {
            val params = job.filterKeys { it !in jobInternalKeys }.mapValues { it.value.asStr }
            val guests = Session.api.get("/cluster/resources", mapOf("type" to "vm")).objList
            val nodes = job.s("node")?.let { listOf(it) } ?: onlineNodes()
            var last: kotlinx.serialization.json.JsonElement? = null
            if (job.s("vmid") != null) {
                val ids = job.str("vmid").split(',').map { it.trim() }
                guests.filter { it.str("vmid") in ids }.groupBy { it.str("node") }.forEach { (node, gs) ->
                    if (node in nodes) last = Session.api.post("/nodes/$node/vzdump", params + ("vmid" to gs.joinToString(",") { it.str("vmid") }))
                }
            } else {
                nodes.forEach { node -> last = Session.api.post("/nodes/$node/vzdump", params) }
            }
            last
        }
    }

    Screen("Backup jobs", fab = { FloatingActionButton({ add = true }) { Icon(Icons.Default.Add, "Add") } }) { pad ->
        Column(Modifier.padding(pad)) {
            LoadList(h) { (jobs, notBacked) ->
                if (notBacked.isNotEmpty()) item {
                    SectionCard("Guests without backup job (${notBacked.size})") {
                        Text(notBacked.joinToString(", ") { "${it.str("vmid")} ${it.str("name")}".trim() }, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (jobs.isEmpty()) item { EmptyBox("No backup jobs") }
                items(jobs, key = { it.str("id") }) { j ->
                    ListRow(
                        title = j.s("comment")?.takeIf { it.isNotBlank() } ?: j.str("id"),
                        subtitle = listOfNotNull(
                            "schedule ${j.s("schedule") ?: "${j.str("dow")} ${j.str("starttime")}"}",
                            "→ ${j.str("storage")}",
                            when {
                                j.b("all") -> "all guests" + (j.s("exclude")?.let { " except $it" } ?: "")
                                j.s("pool") != null -> "pool ${j.str("pool")}"
                                else -> "guests ${j.str("vmid")}"
                            },
                            j.s("node")?.let { "node $it" },
                            "mode ${j.str("mode", "snapshot")}",
                            j.l("next-run")?.let { "next ${fmtTime(it, "MM-dd HH:mm")}" },
                        ).joinToString(" · "),
                        leading = { Switch(j.b("enabled") || !j.containsKey("enabled"), { en ->
                            actions.run(if (en) "Enable job" else "Disable job", { h.refresh() }) {
                                Session.api.put("/cluster/backup/${j.str("id")}", mapOf("enabled" to en))
                            }
                        }) },
                        trailing = {
                            RowMenu { dismiss ->
                                MenuItems(
                                    "Run now" to { target = "run" to j },
                                    "Details" to { target = "details" to j },
                                    "Delete" to { target = "delete" to j },
                                    onDismiss = dismiss,
                                )
                            }
                        },
                    )
                    Divider()
                }
            }
        }
    }
    if (add) {
        val st = storages.data ?: emptyList()
        FormDialog("Create backup job", listOf(
            Field("storage", "Storage", st.firstOrNull() ?: "", FieldType.CHOICE, st),
            Field("schedule", "Schedule", "21:00", hint = "e.g. 21:00, sat 02:00, daily, */6:00"),
            Field("selection", "Guests (blank = all)", hint = "100,101,102"),
            Field("mode", "Mode", "snapshot", FieldType.CHOICE, listOf("snapshot", "suspend", "stop")),
            Field("compress", "Compression", "zstd", FieldType.CHOICE, listOf("zstd", "lzo", "gzip", "0")),
            Field("keep", "Keep last (prune)", "7", FieldType.NUMBER),
            Field("comment", "Comment"),
            Field("enabled", "Enabled", "1", FieldType.BOOL),
        ), "Create", onDismiss = { add = false }) { v ->
            actions.run("Create backup job", { h.refresh() }) {
                Session.api.post("/cluster/backup", buildMap {
                    put("storage", v["storage"]); put("schedule", v["schedule"]); put("mode", v["mode"]); put("compress", v["compress"])
                    put("enabled", v["enabled"])
                    val sel = v["selection"].orEmpty().trim()
                    if (sel.isEmpty()) put("all", 1) else put("vmid", sel)
                    v["keep"]?.takeIf { it.isNotBlank() }?.let { put("prune-backups", "keep-last=$it") }
                    v["comment"]?.takeIf { it.isNotBlank() }?.let { put("comment", it) }
                })
            }
        }
    }
    target?.let { (what, j) ->
        val close = { target = null }
        when (what) {
            "run" -> ConfirmDialog("Run now", "Start backup job ${j.str("id")} now?", "Run", onDismiss = close) { runNow(j) }
            "details" -> AlertDialog(close, confirmButton = { TextButton(close) { Text("Close") } }, title = { Text(j.str("id")) },
                text = { Column { j.entries.sortedBy { it.key }.forEach { KV(it.key, it.value.asStr, mono = true) } } })
            else -> ConfirmDialog("Delete job", "Delete backup job ${j.str("id")}?", "Delete", true, close) {
                actions.run("Delete job", { h.refresh() }) { Session.api.delete("/cluster/backup/${j.str("id")}") }
            }
        }
    }
}

// ---------------------------------------------------------------- Replication

@Composable
fun ReplicationScreen() {
    val actions = LocalActions.current
    var add by remember { mutableStateOf(false) }
    var del by remember { mutableStateOf<String?>(null) }
    val h = rememberLoad("replication", autoRefresh = true) {
        val jobs = Session.api.get("/cluster/replication").objList
        val status = onlineNodes().flatMap { n ->
            runCatching { Session.api.get("/nodes/$n/replication").objList.map { n to it } }.getOrDefault(emptyList())
        }
        jobs to status
    }
    val nodes = rememberLoad("repl-nodes") { onlineNodes() }
    Screen("Replication", fab = { FloatingActionButton({ add = true }) { Icon(Icons.Default.Add, "Add") } }) { pad ->
        Column(Modifier.padding(pad)) {
            LoadList(h) { (jobs, status) ->
                if (jobs.isEmpty()) item { EmptyBox("No replication jobs") }
                items(jobs, key = { it.str("id") }) { j ->
                    val id = j.str("id")
                    val st = status.firstOrNull { it.second.s("id") == id }
                    val s = st?.second
                    ListRow(
                        title = "$id → ${j.str("target")}",
                        subtitle = listOfNotNull(
                            "schedule ${j.str("schedule", "*/15")}",
                            s?.l("last_sync")?.let { "last ${fmtTime(it, "MM-dd HH:mm")}" },
                            s?.l("next_sync")?.let { "next ${fmtTime(it, "MM-dd HH:mm")}" },
                            s?.l("duration")?.let { "took ${fmtDuration(it)}" },
                            s?.s("error")?.let { "error: $it" },
                            if (j.b("disable")) "disabled" else null,
                            j.s("rate")?.let { "rate $it MB/s" },
                        ).joinToString(" · "),
                        leading = { StatusDot(if (j.b("disable")) "disabled" else if (s?.s("error") != null || (s?.l("fail_count") ?: 0) > 0) "error" else "ok") },
                        trailing = {
                            RowMenu { dismiss ->
                                MenuItems(
                                    "Schedule now" to {
                                        st?.let { (node, _) -> actions.run("Replicate $id", { h.refresh() }) { Session.api.post("/nodes/$node/replication/$id/schedule_now") } }
                                            ?: actions.toast("Source node unknown")
                                    },
                                    (if (j.b("disable")) "Enable" else "Disable") to {
                                        actions.run("Update $id", { h.refresh() }) {
                                            Session.api.put("/cluster/replication/$id", if (j.b("disable")) mapOf("delete" to "disable") else mapOf("disable" to 1))
                                        }
                                    },
                                    "Delete" to { del = id },
                                    onDismiss = dismiss,
                                )
                            }
                        },
                    )
                    Divider()
                }
            }
        }
    }
    if (add) {
        val list = nodes.data ?: emptyList()
        FormDialog("Create replication job", listOf(
            Field("guest", "Guest ID", type = FieldType.NUMBER),
            Field("jobnum", "Job number", "0", FieldType.NUMBER),
            Field("target", "Target node", list.firstOrNull() ?: "", FieldType.CHOICE, list),
            Field("schedule", "Schedule", "*/15"),
            Field("rate", "Rate limit MB/s (optional)", type = FieldType.NUMBER),
            Field("comment", "Comment"),
        ), "Create", onDismiss = { add = false }) { v ->
            actions.run("Create replication", { h.refresh() }) {
                Session.api.post("/cluster/replication", mapOf("id" to "${v["guest"]}-${v["jobnum"]}", "type" to "local", "target" to v["target"],
                    "schedule" to v["schedule"], "rate" to v["rate"]?.ifBlank { null }, "comment" to v["comment"]?.ifBlank { null }))
            }
        }
    }
    del?.let { id ->
        ConfirmDialog("Delete $id", "Delete replication job $id?", "Delete", true, { del = null }) {
            actions.run("Delete $id", { h.refresh() }) { Session.api.delete("/cluster/replication/$id") }
        }
    }
}

// ---------------------------------------------------------------- Pools

@Composable
fun PoolsScreen() {
    val nav = LocalNav.current
    val actions = LocalActions.current
    var add by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Pair<String, String>?>(null) }
    val h = rememberLoad("pools") { Session.api.get("/pools").objList.sortedBy { it.s("poolid") } }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Screen("Pools", fab = { FloatingActionButton({ add = true }) { Icon(Icons.Default.Add, "Add") } }) { pad ->
        Column(Modifier.padding(pad)) {
            LoadList(h) { pools ->
                if (pools.isEmpty()) item { EmptyBox("No pools") }
                items(pools, key = { it.str("poolid") }) { p ->
                    val id = p.str("poolid")
                    ListRow(id, p.s("comment"), onClick = { open = if (open == id) null else id },
                        trailing = {
                            RowMenu { dismiss ->
                                MenuItems("Add guests" to { target = "addvm" to id }, "Add storage" to { target = "addst" to id },
                                    "Delete" to { target = "delete" to id }, onDismiss = dismiss)
                            }
                        },
                        bottom = {
                            if (open == id) {
                                val m = rememberLoad(id, "members") { Session.api.get("/pools/$id").obj.a("members").map { it.obj } }
                                Column(Modifier.padding(start = 12.dp, top = 6.dp)) {
                                    val list = m.data
                                    if (list == null) Text("Loading…") else if (list.isEmpty()) Text("No members", style = MaterialTheme.typography.bodySmall)
                                    list?.forEach { mem ->
                                        val t = mem.str("type")
                                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                            StatusDot(mem.s("status")); Spacer(Modifier.width(8.dp))
                                            Text(if (t == "storage") "storage ${mem.str("storage")} (${mem.str("node")})" else "${mem.str("vmid")} ${mem.str("name")} (${mem.str("node")})",
                                                modifier = Modifier.weight(1f).let { mod ->
                                                    if (t == "qemu" || t == "lxc") mod.then(Modifier.padding(0.dp)) else mod
                                                }, style = MaterialTheme.typography.bodyMedium)
                                            if (t == "qemu" || t == "lxc") TextButton({ nav.navigate(Routes.guest(mem.str("node"), t, mem.str("vmid"))) }) { Text("Open") }
                                            TextButton({
                                                actions.run("Remove from pool", { m.refresh() }) {
                                                    Session.api.put("/pools/$id", buildMap {
                                                        if (t == "storage") put("storage", mem.str("storage")) else put("vms", mem.str("vmid"))
                                                        put("delete", 1)
                                                    })
                                                }
                                            }) { Text("Remove") }
                                        }
                                    }
                                }
                            }
                        })
                    Divider()
                }
            }
        }
    }
    if (add) FormDialog("Create pool", listOf(Field("poolid", "Name"), Field("comment", "Comment")), "Create", onDismiss = { add = false }) { v ->
        actions.run("Create pool", { h.refresh() }) { Session.api.post("/pools", mapOf("poolid" to v["poolid"], "comment" to v["comment"]?.ifBlank { null })) }
    }
    target?.let { (what, id) ->
        val close = { target = null }
        when (what) {
            "addvm" -> FormDialog("Add guests to $id", listOf(Field("vms", "Guest IDs", hint = "100,101")), "Add", onDismiss = close) { v ->
                actions.run("Add to pool", { open = null; h.refresh() }) { Session.api.put("/pools/$id", mapOf("vms" to v["vms"])) }
            }
            "addst" -> FormDialog("Add storage to $id", listOf(Field("storage", "Storage IDs", hint = "local-lvm")), "Add", onDismiss = close) { v ->
                actions.run("Add to pool", { open = null; h.refresh() }) { Session.api.put("/pools/$id", mapOf("storage" to v["storage"])) }
            }
            else -> ConfirmDialog("Delete pool", "Delete pool $id? It must be empty.", "Delete", true, close) {
                actions.run("Delete pool", { h.refresh() }) { Session.api.delete("/pools/$id") }
            }
        }
    }
}

// ---------------------------------------------------------------- Access

@Composable
fun AccessScreen() {
    var tab by rememberSaveable { mutableStateOf(0) }
    val tabs = listOf("Users", "Groups", "Permissions", "Roles", "Realms")
    Screen("Users & permissions") { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            PrimaryScrollableTabRow(tab, edgePadding = 8.dp) { tabs.forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) } }
            when (tab) {
                0 -> UsersTab()
                1 -> GroupsTab()
                2 -> AclTab()
                3 -> RolesTab()
                4 -> RealmsTab()
            }
        }
    }
}

@Composable
private fun UsersTab() {
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    var add by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Pair<String, JsonObject>?>(null) }
    var secret by remember { mutableStateOf<Pair<String, String>?>(null) }
    val h = rememberLoad("users") { Session.api.get("/access/users", mapOf("full" to 1)).objList.sortedBy { it.s("userid") } }
    Box(Modifier.fillMaxSize()) {
        LoadList(h) { users ->
            items(users, key = { it.str("userid") }) { u ->
                val uid = u.str("userid")
                val tokens = u.a("tokens").map { it.obj }
                ListRow(
                    title = uid,
                    subtitle = listOfNotNull(
                        listOfNotNull(u.s("firstname"), u.s("lastname")).joinToString(" ").ifBlank { null },
                        u.s("email"), u.s("groups")?.let { "groups: $it" },
                        u.l("expire")?.takeIf { it > 0 }?.let { "expires ${fmtTime(it, "yyyy-MM-dd")}" },
                        if (tokens.isNotEmpty()) "tokens: ${tokens.joinToString { it.str("tokenid") }}" else null,
                        u.s("comment"),
                    ).joinToString(" · "),
                    leading = { Switch(u.b("enable") || !u.containsKey("enable"), { en ->
                        actions.run(if (en) "Enable $uid" else "Disable $uid", { h.refresh() }) { Session.api.put("/access/users/$uid", mapOf("enable" to en)) }
                    }) },
                    trailing = {
                        RowMenu { dismiss ->
                            val items = mutableListOf<Pair<String, () -> Unit>>(
                                "Change password" to { target = "password" to u },
                                "Edit" to { target = "edit" to u },
                                "Add API token" to { target = "token" to u },
                            )
                            tokens.forEach { t -> items.add("Delete token ${t.str("tokenid")}" to { target = "deltoken:${t.str("tokenid")}" to u }) }
                            items.add("Delete user" to { target = "delete" to u })
                            MenuItems(*items.toTypedArray(), onDismiss = dismiss)
                        }
                    },
                )
                Divider()
            }
        }
        FloatingActionButton({ add = true }, Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Default.Add, "Add user") }
    }
    if (add) FormDialog("Create user", listOf(
        Field("userid", "User ID", hint = "alice@pve"),
        Field("password", "Password (pve realm)", type = FieldType.PASSWORD),
        Field("groups", "Groups (comma separated)"),
        Field("email", "Email"),
        Field("firstname", "First name"),
        Field("lastname", "Last name"),
        Field("comment", "Comment"),
    ), "Create", onDismiss = { add = false }) { v ->
        actions.run("Create user", { h.refresh() }) {
            Session.api.post("/access/users", v.filterValues { it.isNotBlank() })
        }
    }
    target?.let { (what, u) ->
        val uid = u.str("userid")
        val close = { target = null }
        when {
            what == "password" -> FormDialog("Password for $uid", listOf(Field("pw", "New password", type = FieldType.PASSWORD)), "Change", onDismiss = close) { v ->
                actions.run("Change password") {
                    val own = Session.client?.profile?.password?.takeIf { it.isNotEmpty() }
                    Session.api.put("/access/password", mapOf("userid" to uid, "password" to v["pw"], "confirmation-password" to own))
                }
            }
            what == "edit" -> FormDialog("Edit $uid", listOf(
                Field("groups", "Groups", u.str("groups")), Field("email", "Email", u.str("email")),
                Field("firstname", "First name", u.str("firstname")), Field("lastname", "Last name", u.str("lastname")),
                Field("comment", "Comment", u.str("comment")),
            ), "Save", onDismiss = close) { v ->
                actions.run("Update $uid", { h.refresh() }) { Session.api.put("/access/users/$uid", v) }
            }
            what == "token" -> FormDialog("New API token for $uid", listOf(
                Field("tokenid", "Token ID"), Field("privsep", "Privilege separation", "1", FieldType.BOOL), Field("comment", "Comment"),
            ), "Create", onDismiss = close) { v ->
                scope.launch {
                    try {
                        val r = Session.api.post("/access/users/$uid/token/${v["tokenid"]}", mapOf("privsep" to v["privsep"], "comment" to v["comment"]?.ifBlank { null })).obj
                        secret = r.str("full-tokenid") to r.str("value")
                        h.refresh()
                    } catch (e: Exception) { actions.toast("Token creation failed: ${e.message}") }
                }
            }
            what.startsWith("deltoken:") -> {
                val tid = what.substringAfter(':')
                ConfirmDialog("Delete token", "Delete token $uid!$tid?", "Delete", true, close) {
                    actions.run("Delete token", { h.refresh() }) { Session.api.delete("/access/users/$uid/token/$tid") }
                }
            }
            else -> ConfirmDialog("Delete user", "Delete $uid?", "Delete", true, close) {
                actions.run("Delete $uid", { h.refresh() }) { Session.api.delete("/access/users/$uid") }
            }
        }
    }
    secret?.let { (id, value) ->
        AlertDialog({ secret = null }, confirmButton = { TextButton({ secret = null }) { Text("Done") } }, title = { Text("Token created") },
            text = {
                SelectionContainer {
                    Column {
                        Text("Copy the secret now; it will not be shown again.")
                        Spacer(Modifier.width(8.dp))
                        KV("Token", id, mono = true)
                        KV("Secret", value, mono = true)
                    }
                }
            })
    }
}

@Composable
private fun GroupsTab() {
    val actions = LocalActions.current
    var add by remember { mutableStateOf(false) }
    var del by remember { mutableStateOf<String?>(null) }
    val h = rememberLoad("groups") { Session.api.get("/access/groups").objList }
    Box(Modifier.fillMaxSize()) {
        LoadList(h) { groups ->
            if (groups.isEmpty()) item { EmptyBox("No groups") }
            items(groups, key = { it.str("groupid") }) { g ->
                ListRow(g.str("groupid"), listOfNotNull(g.s("users")?.let { "members: $it" }, g.s("comment")).joinToString(" · "),
                    trailing = { RowMenu { d -> MenuItems("Delete" to { del = g.str("groupid") }, onDismiss = d) } })
                Divider()
            }
        }
        FloatingActionButton({ add = true }, Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Default.Add, "Add") }
    }
    if (add) FormDialog("Create group", listOf(Field("groupid", "Name"), Field("comment", "Comment")), "Create", onDismiss = { add = false }) { v ->
        actions.run("Create group", { h.refresh() }) { Session.api.post("/access/groups", v.filterValues { it.isNotBlank() }) }
    }
    del?.let { g -> ConfirmDialog("Delete group", "Delete $g?", "Delete", true, { del = null }) {
        actions.run("Delete group", { h.refresh() }) { Session.api.delete("/access/groups/$g") }
    } }
}

@Composable
private fun AclTab() {
    val actions = LocalActions.current
    var add by remember { mutableStateOf(false) }
    val h = rememberLoad("acl") { Session.api.get("/access/acl").objList.sortedBy { it.s("path") } }
    val roles = rememberLoad("roles-names") { Session.api.get("/access/roles").objList.map { it.str("roleid") }.sorted() }
    Box(Modifier.fillMaxSize()) {
        LoadList(h) { acl ->
            if (acl.isEmpty()) item { EmptyBox("No permissions") }
            items(acl, key = { it.str("path") + it.str("ugid") + it.str("roleid") + it.str("type") }) { a ->
                ListRow(a.str("path"), "${a.str("type")} ${a.str("ugid")} · ${a.str("roleid")}${if (a.b("propagate")) " · propagate" else ""}",
                    trailing = { RowMenu { d -> MenuItems("Remove" to {
                        val key = when (a.s("type")) { "group" -> "groups"; "token" -> "tokens"; else -> "users" }
                        actions.run("Remove permission", { h.refresh() }) {
                            Session.api.put("/access/acl", mapOf("path" to a.str("path"), "roles" to a.str("roleid"), key to a.str("ugid"), "delete" to 1))
                        }
                    }, onDismiss = d) } })
                Divider()
            }
        }
        FloatingActionButton({ add = true }, Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Default.Add, "Add") }
    }
    if (add) {
        val r = roles.data ?: emptyList()
        FormDialog("Add permission", listOf(
            Field("path", "Path", "/", hint = "/, /vms/100, /storage/local, /pool/x"),
            Field("kind", "Type", "users", FieldType.CHOICE, listOf("users", "groups", "tokens")),
            Field("ugid", "User / group / token", hint = "alice@pve, admins, root@pam!kalmox"),
            Field("roles", "Role", r.firstOrNull { it == "PVEAuditor" } ?: r.firstOrNull() ?: "", FieldType.CHOICE, r),
            Field("propagate", "Propagate", "1", FieldType.BOOL),
        ), "Add", onDismiss = { add = false }) { v ->
            actions.run("Add permission", { h.refresh() }) {
                Session.api.put("/access/acl", mapOf("path" to v["path"], "roles" to v["roles"], v["kind"]!! to v["ugid"], "propagate" to v["propagate"]))
            }
        }
    }
}

@Composable
private fun RolesTab() {
    val h = rememberLoad("roles") { Session.api.get("/access/roles").objList.sortedBy { it.s("roleid") } }
    LoadList(h) { roles ->
        items(roles, key = { it.str("roleid") }) { r ->
            ListRow(r.str("roleid") + if (r.b("special")) " (built-in)" else "", r.str("privs").replace(",", ", "))
            Divider()
        }
    }
}

@Composable
private fun RealmsTab() {
    val actions = LocalActions.current
    val h = rememberLoad("realms") { Session.api.get("/access/domains").objList }
    LoadList(h) { realms ->
        items(realms, key = { it.str("realm") }) { r ->
            val syncable = r.s("type") in setOf("ldap", "ad", "openid")
            ListRow(r.str("realm"), listOfNotNull(r.s("type"), r.s("comment"), r.s("tfa")?.let { "TFA: $it" }).joinToString(" · "),
                trailing = {
                    if (syncable && r.s("type") != "openid") TextButton({
                        actions.run("Sync ${r.str("realm")}") { Session.api.post("/access/domains/${r.str("realm")}/sync", mapOf("scope" to "both")) }
                    }) { Text("Sync") }
                })
            Divider()
        }
    }
}

// ---------------------------------------------------------------- Cluster log

@Composable
fun ClusterLogScreen() {
    val h = rememberLoad("clusterlog", autoRefresh = true) { Session.api.get("/cluster/log", mapOf("max" to 300)).objList.sortedByDescending { it.l("time") } }
    Screen("Cluster log") { pad ->
        Column(Modifier.padding(pad)) {
            LoadList(h) { list ->
                items(list) { e ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp)) {
                        Row {
                            Text("${fmtTime(e.l("time"), "MM-dd HH:mm:ss")} · ${e.str("node")} · ${e.str("tag")}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            val pri = e.l("pri") ?: 6
                            if (pri <= 3) Chip("error", MaterialTheme.colorScheme.error) else if (pri == 4L) Chip("warning", MaterialTheme.colorScheme.tertiary)
                        }
                        MonoText(e.str("msg"))
                    }
                    Divider()
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Ceph

private class CephData(
    val node: String,
    val status: JsonObject,
    val pools: List<JsonObject>,
    val osds: List<JsonObject>,
    val mons: List<JsonObject>,
    val flags: List<JsonObject>,
)

private fun flattenOsd(o: JsonObject, host: String?, out: MutableList<JsonObject>) {
    val h = if (o.s("type") == "host") o.s("name") else host
    if (o.s("type") == "osd") out.add(JsonObject(o + ("host" to kotlinx.serialization.json.JsonPrimitive(h ?: ""))))
    o.a("children").forEach { flattenOsd(it.obj, h, out) }
}

@Composable
fun CephScreen() {
    val actions = LocalActions.current
    val h = rememberLoad("ceph", autoRefresh = true) {
        val api = Session.api
        val node = onlineNodes().first()
        val osds = mutableListOf<JsonObject>()
        runCatching { flattenOsd(api.get("/nodes/$node/ceph/osd").obj.o("root"), null, osds) }
        CephData(
            node,
            api.get("/nodes/$node/ceph/status").obj,
            runCatching { api.get("/nodes/$node/ceph/pool").objList }.getOrDefault(emptyList()),
            osds.sortedBy { it.l("id") },
            runCatching { api.get("/nodes/$node/ceph/mon").objList }.getOrDefault(emptyList()),
            runCatching { api.get("/cluster/ceph/flags").objList }.getOrDefault(emptyList()),
        )
    }
    Screen("Ceph") { pad ->
        Column(Modifier.padding(pad)) {
            LoadColumn(h) { d ->
                val s = d.status
                val health = s.o("health")
                SectionCard("Health") {
                    Row { StatusDot(health.s("status")); Spacer(Modifier.width(8.dp)); Text(health.str("status")) }
                    health.o("checks").entries.forEach { (k, v) ->
                        KV(k, "${v.obj.str("severity")}: ${v.obj.o("summary").str("message")}")
                    }
                }
                val pg = s.o("pgmap")
                val osdmap = s.o("osdmap").let { if (it.containsKey("osdmap")) it.o("osdmap") else it }
                SectionCard("Cluster") {
                    KV("OSDs", "${osdmap.l("num_osds") ?: 0} total · ${osdmap.l("num_up_osds") ?: 0} up · ${osdmap.l("num_in_osds") ?: 0} in")
                    KV("Monitors", s.o("monmap").a("mons").size.toString().takeIf { it != "0" } ?: d.mons.size.toString())
                    KV("PGs", "${pg.l("num_pgs") ?: 0} · " + pg.a("pgs_by_state").joinToString(", ") { "${it.obj.str("count")} ${it.obj.str("state_name")}" })
                    UsageBar("Usage", ratio(pg.l("bytes_used"), pg.l("bytes_total")), "${fmtBytes(pg.l("bytes_used"))} / ${fmtBytes(pg.l("bytes_total"))}")
                    KV("IO", "read ${fmtRate(pg.l("read_bytes_sec") ?: 0)} · write ${fmtRate(pg.l("write_bytes_sec") ?: 0)}")
                }
                if (d.flags.isNotEmpty()) SectionCard("Flags") {
                    d.flags.forEach { f ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(f.str("name")); Text(f.str("description"), style = MaterialTheme.typography.bodySmall) }
                            Switch(f.b("value"), { v ->
                                actions.run("Set ${f.str("name")}", { h.refresh() }) { Session.api.put("/cluster/ceph/flags/${f.str("name")}", mapOf("value" to v)) }
                            })
                        }
                    }
                }
                if (d.pools.isNotEmpty()) SectionCard("Pools") {
                    d.pools.forEach { p ->
                        Text(p.str("pool_name"), style = MaterialTheme.typography.bodyLarge)
                        Text("size ${p.str("size")}/${p.str("min_size")} · PGs ${p.str("pg_num")} · ${p.str("crush_rule_name")}",
                            style = MaterialTheme.typography.bodySmall)
                        UsageBar("", (p.d("percent_used") ?: 0.0).toFloat().coerceIn(0f, 1f), fmtBytes(p.l("bytes_used")))
                    }
                }
                if (d.mons.isNotEmpty()) SectionCard("Monitors") {
                    d.mons.forEach { m -> KV(m.str("name"), "${m.str("host")} · ${m.str("addr")}${if (m.b("quorum")) " · in quorum" else ""}") }
                }
                if (d.osds.isNotEmpty()) SectionCard("OSDs") {
                    d.osds.forEach { o ->
                        val id = o.str("id")
                        val up = o.s("status") == "up"
                        val inOsd = (o.d("in") ?: 1.0) > 0
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            StatusDot(if (up) "up" else "error"); Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${o.str("name")} · ${o.str("host")}")
                                Text("${o.str("device_class")} · ${if (inOsd) "in" else "out"} · weight ${o.str("crush_weight")} · used ${"%.1f".format((o.d("percent_used") ?: 0.0))}%",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            RowMenu { dismiss ->
                                MenuItems(
                                    (if (inOsd) "Mark out" else "Mark in") to {
                                        actions.run("OSD $id ${if (inOsd) "out" else "in"}", { h.refresh() }) {
                                            Session.api.post("/nodes/${o.str("host", d.node)}/ceph/osd/$id/${if (inOsd) "out" else "in"}")
                                        }
                                    },
                                    "Scrub" to { actions.run("Scrub OSD $id") { Session.api.post("/nodes/${o.str("host", d.node)}/ceph/osd/$id/scrub") } },
                                    "Deep scrub" to { actions.run("Deep scrub OSD $id") { Session.api.post("/nodes/${o.str("host", d.node)}/ceph/osd/$id/scrub", mapOf("deep" to 1)) } },
                                    onDismiss = dismiss,
                                )
                            }
                        }
                    }
                }
                Text("Queried via node ${d.node}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(16.dp).horizontalScroll(rememberScrollState()))
            }
        }
    }
}
