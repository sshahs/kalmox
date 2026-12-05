package com.kalmox.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kalmox.app.api.Session
import com.kalmox.app.ui.components.ConfirmDialog
import com.kalmox.app.ui.components.LocalActions
import com.kalmox.app.ui.components.StatusDot

@Composable
fun GuestIcon(type: String, status: String?, template: Boolean = false) {
    Box {
        Icon(
            when {
                template -> Icons.Default.ContentCopy
                type == "lxc" -> Icons.Default.Inventory2
                else -> Icons.Default.Computer
            },
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!template) StatusDot(status, Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp), size = 9)
    }
}

data class PowerAction(val cmd: String, val label: String, val confirm: Boolean)

fun powerActions(type: String, status: String?): List<PowerAction> {
    val running = status == "running"
    val paused = status == "paused" || status == "suspended"
    return buildList {
        if (!running && !paused) add(PowerAction("start", "Start", false))
        if (running) {
            add(PowerAction("shutdown", "Shutdown", true))
            add(PowerAction("reboot", "Reboot", true))
            if (type == "qemu") add(PowerAction("suspend", "Pause", false))
            add(PowerAction("stop", "Stop (force)", true))
            if (type == "qemu") add(PowerAction("reset", "Reset (hard)", true))
        }
        if (paused) {
            add(PowerAction("resume", "Resume", false))
            add(PowerAction("stop", "Stop (force)", true))
        }
    }
}

fun powerIcon(cmd: String) = when (cmd) {
    "start", "resume" -> Icons.Default.PlayArrow
    "shutdown" -> Icons.Default.PowerSettingsNew
    "reboot", "reset" -> Icons.Default.RestartAlt
    "suspend" -> Icons.Default.Pause
    else -> Icons.Default.Stop
}

/** Dropdown with power actions for a guest. */
@Composable
fun GuestPowerMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    node: String,
    type: String,
    vmid: Int,
    name: String,
    status: String?,
    onDone: () -> Unit = {},
) {
    val actions = LocalActions.current
    var confirm by remember { mutableStateOf<PowerAction?>(null) }
    fun exec(a: PowerAction) = actions.run("${a.label} $vmid", onDone) {
        Session.api.post("/nodes/$node/$type/$vmid/status/${a.cmd}")
    }
    DropdownMenu(expanded, onDismissRequest = onDismiss) {
        powerActions(type, status).forEach { a ->
            DropdownMenuItem(
                text = { Text(a.label) },
                leadingIcon = { Icon(powerIcon(a.cmd), null) },
                onClick = { onDismiss(); if (a.confirm) confirm = a else exec(a) },
            )
        }
    }
    confirm?.let { a ->
        ConfirmDialog(a.label, "${a.label} $vmid ($name)?", a.label, destructive = a.cmd in setOf("stop", "reset"),
            onDismiss = { confirm = null }) { exec(a) }
    }
}
