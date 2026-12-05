package com.kalmox.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.kalmox.app.api.asStr
import com.kalmox.app.api.b
import com.kalmox.app.api.l
import com.kalmox.app.api.obj
import com.kalmox.app.api.objList
import com.kalmox.app.api.s
import com.kalmox.app.api.str
import com.kalmox.app.ui.components.ConfirmDialog
import com.kalmox.app.ui.components.Divider
import com.kalmox.app.ui.components.EmptyBox
import com.kalmox.app.ui.components.Field
import com.kalmox.app.ui.components.FieldType
import com.kalmox.app.ui.components.FormDialog
import com.kalmox.app.ui.components.KV
import com.kalmox.app.ui.components.ListRow
import com.kalmox.app.ui.components.LoadList
import com.kalmox.app.ui.components.Loading
import com.kalmox.app.ui.components.LocalActions
import com.kalmox.app.ui.components.SectionCard
import com.kalmox.app.ui.components.UsageBar
import com.kalmox.app.ui.components.fmtBytes
import com.kalmox.app.ui.components.fmtTime
import com.kalmox.app.ui.components.ratio
import com.kalmox.app.ui.components.rememberLoad
import kotlinx.serialization.json.JsonObject

private class StorageData(val status: JsonObject, val content: List<JsonObject>)

@Composable
fun StorageContentScreen(node: String, storage: String) {
    val actions = LocalActions.current
    val base = "/nodes/$node/storage/$storage"
    var filter by rememberSaveable { mutableStateOf("all") }
    var download by remember { mutableStateOf(false) }
    var templates by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Pair<String, JsonObject>?>(null) }
    val h = rememberLoad(base) {
        StorageData(Session.api.get("$base/status").obj, Session.api.get("$base/content").objList.sortedBy { it.s("volid") })
    }
    val contentTypes = h.data?.status?.str("content")?.split(',')?.filter { it.isNotBlank() } ?: emptyList()

    Screen(storage, "Storage on $node") { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            LoadList(h) { d ->
                item {
                    SectionCard("Status") {
                        val s = d.status
                        KV("Type", s.s("type"))
                        KV("Content", s.str("content").replace(",", ", "))
                        KV("Shared", if (s.b("shared")) "yes" else "no")
                        KV("Active", if (s.b("active")) "yes" else "no")
                        UsageBar("Usage", ratio(s.l("used"), s.l("total")), "${fmtBytes(s.l("used"))} / ${fmtBytes(s.l("total"))}")
                    }
                }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                        if ("iso" in contentTypes || "vztmpl" in contentTypes || "import" in contentTypes)
                            OutlinedButton({ download = true }, Modifier.padding(4.dp)) {
                                Icon(Icons.Default.CloudDownload, null); Spacer(Modifier.width(4.dp)); Text("Download from URL")
                            }
                        if ("vztmpl" in contentTypes)
                            OutlinedButton({ templates = true }, Modifier.padding(4.dp)) { Text("CT templates") }
                    }
                }
                item {
                    val types = listOf("all") + d.content.map { it.str("content") }.distinct().sorted()
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                        types.forEach { t -> FilterChip(filter == t, { filter = t }, label = { Text(t) }, modifier = Modifier.padding(end = 6.dp)) }
                    }
                }
                val list = d.content.filter { filter == "all" || it.s("content") == filter }
                if (list.isEmpty()) item { EmptyBox("No content") }
                items(list, key = { it.str("volid") }) { c ->
                    var menu by remember { mutableStateOf(false) }
                    ListRow(
                        title = c.str("volid").substringAfter(':').substringAfterLast('/'),
                        subtitle = listOfNotNull(
                            c.s("content"), c.s("format"), fmtBytes(c.l("size")),
                            c.l("vmid")?.let { "VM $it" }, c.l("ctime")?.let { fmtTime(it) },
                            c.s("notes")?.takeIf { it.isNotBlank() }, if (c.b("protected")) "protected" else null,
                        ).joinToString(" · "),
                        trailing = {
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null) }
                                DropdownMenu(menu, { menu = false }) {
                                    if (c.s("content") == "backup") {
                                        DropdownMenuItem(text = { Text("Restore to new guest") }, onClick = { menu = false; target = "restore" to c })
                                        DropdownMenuItem(text = { Text(if (c.b("protected")) "Unprotect" else "Protect") }, onClick = {
                                            menu = false
                                            actions.run("Update backup", { h.refresh() }) {
                                                Session.api.put("$base/content/${c.str("volid")}", mapOf("protected" to !c.b("protected")))
                                            }
                                        })
                                    }
                                    DropdownMenuItem(text = { Text("Details") }, onClick = { menu = false; target = "details" to c })
                                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; target = "delete" to c })
                                }
                            }
                        },
                    )
                    Divider()
                }
            }
        }
    }

    if (download) FormDialog("Download to $storage", listOf(
        Field("content", "Content type", contentTypes.firstOrNull { it == "iso" } ?: "vztmpl", FieldType.CHOICE,
            contentTypes.filter { it in setOf("iso", "vztmpl", "import") }),
        Field("url", "URL"),
        Field("filename", "File name"),
        Field("checksum", "Checksum (optional)"),
        Field("algo", "Checksum algorithm", "sha256", FieldType.CHOICE, listOf("sha256", "sha512", "sha1", "md5", "sha224", "sha384")),
        Field("verify", "Verify TLS certificates", "1", FieldType.BOOL),
    ), "Download", onDismiss = { download = false }) { v ->
        val url = v["url"].orEmpty()
        val fn = v["filename"].orEmpty().ifBlank { url.substringAfterLast('/').substringBefore('?') }
        actions.run("Download $fn", { h.refresh() }) {
            Session.api.post("/nodes/$node/storage/$storage/download-url", buildMap {
                put("content", v["content"]); put("url", url); put("filename", fn); put("verify-certificates", v["verify"])
                v["checksum"]?.takeIf { it.isNotBlank() }?.let { put("checksum", it); put("checksum-algorithm", v["algo"]) }
            })
        }
    }

    if (templates) {
        val apl = rememberLoad(node, "aplinfo") { Session.api.get("/nodes/$node/aplinfo").objList.sortedWith(compareBy({ it.s("section") }, { it.s("package") })) }
        AlertDialog(
            onDismissRequest = { templates = false },
            title = { Text("Container templates") },
            text = {
                val list = apl.data
                if (list == null) { if (apl.error != null) Text(apl.error?.message ?: "") else Loading() }
                else LazyColumn(Modifier.heightIn(max = 520.dp)) {
                    items(list, key = { it.str("template") }) { t ->
                        ListRow(t.str("headline", t.str("package")), "${t.str("section")} · ${t.str("template")}",
                            onClick = {
                                templates = false
                                actions.run("Download ${t.str("template")}", { h.refresh() }) {
                                    Session.api.post("/nodes/$node/aplinfo", mapOf("storage" to storage, "template" to t.str("template")))
                                }
                            })
                        Divider()
                    }
                }
            },
            confirmButton = { TextButton({ templates = false }) { Text("Close") } },
        )
    }

    target?.let { (what, c) ->
        val volid = c.str("volid")
        when (what) {
            "delete" -> ConfirmDialog("Delete", "Delete $volid? This cannot be undone.", "Delete", true, { target = null }) {
                actions.run("Delete volume", { h.refresh() }) { Session.api.delete("$base/content/$volid") }
            }
            "details" -> AlertDialog(
                onDismissRequest = { target = null },
                title = { Text("Volume") },
                text = { Column { c.entries.forEach { KV(it.key, it.value.asStr, mono = true) } } },
                confirmButton = { TextButton({ target = null }) { Text("Close") } },
            )
            "restore" -> {
                val next = rememberLoad("nextid-restore") { Session.api.get("/cluster/nextid").asStr ?: "" }
                val isCt = c.str("subtype").let { it == "lxc" } || volid.contains("vzdump-lxc")
                val storages = rememberLoad(node, "restore-targets", isCt) {
                    Session.api.get("/nodes/$node/storage", mapOf("content" to if (isCt) "rootdir" else "images", "enabled" to 1))
                        .objList.map { it.str("storage") }
                }
                val n = next.data; val st = storages.data
                if (n != null && st != null) FormDialog("Restore $volid", listOf(
                    Field("vmid", "New ID", n, FieldType.NUMBER),
                    Field("storage", "Target storage", st.firstOrNull() ?: "", FieldType.CHOICE, st),
                    Field("unique", "Unique (regenerate MACs)", "1", FieldType.BOOL),
                    Field("start", "Start after restore", "0", FieldType.BOOL),
                ), "Restore", onDismiss = { target = null }) { v ->
                    actions.run("Restore ${v["vmid"]}") {
                        if (isCt) Session.api.post("/nodes/$node/lxc", mapOf("vmid" to v["vmid"], "ostemplate" to volid, "restore" to 1,
                            "storage" to v["storage"]?.ifBlank { null }, "unique" to v["unique"], "start" to v["start"]))
                        else Session.api.post("/nodes/$node/qemu", mapOf("vmid" to v["vmid"], "archive" to volid,
                            "storage" to v["storage"]?.ifBlank { null }, "unique" to v["unique"], "start" to v["start"]))
                    }
                }
            }
        }
    }
}

