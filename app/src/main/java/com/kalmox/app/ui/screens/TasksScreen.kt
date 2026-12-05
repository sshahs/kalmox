package com.kalmox.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.kalmox.app.api.Upid
import com.kalmox.app.api.l
import com.kalmox.app.api.obj
import com.kalmox.app.api.objList
import com.kalmox.app.api.s
import com.kalmox.app.api.str
import com.kalmox.app.ui.components.ConfirmDialog
import com.kalmox.app.ui.components.Divider
import com.kalmox.app.ui.components.EmptyBox
import com.kalmox.app.ui.components.KV
import com.kalmox.app.ui.components.LoadList
import com.kalmox.app.ui.components.LocalActions
import com.kalmox.app.ui.components.MonoText
import com.kalmox.app.ui.components.SectionCard
import com.kalmox.app.ui.components.fmtDuration
import com.kalmox.app.ui.components.fmtTime
import com.kalmox.app.ui.components.rememberLoad

@Composable
fun TasksScreen(node: String?, vmid: Int?) {
    var filter by rememberSaveable { mutableStateOf("All") }
    val h = rememberLoad(node, vmid, filter, autoRefresh = true) {
        if (node == null) Session.api.get("/cluster/tasks").objList
        else Session.api.get("/nodes/$node/tasks", mapOf(
            "vmid" to vmid, "limit" to 200,
            "errors" to if (filter == "Errors") 1 else null,
            "source" to if (filter == "Running") "active" else "all",
        )).objList
    }
    Screen("Tasks", listOfNotNull(node, vmid?.let { "guest $it" }).joinToString(" · ").ifEmpty { "Cluster" }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
                listOf("All", "Running", "Errors").forEach { FilterChip(filter == it, { filter = it }, { Text(it) }, Modifier.padding(end = 6.dp)) }
            }
            LoadList(h) { all ->
                val list = all.filter {
                    when (filter) {
                        "Running" -> it.l("endtime") == null && it.s("status") == null || it.s("status") == "running"
                        "Errors" -> it.s("status") != null && it.s("status") != "OK" && it.s("status") != "running"
                        else -> true
                    }
                }.filter { vmid == null || it.s("id") == vmid.toString() }.sortedByDescending { it.l("starttime") }
                if (list.isEmpty()) item { EmptyBox("No tasks") }
                items(list, key = { it.str("upid") }) { t ->
                    Column(Modifier.padding(horizontal = 16.dp)) { TaskRow(t) }
                    Divider()
                }
            }
        }
    }
}

@Composable
fun TaskLogScreen(node: String, upid: String) {
    val actions = LocalActions.current
    var stop by remember { mutableStateOf(false) }
    val base = "/nodes/$node/tasks/$upid"
    val status = rememberLoad(upid, "status", autoRefresh = true) { Session.api.get("$base/status").obj }
    val running = status.data?.s("status") == "running"
    val log = rememberLoad(upid, "log", autoRefresh = true) {
        Session.api.get("$base/log", mapOf("limit" to 10000)).objList.map { it.str("t") }
    }
    val u = Upid.parse(upid)
    Screen(
        title = u?.let { taskDescription(it.type, it.id) } ?: "Task",
        subtitle = node,
        actions = {
            if (running) IconButton(onClick = { stop = true }) { Icon(Icons.Default.Stop, "Stop task") }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            status.data?.let { s ->
                SectionCard {
                    KV("Status", if (s.s("status") == "running") "running" else s.s("exitstatus"))
                    KV("User", s.s("user"))
                    KV("Started", fmtTime(s.l("starttime")))
                    val end = if (s.s("status") == "running") System.currentTimeMillis() / 1000 else null
                    if (end != null) KV("Duration", fmtDuration(end - (s.l("starttime") ?: end)))
                    KV("PID", s.s("pid"))
                }
            }
            LoadList(log) { lines ->
                items(lines) { MonoText(it, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 1.dp)) }
            }
        }
    }
    if (stop) ConfirmDialog("Stop task", "Abort this task?", "Stop", true, { stop = false }) {
        actions.run("Stop task", { status.refresh() }) { Session.api.delete(base) }
    }
}
