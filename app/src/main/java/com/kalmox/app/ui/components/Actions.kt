package com.kalmox.app.ui.components

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.kalmox.app.api.Session
import com.kalmox.app.api.Upid
import com.kalmox.app.api.asStr
import com.kalmox.app.api.s
import com.kalmox.app.api.obj
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

data class RunningTask(val label: String, val upid: String)

/** Executes API actions, follows resulting tasks and reports results via snackbar. */
class Actions(
    val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
    private val openTask: (node: String, upid: String) -> Unit,
) {
    val running = mutableStateListOf<RunningTask>()
    var busy by mutableStateOf(false)
        private set

    fun toast(msg: String) {
        scope.launch { snackbar.showSnackbar(msg, withDismissAction = true) }
    }

    fun run(label: String, onDone: (() -> Unit)? = null, block: suspend () -> JsonElement?) {
        scope.launch {
            busy = true
            try {
                val result = block()
                val upid = Upid.parse(result.asStr)
                if (upid != null) {
                    val rt = RunningTask(label, upid.raw)
                    running.add(rt)
                    scope.launch { snackbar.showSnackbar("$label started", duration = SnackbarDuration.Short) }
                    busy = false
                    val status = follow(upid)
                    running.remove(rt)
                    onDone?.invoke()
                    val ok = status == "OK"
                    val r = snackbar.showSnackbar(
                        if (ok) "$label: completed" else "$label: ${status ?: "unknown"}",
                        actionLabel = "Log",
                        withDismissAction = true,
                        duration = SnackbarDuration.Long,
                    )
                    if (r == SnackbarResult.ActionPerformed) openTask(upid.node, upid.raw)
                } else {
                    busy = false
                    onDone?.invoke()
                    snackbar.showSnackbar("$label: done", duration = SnackbarDuration.Short)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                busy = false
                snackbar.showSnackbar("$label failed: ${e.message}", withDismissAction = true, duration = SnackbarDuration.Long)
            } finally {
                busy = false
            }
        }
    }

    private suspend fun follow(upid: Upid): String? {
        var errors = 0
        while (true) {
            delay(1500)
            try {
                val st = Session.api.get("/nodes/${upid.node}/tasks/${upid.raw}/status").obj
                if (st.s("status") == "stopped") return st.s("exitstatus")
                errors = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (++errors > 10) return "status unknown (${e.message})"
            }
        }
    }
}

val LocalActions = staticCompositionLocalOf<Actions> { error("Actions not provided") }
