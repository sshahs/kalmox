package com.kalmox.app.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kalmox.app.BuildConfig
import com.kalmox.app.data.Settings
import com.kalmox.app.data.ThemeMode
import com.kalmox.app.ui.components.Dropdown
import com.kalmox.app.ui.components.ListRow
import com.kalmox.app.ui.components.SectionCard

@Composable
fun SettingsScreen() {
    Screen("Settings") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            SectionCard("Appearance") {
                Dropdown("Theme", ThemeMode.entries.map { it.name }, Settings.theme.name, { Settings.updateTheme(ThemeMode.valueOf(it)) },
                    display = { it.lowercase().replaceFirstChar(Char::uppercase) })
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    ListRow("Dynamic color", "Use wallpaper-based Material You colors",
                        trailing = { Switch(Settings.dynamicColor, { Settings.updateDynamic(it) }) })
                }
            }
            SectionCard("Data") {
                val opts = listOf(0, 3, 5, 10, 30, 60)
                Dropdown("Auto refresh", opts.map { it.toString() }, Settings.refreshSeconds.toString(), { Settings.updateRefresh(it.toInt()) },
                    display = { if (it == "0") "Off" else "Every ${it}s" })
            }
            SectionCard("Security") {
                ListRow("App lock", "Require biometrics or device credential to open KalMox",
                    trailing = { Switch(Settings.appLock, { Settings.updateAppLock(it) }) })
                Text("Server credentials are encrypted with a key held in the Android Keystore.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            }
            SectionCard("About") {
                Text("KalMox ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                Text("A Proxmox VE client for Android: manage nodes, VMs, containers, storage, backups, HA, firewall and more across clusters.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
