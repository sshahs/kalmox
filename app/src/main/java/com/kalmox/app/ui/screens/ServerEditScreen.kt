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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kalmox.app.data.AuthType
import com.kalmox.app.data.ServerProfile
import com.kalmox.app.data.ServerStore
import com.kalmox.app.ui.LocalNav
import com.kalmox.app.ui.components.SectionCard
import java.util.UUID

@Composable
fun ServerEditScreen(id: String?) {
    val nav = LocalNav.current
    val existing = id?.let { ServerStore.get(it) }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var host by rememberSaveable { mutableStateOf(existing?.host ?: "") }
    var port by rememberSaveable { mutableStateOf((existing?.port ?: 8006).toString()) }
    var auth by rememberSaveable { mutableStateOf(existing?.authType ?: AuthType.PASSWORD) }
    var user by rememberSaveable { mutableStateOf(existing?.username ?: "root") }
    var realm by rememberSaveable { mutableStateOf(existing?.realm ?: "pam") }
    var password by rememberSaveable { mutableStateOf(existing?.password ?: "") }
    var tokenId by rememberSaveable { mutableStateOf(existing?.tokenId ?: "") }
    var tokenSecret by rememberSaveable { mutableStateOf(existing?.tokenSecret ?: "") }
    var fallback by rememberSaveable { mutableStateOf(existing?.fallbackHosts?.joinToString(", ") ?: "") }
    var fps by rememberSaveable { mutableStateOf(existing?.trustedFingerprints?.toList() ?: emptyList()) }

    val valid = host.isNotBlank() && user.isNotBlank() && port.toIntOrNull() != null &&
        (if (auth == AuthType.TOKEN) tokenId.isNotBlank() && tokenSecret.isNotBlank() else password.isNotEmpty())

    fun save() {
        val h = host.trim().removePrefix("https://").removeSuffix("/").substringBefore("/")
        val (hostOnly, portFromHost) = if (h.count { it == ':' } == 1) h.substringBefore(':') to h.substringAfter(':').toIntOrNull() else h to null
        ServerStore.save(
            ServerProfile(
                id = existing?.id ?: UUID.randomUUID().toString(),
                name = name.ifBlank { hostOnly },
                host = hostOnly,
                port = portFromHost ?: port.toIntOrNull() ?: 8006,
                authType = auth,
                username = user.trim().substringBefore('@'),
                realm = if (user.contains('@')) user.substringAfter('@') else realm.trim(),
                password = password,
                tokenId = tokenId.trim(),
                tokenSecret = tokenSecret.trim(),
                fallbackHosts = fallback.split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() },
                trustedFingerprints = fps.toSet(),
            )
        )
        nav.popBackStack()
    }

    Screen(
        title = if (existing == null) "Add server" else "Edit server",
        actions = { IconButton(enabled = valid, onClick = ::save) { Icon(Icons.Default.Check, "Save") } },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(name, { name = it }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(host, { host = it }, label = { Text("Host / IP") }, singleLine = true, modifier = Modifier.weight(0.7f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(port, { port = it }, label = { Text("Port") }, singleLine = true, modifier = Modifier.weight(0.3f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(auth == AuthType.PASSWORD, { auth = AuthType.PASSWORD }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Password") }
                SegmentedButton(auth == AuthType.TOKEN, { auth = AuthType.TOKEN }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("API token") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(user, { user = it }, label = { Text("User") }, singleLine = true, modifier = Modifier.weight(0.6f))
                OutlinedTextField(realm, { realm = it }, label = { Text("Realm") }, singleLine = true, modifier = Modifier.weight(0.4f),
                    supportingText = { Text("pam, pve, …") })
            }
            if (auth == AuthType.PASSWORD) {
                OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Text("Accounts with TOTP, Yubico OTP or recovery keys are supported. Console access requires password login.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                OutlinedTextField(tokenId, { tokenId = it }, label = { Text("Token ID") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("The part after '!' e.g. kalmox") })
                OutlinedTextField(tokenSecret, { tokenSecret = it }, label = { Text("Token secret") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            }
            OutlinedTextField(fallback, { fallback = it }, label = { Text("Other cluster nodes (optional)") },
                supportingText = { Text("Comma-separated addresses used for failover if the primary host is unreachable") },
                modifier = Modifier.fillMaxWidth())
            if (fps.isNotEmpty()) {
                SectionCard("Trusted certificates", modifier = Modifier.padding(0.dp)) {
                    fps.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                    OutlinedButton(onClick = { fps = emptyList() }) { Text("Forget trusted certificates") }
                }
            }
        }
    }
}
