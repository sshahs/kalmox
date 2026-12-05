package com.kalmox.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kalmox.app.api.Session
import com.kalmox.app.api.asStr
import com.kalmox.app.api.b
import com.kalmox.app.api.obj
import com.kalmox.app.api.objList
import com.kalmox.app.api.s
import com.kalmox.app.api.str
import com.kalmox.app.ui.components.Chip
import com.kalmox.app.ui.components.ConfirmDialog
import com.kalmox.app.ui.components.Divider
import com.kalmox.app.ui.components.EmptyBox
import com.kalmox.app.ui.components.Field
import com.kalmox.app.ui.components.FieldType
import com.kalmox.app.ui.components.FormDialog
import com.kalmox.app.ui.components.ListRow
import com.kalmox.app.ui.components.LoadList
import com.kalmox.app.ui.components.LocalActions
import com.kalmox.app.ui.components.MonoText
import com.kalmox.app.ui.theme.Danger
import com.kalmox.app.ui.theme.Running
import kotlinx.serialization.json.JsonObject

/** Firewall management for datacenter (/cluster), node (/nodes/x) or guest (/nodes/x/qemu/100). */
@Composable
fun FirewallScreen(path: String, title: String) {
    val isCluster = path == "/cluster"
    val isGuest = path.contains("/qemu/") || path.contains("/lxc/")
    val tabs = buildList {
        add("Rules"); add("Options")
        if (isCluster || isGuest) { add("Aliases"); add("IP sets") }
        if (isCluster) add("Security groups")
        if (!isCluster) add("Log")
    }
    var tab by rememberSaveable { mutableStateOf(0) }
    Screen(title) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            PrimaryScrollableTabRow(tab, edgePadding = 8.dp) { tabs.forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) } }
            when (tabs.getOrNull(tab)) {
                "Rules" -> RulesTab("$path/firewall/rules", isCluster)
                "Options" -> OptionsTab("$path/firewall/options")
                "Aliases" -> SimpleList("$path/firewall/aliases") { a -> a.str("name") to "${a.str("cidr")}${a.s("comment")?.let { " · $it" } ?: ""}" }
                "IP sets" -> SimpleList("$path/firewall/ipset") { a -> a.str("name") to a.str("comment") }
                "Security groups" -> SimpleList("/cluster/firewall/groups") { a -> a.str("group") to a.str("comment") }
                "Log" -> FwLog("$path/firewall/log")
            }
        }
    }
}

private fun ruleSummary(r: JsonObject): String = listOfNotNull(
    r.s("macro")?.let { "macro $it" },
    r.s("proto"),
    r.s("source")?.let { "from $it" },
    r.s("sport")?.let { "sport $it" },
    r.s("dest")?.let { "to $it" },
    r.s("dport")?.let { "port $it" },
    r.s("iface")?.let { "iface $it" },
    r.s("log")?.takeIf { it != "nolog" }?.let { "log $it" },
    r.s("comment"),
).joinToString(" · ").ifEmpty { "any" }

@Composable
private fun RulesTab(base: String, isCluster: Boolean) {
    val actions = LocalActions.current
    var add by remember { mutableStateOf(false) }
    var del by remember { mutableStateOf<String?>(null) }
    val h = com.kalmox.app.ui.components.rememberLoad(base) { Session.api.get(base).objList.sortedBy { it.str("pos").toIntOrNull() ?: 0 } }
    Box(Modifier.fillMaxSize()) {
        LoadList(h) { rules ->
            if (rules.isEmpty()) item { EmptyBox("No rules") }
            items(rules, key = { it.str("pos") }) { r ->
                val pos = r.str("pos")
                var menu by remember { mutableStateOf(false) }
                ListRow(
                    title = "#$pos ${r.str("type").uppercase()}",
                    subtitle = ruleSummary(r),
                    leading = { Switch(r.b("enable"), { en ->
                        actions.run(if (en) "Enable rule $pos" else "Disable rule $pos", { h.refresh() }) {
                            Session.api.put("$base/$pos", mapOf("enable" to en))
                        }
                    }) },
                    trailing = {
                        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            val a = r.str("action")
                            Chip(a, if (a == "ACCEPT") Running else if (a == "DROP" || a == "REJECT") Danger else androidx.compose.material3.MaterialTheme.colorScheme.secondary)
                            Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null) }
                            DropdownMenu(menu, { menu = false }) {
                                if (pos != "0") DropdownMenuItem(text = { Text("Move up") }, onClick = {
                                    menu = false
                                    actions.run("Move rule", { h.refresh() }) { Session.api.put("$base/$pos", mapOf("moveto" to (pos.toInt() - 1))) }
                                })
                                DropdownMenuItem(text = { Text("Move down") }, onClick = {
                                    menu = false
                                    actions.run("Move rule", { h.refresh() }) { Session.api.put("$base/$pos", mapOf("moveto" to (pos.toInt() + 2))) }
                                })
                                DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; del = pos })
                            }
                            }
                        }
                    },
                )
                Divider()
            }
        }
        FloatingActionButton({ add = true }, Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Default.Add, "Add rule") }
    }
    if (add) FormDialog("Add rule", listOf(
        Field("type", "Direction", "in", FieldType.CHOICE, if (isCluster) listOf("in", "out", "forward") else listOf("in", "out")),
        Field("action", "Action", "ACCEPT", FieldType.CHOICE, listOf("ACCEPT", "DROP", "REJECT")),
        Field("macro", "Macro (optional)", hint = "SSH, HTTP, HTTPS, Ping…"),
        Field("proto", "Protocol (optional)", hint = "tcp, udp, icmp"),
        Field("source", "Source (optional)", hint = "IP/CIDR, alias or +ipset"),
        Field("dest", "Destination (optional)"),
        Field("dport", "Dest. port (optional)", hint = "22 or 8000:8100"),
        Field("iface", "Interface (optional)", hint = "net0"),
        Field("comment", "Comment"),
        Field("enable", "Enabled", "1", FieldType.BOOL),
    ), "Add", onDismiss = { add = false }) { v ->
        actions.run("Add rule", { h.refresh() }) { Session.api.post(base, v.filterValues { it.isNotBlank() }) }
    }
    del?.let { pos ->
        ConfirmDialog("Delete rule", "Delete rule #$pos?", "Delete", true, { del = null }) {
            actions.run("Delete rule", { h.refresh() }) { Session.api.delete("$base/$pos") }
        }
    }
}

private val boolOptions = setOf("enable", "dhcp", "ndp", "radv", "macfilter", "ipfilter", "ebtables", "nosmurfs", "tcpflags", "nftables", "protection_synflood")

@Composable
private fun OptionsTab(base: String) {
    val actions = LocalActions.current
    var edit by remember { mutableStateOf<Pair<String, String>?>(null) }
    val h = com.kalmox.app.ui.components.rememberLoad(base) { Session.api.get(base).obj }
    LoadList(h) { o ->
        val keys = (listOf("enable", "policy_in", "policy_out") + o.keys.filter { it != "digest" }).distinct()
        items(keys) { k ->
            val v = o.s(k)
            if (k in boolOptions) {
                ListRow(k, null, trailing = { Switch(o.b(k), { en ->
                    actions.run("Set $k", { h.refresh() }) { Session.api.put(base, mapOf(k to en)) }
                }) })
            } else {
                ListRow(k, v ?: "(default)", onClick = { edit = k to (v ?: "") })
            }
            Divider()
        }
    }
    edit?.let { (k, v) ->
        val field = if (k.startsWith("policy")) Field("v", k, v.ifEmpty { "DROP" }, FieldType.CHOICE, listOf("ACCEPT", "DROP", "REJECT"))
        else Field("v", k, v)
        FormDialog("Set $k", listOf(field), "Save", onDismiss = { edit = null }) { r ->
            actions.run("Set $k", { h.refresh() }) {
                val nv = r["v"].orEmpty()
                Session.api.put(base, if (nv.isBlank()) mapOf("delete" to k) else mapOf(k to nv))
            }
        }
    }
}

@Composable
private fun SimpleList(path: String, row: (JsonObject) -> Pair<String, String>) {
    val h = com.kalmox.app.ui.components.rememberLoad(path) { Session.api.get(path).objList }
    LoadList(h) { list ->
        if (list.isEmpty()) item { EmptyBox("Nothing configured") }
        items(list) { e -> val (t, s) = row(e); ListRow(t, s); Divider() }
    }
}

@Composable
private fun FwLog(path: String) {
    val h = com.kalmox.app.ui.components.rememberLoad(path, autoRefresh = true) {
        Session.api.get(path, mapOf("limit" to 300)).objList.map { it["t"].asStr.orEmpty() }
    }
    LoadList(h) { lines ->
        if (lines.isEmpty()) item { EmptyBox("No log entries") }
        items(lines.reversed()) { MonoText(it, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp)) }
    }
}
