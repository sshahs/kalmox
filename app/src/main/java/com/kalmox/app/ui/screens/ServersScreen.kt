package com.kalmox.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.kalmox.app.api.ProxmoxClient
import com.kalmox.app.api.Session
import com.kalmox.app.api.TfaRequiredException
import com.kalmox.app.api.UntrustedCertificateException
import com.kalmox.app.api.findUntrusted
import com.kalmox.app.api.objList
import com.kalmox.app.api.obj
import com.kalmox.app.api.s
import com.kalmox.app.data.AuthType
import com.kalmox.app.data.ServerProfile
import com.kalmox.app.data.ServerStore
import com.kalmox.app.data.Settings
import com.kalmox.app.ui.LocalNav
import com.kalmox.app.ui.Routes
import com.kalmox.app.ui.components.ConfirmDialog
import com.kalmox.app.ui.components.Dropdown
import com.kalmox.app.ui.components.EmptyBox
import com.kalmox.app.ui.components.ListRow
import com.kalmox.app.ui.components.LocalActions
import kotlinx.coroutines.launch

private sealed interface ConnectPrompt {
    data class Cert(val profile: ServerProfile, val e: UntrustedCertificateException) : ConnectPrompt
    data class Tfa(val client: ProxmoxClient, val e: TfaRequiredException) : ConnectPrompt
}

@Composable
fun ServersScreen() {
    val nav = LocalNav.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    var connecting by remember { mutableStateOf<String?>(null) }
    var prompt by remember { mutableStateOf<ConnectPrompt?>(null) }
    var deleting by remember { mutableStateOf<ServerProfile?>(null) }

    suspend fun finish(client: ProxmoxClient) {
        Session.client = client
        runCatching {
            val st = client.get("/cluster/status").objList
            Session.clusterName = st.firstOrNull { it.s("type") == "cluster" }?.s("name")
        }
        runCatching { Session.version = client.get("/version").obj.s("version") }
        Settings.updateLastServer(client.profile.id)
        nav.navigate("home") { popUpTo("servers") }
    }

    fun connect(p: ServerProfile) {
        connecting = p.id
        scope.launch {
            val client = ProxmoxClient(p)
            try {
                client.login()
                finish(client)
            } catch (e: TfaRequiredException) {
                prompt = ConnectPrompt.Tfa(client, e)
            } catch (e: Exception) {
                val cert = e.findUntrusted()
                if (cert != null) prompt = ConnectPrompt.Cert(p, cert)
                else actions.toast("Connection failed: ${e.message}")
            } finally {
                connecting = null
            }
        }
    }

    Screen(
        title = "KalMox",
        subtitle = "Proxmox VE servers",
        back = false,
        actions = {
            IconButton(onClick = { nav.navigate("settings") }) { Icon(Icons.Default.Settings, "Settings") }
        },
        fab = {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate(Routes.serverEdit()) },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Add server") },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            if (ServerStore.servers.isEmpty()) item {
                EmptyBox("No servers yet. Add a Proxmox VE host or cluster node to get started.")
            }
            items(ServerStore.servers, key = { it.id }) { p ->
                var menu by remember { mutableStateOf(false) }
                ListRow(
                    title = p.name,
                    subtitle = buildString {
                        append("${p.host}:${p.port} · ")
                        append(if (p.authType == AuthType.TOKEN) "${p.userId}!${p.tokenId}" else p.userId)
                        if (p.fallbackHosts.isNotEmpty()) append(" · +${p.fallbackHosts.size} cluster nodes")
                    },
                    leading = { Icon(Icons.Default.Dns, null, tint = MaterialTheme.colorScheme.primary) },
                    trailing = {
                        if (connecting == p.id) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        else {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null) }
                            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; nav.navigate(Routes.serverEdit(p.id)) })
                                DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; deleting = p })
                            }
                        }
                    },
                    onClick = { if (connecting == null) connect(p) },
                )
            }
        }
    }

    deleting?.let { p ->
        ConfirmDialog("Delete server", "Remove ${p.name} from KalMox?", "Delete", destructive = true, onDismiss = { deleting = null }) {
            ServerStore.delete(p.id)
        }
    }

    when (val pr = prompt) {
        is ConnectPrompt.Cert -> AlertDialog(
            onDismissRequest = { prompt = null },
            title = { Text("Untrusted certificate") },
            text = {
                Column {
                    Text("The certificate presented by ${pr.e.host} is not trusted by this device. This is normal for a self-signed Proxmox installation. Verify the fingerprint against the one shown in the Proxmox web UI (Node → System → Certificates).")
                    Spacer(Modifier.height(12.dp))
                    Text("Subject", style = MaterialTheme.typography.labelMedium)
                    Text(pr.e.subject, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Text("SHA-256 fingerprint", style = MaterialTheme.typography.labelMedium)
                    Text(pr.e.fingerprint, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    prompt = null
                    ServerStore.trust(pr.profile.id, pr.e.fingerprint)?.let { connect(it) }
                }) { Text("Trust & connect") }
            },
            dismissButton = { TextButton(onClick = { prompt = null }) { Text("Cancel") } },
        )
        is ConnectPrompt.Tfa -> {
            var code by remember { mutableStateOf("") }
            var type by remember { mutableStateOf(pr.e.types.first()) }
            var busy by remember { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { prompt = null },
                title = { Text("Two-factor authentication") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (pr.e.types.size > 1) Dropdown("Method", pr.e.types, type, { type = it })
                        OutlinedTextField(
                            code, { code = it },
                            label = { Text(if (type == "recovery") "Recovery key" else "Code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = if (type == "totp") KeyboardType.Number else KeyboardType.Text),
                        )
                        if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp)); Text("Verifying…")
                        }
                    }
                },
                confirmButton = {
                    TextButton(enabled = !busy && code.isNotBlank(), onClick = {
                        busy = true
                        scope.launch {
                            try {
                                pr.client.completeTfa(pr.e.challengeTicket, type, code.trim())
                                prompt = null
                                finish(pr.client)
                            } catch (e: Exception) {
                                actions.toast("Verification failed: ${e.message}")
                            } finally { busy = false }
                        }
                    }) { Text("Verify") }
                },
                dismissButton = { TextButton(onClick = { prompt = null }) { Text("Cancel") } },
            )
        }
        null -> {}
    }
}
