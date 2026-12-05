package com.kalmox.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.kalmox.app.api.Session
import com.kalmox.app.api.d
import com.kalmox.app.api.objList
import kotlinx.serialization.json.JsonObject

data class Series(val name: String, val color: Color, val values: List<Double?>)

@Composable
fun LineChart(
    title: String,
    series: List<Series>,
    format: (Double) -> String,
    fixedMax: Double? = null,
    fill: Boolean = true,
) {
    val max = fixedMax ?: (series.flatMap { it.values }.filterNotNull().maxOrNull() ?: 0.0).let { if (it <= 0) 1.0 else it * 1.1 }
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text("max ${format(max)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val w = size.width
            val h = size.height
            for (i in 0..4) {
                val y = h * i / 4f
                drawLine(grid, Offset(0f, y), Offset(w, y), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            }
            series.forEach { s ->
                val n = s.values.size
                if (n < 2) return@forEach
                val path = Path()
                val fillPath = Path()
                var started = false
                var firstX = 0f
                var lastX = 0f
                s.values.forEachIndexed { i, v ->
                    if (v == null) return@forEachIndexed
                    val x = w * i / (n - 1).toFloat()
                    val y = h - (v / max * h).toFloat().coerceIn(0f, h)
                    if (!started) {
                        path.moveTo(x, y); fillPath.moveTo(x, h); fillPath.lineTo(x, y); started = true; firstX = x
                    } else {
                        path.lineTo(x, y); fillPath.lineTo(x, y)
                    }
                    lastX = x
                }
                if (started) {
                    if (fill) {
                        fillPath.lineTo(lastX, h); fillPath.lineTo(firstX, h); fillPath.close()
                        drawPath(fillPath, s.color.copy(alpha = 0.15f))
                    }
                    drawPath(path, s.color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            series.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(s.color))
                    Spacer(Modifier.width(4.dp))
                    val last = s.values.lastOrNull { it != null }
                    Text("${s.name}: ${last?.let(format) ?: "-"}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

val Timeframes = listOf("hour", "day", "week", "month", "year")

/** Loads and displays RRD charts for a node or guest. [path] is e.g. /nodes/pve/qemu/100 */
@Composable
fun RrdCharts(path: String, isNode: Boolean) {
    var tf by rememberSaveable { mutableStateOf("hour") }
    val h = rememberLoad(path, tf, autoRefresh = true) {
        Session.api.get("$path/rrddata", mapOf("timeframe" to tf, "cf" to "AVERAGE")).objList
    }
    SectionCard("Performance") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Timeframes.forEach { t -> FilterChip(selected = tf == t, onClick = { tf = t }, label = { Text(t) }) }
        }
        val data = h.data
        when {
            data != null -> RrdContent(data, isNode)
            h.error != null -> Text(h.error?.message ?: "", color = MaterialTheme.colorScheme.error)
            else -> Loading()
        }
    }
}

@Composable
private fun RrdContent(data: List<JsonObject>, isNode: Boolean) {
    val c1 = MaterialTheme.colorScheme.primary
    val c2 = Color(0xFF60A5FA)
    val c3 = Color(0xFFA78BFA)
    fun col(k: String) = data.map { it.d(k) }
    LineChart("CPU", listOf(Series("cpu", c1, col("cpu").map { it?.times(100) })) +
        if (isNode) listOf(Series("iowait", c2, col("iowait").map { it?.times(100) })) else emptyList(),
        { "%.1f%%".format(it) }, fixedMax = 100.0)
    if (isNode) {
        LineChart("Load average", listOf(Series("load", c1, col("loadavg"))), { "%.2f".format(it) })
        LineChart("Memory", listOf(
            Series("total", c2, col("memtotal")),
            Series("used", c1, col("memused")),
        ), { fmtBytes(it) })
        LineChart("Network", listOf(Series("in", c1, col("netin")), Series("out", c2, col("netout"))), { fmtRate(it) })
        LineChart("Root FS", listOf(Series("used", c1, col("rootused")), Series("total", c2, col("roottotal"))), { fmtBytes(it) })
    } else {
        LineChart("Memory", listOf(Series("max", c2, col("maxmem")), Series("used", c1, col("mem"))), { fmtBytes(it) })
        LineChart("Network", listOf(Series("in", c1, col("netin")), Series("out", c2, col("netout"))), { fmtRate(it) })
        LineChart("Disk IO", listOf(Series("read", c1, col("diskread")), Series("write", c3, col("diskwrite"))), { fmtRate(it) })
    }
}
