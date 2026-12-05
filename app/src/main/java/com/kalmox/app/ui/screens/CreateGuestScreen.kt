package com.kalmox.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kalmox.app.api.Session
import com.kalmox.app.api.asStr
import com.kalmox.app.api.objList
import com.kalmox.app.api.s
import com.kalmox.app.api.str
import com.kalmox.app.ui.LocalNav
import com.kalmox.app.ui.components.Dropdown
import com.kalmox.app.ui.components.ErrorBox
import com.kalmox.app.ui.components.Loading
import com.kalmox.app.ui.components.LocalActions
import com.kalmox.app.ui.components.SectionCard
import com.kalmox.app.ui.components.rememberLoad

private class NodeResources(
    val diskStorages: List<String>,
    val isos: List<String>,
    val templates: List<String>,
    val bridges: List<String>,
)

@Composable
fun CreateGuestScreen(type: String, initialNode: String?) {
    val nav = LocalNav.current
    val actions = LocalActions.current
    val isVm = type == "qemu"
    val meta = rememberLoad("create-meta") {
        Session.api.get("/cluster/nextid").asStr.orEmpty() to
            Session.api.get("/nodes").objList.filter { it.s("status") == "online" }.map { it.str("node") }.sorted()
    }
    var node by rememberSaveable { mutableStateOf(initialNode ?: "") }
    var vmid by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(meta.data) {
        meta.data?.let { (id, nodes) ->
            if (vmid.isEmpty()) vmid = id
            if (node.isEmpty() || node !in nodes) node = nodes.firstOrNull() ?: ""
        }
    }
    val res = rememberLoad(node, type) {
        if (node.isEmpty()) return@rememberLoad null
        val api = Session.api
        val storages = api.get("/nodes/$node/storage", mapOf("enabled" to 1)).objList
        fun withContent(c: String) = storages.filter { it.str("content").split(',').contains(c) }.map { it.str("storage") }
        suspend fun volumes(c: String) = withContent(c).flatMap { s ->
            runCatching { api.get("/nodes/$node/storage/$s/content", mapOf("content" to c)).objList.map { it.str("volid") } }.getOrDefault(emptyList())
        }
        NodeResources(
            withContent(if (isVm) "images" else "rootdir"),
            if (isVm) volumes("iso") else emptyList(),
            if (!isVm) volumes("vztmpl") else emptyList(),
            runCatching { api.get("/nodes/$node/network", mapOf("type" to "any_bridge")).objList.map { it.str("iface") }.sorted() }
                .getOrDefault(listOf("vmbr0")),
        )
    }

    var name by rememberSaveable { mutableStateOf("") }
    var cores by rememberSaveable { mutableStateOf("2") }
    var sockets by rememberSaveable { mutableStateOf("1") }
    var memory by rememberSaveable { mutableStateOf(if (isVm) "2048" else "1024") }
    var swap by rememberSaveable { mutableStateOf("512") }
    var storage by rememberSaveable { mutableStateOf("") }
    var diskSize by rememberSaveable { mutableStateOf(if (isVm) "32" else "8") }
    var iso by rememberSaveable { mutableStateOf("none") }
    var template by rememberSaveable { mutableStateOf("") }
    var ostype by rememberSaveable { mutableStateOf("l26") }
    var bios by rememberSaveable { mutableStateOf("seabios") }
    var cpuType by rememberSaveable { mutableStateOf("x86-64-v2-AES") }
    var bridge by rememberSaveable { mutableStateOf("vmbr0") }
    var vlan by rememberSaveable { mutableStateOf("") }
    var ip by rememberSaveable { mutableStateOf("dhcp") }
    var gw by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var sshKeys by rememberSaveable { mutableStateOf("") }
    var unprivileged by rememberSaveable { mutableStateOf(true) }
    var nesting by rememberSaveable { mutableStateOf(true) }
    var agent by rememberSaveable { mutableStateOf(true) }
    var onboot by rememberSaveable { mutableStateOf(false) }
    var start by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(res.data) {
        res.data?.let { r ->
            if (storage !in r.diskStorages) storage = r.diskStorages.firstOrNull() ?: ""
            if (bridge !in r.bridges) bridge = r.bridges.firstOrNull() ?: "vmbr0"
            if (!isVm && template !in r.templates) template = r.templates.firstOrNull() ?: ""
        }
    }

    val valid = vmid.toIntOrNull() != null && node.isNotEmpty() && storage.isNotEmpty() &&
        diskSize.toIntOrNull() != null && (isVm || (template.isNotEmpty() && (password.length >= 5 || sshKeys.isNotBlank())))

    fun submit() {
        val vlanPart = vlan.toIntOrNull()?.let { ",tag=$it" } ?: ""
        val params: Map<String, Any?> = if (isVm) buildMap {
            put("vmid", vmid); put("name", name.ifBlank { null }); put("ostype", ostype)
            put("cores", cores); put("sockets", sockets); put("memory", memory); put("cpu", cpuType)
            put("scsihw", "virtio-scsi-single")
            put("scsi0", "$storage:$diskSize,iothread=1,discard=on")
            put("ide2", if (iso == "none") "none,media=cdrom" else "$iso,media=cdrom")
            put("net0", "virtio,bridge=$bridge$vlanPart,firewall=1")
            put("boot", "order=scsi0;ide2;net0")
            put("bios", bios)
            if (bios == "ovmf") { put("efidisk0", "$storage:1,efitype=4m,pre-enrolled-keys=1"); put("machine", "q35") }
            if (ostype.startsWith("win")) {
                put("machine", "q35")
                if (ostype == "win11") put("tpmstate0", "$storage:1,version=v2.0")
            }
            if (agent) put("agent", "1")
            put("onboot", onboot); put("start", start)
        } else buildMap {
            put("vmid", vmid); put("hostname", name.ifBlank { "ct$vmid" }); put("ostemplate", template)
            if (password.isNotEmpty()) put("password", password)
            if (sshKeys.isNotBlank()) put("ssh-public-keys", sshKeys.trim())
            put("unprivileged", unprivileged)
            if (nesting) put("features", "nesting=1")
            put("cores", cores); put("memory", memory); put("swap", swap)
            put("rootfs", "$storage:$diskSize")
            val ipPart = if (ip == "dhcp" || ip.isBlank()) "ip=dhcp" else "ip=$ip${if (gw.isNotBlank()) ",gw=$gw" else ""}"
            put("net0", "name=eth0,bridge=$bridge$vlanPart,$ipPart,firewall=1")
            put("onboot", onboot); put("start", start)
        }
        actions.run("Create ${if (isVm) "VM" else "CT"} $vmid") {
            Session.api.post("/nodes/$node/$type", params)
        }
        nav.popBackStack()
    }

    Screen(
        title = if (isVm) "Create VM" else "Create container",
        actions = { IconButton(enabled = valid, onClick = ::submit) { Icon(Icons.Default.Check, "Create") } },
    ) { pad ->
        val m = meta.data
        if (m == null) {
            Column(Modifier.padding(pad)) { meta.error?.let { ErrorBox(it) { meta.refresh() } } ?: Loading() }
            return@Screen
        }
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 80.dp)) {
            SectionCard("General") {
                Dropdown("Node", m.second, node, { node = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("ID", vmid, Modifier.weight(0.35f)) { vmid = it }
                    OutlinedTextField(name, { name = it }, label = { Text(if (isVm) "Name" else "Hostname") }, singleLine = true, modifier = Modifier.weight(0.65f))
                }
                Toggle("Start at boot", onboot) { onboot = it }
                Toggle("Start after creation", start) { start = it }
            }
            val r = res.data
            if (r == null) { res.error?.let { ErrorBox(it) { res.refresh() } } ?: Loading(); return@Column }
            if (isVm) {
                SectionCard("OS") {
                    Dropdown("ISO image", listOf("none") + r.isos, iso, { iso = it }, display = { it.substringAfterLast('/') })
                    Dropdown("Guest OS", listOf("l26", "win11", "win10", "w2k22", "other", "solaris"), ostype, { ostype = it; if (it == "win11") bios = "ovmf" },
                        display = { mapOf("l26" to "Linux 6.x/2.6", "win11" to "Windows 11/2022/2025", "win10" to "Windows 10/2016/2019",
                            "w2k22" to "Windows Server 2022", "other" to "Other", "solaris" to "Solaris")[it] ?: it })
                    Dropdown("BIOS", listOf("seabios", "ovmf"), bios, { bios = it }, display = { if (it == "ovmf") "OVMF (UEFI)" else "SeaBIOS" })
                    Toggle("QEMU guest agent", agent) { agent = it }
                }
            } else {
                SectionCard("Template & access") {
                    if (r.templates.isEmpty()) Text("No templates found. Download one from a storage's 'CT templates' list.", color = MaterialTheme.colorScheme.error)
                    else Dropdown("Template", r.templates, template, { template = it }, display = { it.substringAfterLast('/') })
                    OutlinedTextField(password, { password = it }, label = { Text("Root password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    OutlinedTextField(sshKeys, { sshKeys = it }, label = { Text("SSH public key(s)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                    Toggle("Unprivileged container", unprivileged) { unprivileged = it }
                    Toggle("Nesting", nesting) { nesting = it }
                }
            }
            SectionCard("Resources") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Cores", cores, Modifier.weight(1f)) { cores = it }
                    if (isVm) NumField("Sockets", sockets, Modifier.weight(1f)) { sockets = it }
                    NumField("Memory MiB", memory, Modifier.weight(1.3f)) { memory = it }
                    if (!isVm) NumField("Swap MiB", swap, Modifier.weight(1.2f)) { swap = it }
                }
                if (isVm) Dropdown("CPU type", listOf("x86-64-v2-AES", "x86-64-v3", "host", "kvm64", "qemu64"), cpuType, { cpuType = it })
                Dropdown("Disk storage", r.diskStorages, storage, { storage = it })
                NumField("Disk size (GiB)", diskSize) { diskSize = it }
            }
            SectionCard("Network") {
                Dropdown("Bridge", r.bridges, bridge, { bridge = it })
                NumField("VLAN tag (optional)", vlan) { vlan = it }
                if (!isVm) {
                    OutlinedTextField(ip, { ip = it }, label = { Text("IPv4 (dhcp or CIDR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (ip != "dhcp") OutlinedTextField(gw, { gw = it }, label = { Text("Gateway") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun NumField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    OutlinedTextField(value, { v -> onChange(v.filter { it.isDigit() }) }, label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange)
    }
}
