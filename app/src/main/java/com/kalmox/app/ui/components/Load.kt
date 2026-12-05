package com.kalmox.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class LoadHandle<T>(private val scope: CoroutineScope, private val loader: suspend () -> T) {
    var data by mutableStateOf<T?>(null)
    var error by mutableStateOf<Throwable?>(null)
    var loading by mutableStateOf(false)

    suspend fun load(silent: Boolean = false) {
        if (!silent) loading = true
        try {
            data = loader()
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (!silent || data == null) error = e
        } finally {
            loading = false
        }
    }

    fun refresh() { scope.launch { load() } }
}

/**
 * Loads data with [loader], re-running when [keys] change. When [autoRefresh] is set the data is
 * silently refreshed every Settings.refreshSeconds while the screen is visible.
 */
@Composable
fun <T> rememberLoad(vararg keys: Any?, autoRefresh: Boolean = false, loader: suspend () -> T): LoadHandle<T> {
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(loader)
    val handle = remember(*keys) { LoadHandle(scope) { current() } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val interval = com.kalmox.app.data.Settings.refreshSeconds
    LaunchedEffect(handle, autoRefresh, interval) {
        if (handle.data == null) handle.load()
        if (autoRefresh && interval > 0) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(interval * 1000L)
                    handle.load(silent = true)
                }
            }
        }
    }
    return handle
}
