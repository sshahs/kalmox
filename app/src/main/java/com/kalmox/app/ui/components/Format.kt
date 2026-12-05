package com.kalmox.app.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

fun fmtBytes(b: Number?, decimals: Int = 1): String {
    val v = b?.toDouble() ?: return "-"
    if (abs(v) < 1024) return "${v.toLong()} B"
    val units = listOf("KiB", "MiB", "GiB", "TiB", "PiB")
    var x = v
    var i = -1
    while (abs(x) >= 1024 && i < units.size - 1) { x /= 1024; i++ }
    return "%.${decimals}f %s".format(x, units[i])
}

fun fmtRate(b: Number?): String = if (b == null) "-" else fmtBytes(b) + "/s"

fun fmtPct(f: Double?, decimals: Int = 1): String = if (f == null) "-" else "%.${decimals}f%%".format(f * 100)

fun fmtUptime(sec: Long?): String {
    if (sec == null || sec <= 0) return "-"
    val d = sec / 86400
    val h = (sec % 86400) / 3600
    val m = (sec % 3600) / 60
    return buildString {
        if (d > 0) append("${d}d ")
        if (d > 0 || h > 0) append("${h}h ")
        append("${m}m")
    }
}

fun fmtTime(epoch: Long?, pattern: String = "yyyy-MM-dd HH:mm:ss"): String {
    if (epoch == null || epoch <= 0) return "-"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epoch * 1000))
}

fun fmtDuration(sec: Long?): String {
    if (sec == null || sec < 0) return "-"
    if (sec < 60) return "${sec}s"
    if (sec < 3600) return "${sec / 60}m ${sec % 60}s"
    return "${sec / 3600}h ${(sec % 3600) / 60}m"
}

fun ratio(used: Number?, total: Number?): Float {
    val u = used?.toDouble() ?: return 0f
    val t = total?.toDouble() ?: return 0f
    if (t <= 0) return 0f
    return (u / t).toFloat().coerceIn(0f, 1f)
}

/** Parses Proxmox property strings like "local-lvm:vm-100-disk-0,size=32G,ssd=1". */
fun parsePropString(s: String): Map<String, String> = s.split(',').mapIndexedNotNull { i, part ->
    val eq = part.indexOf('=')
    when {
        eq > 0 -> part.substring(0, eq) to part.substring(eq + 1)
        i == 0 && part.isNotBlank() -> "_" to part
        else -> null
    }
}.toMap()

/** Parses a size like 32G / 512M / 1T into bytes. */
fun parseSize(s: String?): Long? {
    if (s.isNullOrBlank()) return null
    val m = Regex("^([0-9.]+)\\s*([KMGTP]?)").find(s.trim().uppercase()) ?: return null
    val n = m.groupValues[1].toDoubleOrNull() ?: return null
    val mul = when (m.groupValues[2]) {
        "K" -> 1L shl 10; "M" -> 1L shl 20; "G" -> 1L shl 30; "T" -> 1L shl 40; "P" -> 1L shl 50
        else -> 1L
    }
    return (n * mul).toLong()
}
