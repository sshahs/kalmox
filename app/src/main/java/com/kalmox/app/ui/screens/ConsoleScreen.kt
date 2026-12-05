package com.kalmox.app.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.net.http.SslCertificate
import android.net.http.SslError
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.kalmox.app.api.Session
import com.kalmox.app.api.sha256Fingerprint
import com.kalmox.app.ui.components.EmptyBox
import java.io.ByteArrayInputStream
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/**
 * Opens the Proxmox noVNC / xterm.js console in a WebView, authenticated with the session ticket.
 * type: qemu, lxc, shell (node) or upgrade (node apt upgrade).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ConsoleScreen(node: String, type: String, vmid: Int?) {
    val client = Session.client ?: return
    var viewer by rememberSaveable { mutableStateOf(if (type == "qemu") "novnc" else "xtermjs") }
    var menu by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    val base = client.baseWebUrl
    val consoleType = when (type) { "qemu" -> "kvm"; "lxc" -> "lxc"; "upgrade" -> "cmd"; else -> "shell" }
    val url = buildString {
        append("$base/?console=$consoleType&$viewer=1&node=$node")
        if (vmid != null) append("&vmid=$vmid")
        if (type == "upgrade") append("&cmd=upgrade")
        if (viewer == "novnc") append("&resize=scale")
    }

    Screen(
        title = when (type) { "qemu", "lxc" -> "Console $vmid"; "upgrade" -> "Upgrade $node"; else -> "Shell $node" },
        subtitle = if (viewer == "novnc") "noVNC" else "xterm.js",
        actions = {
            IconButton(onClick = {
                webView?.let { wv ->
                    wv.requestFocus()
                    (wv.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                        .showSoftInput(wv, InputMethodManager.SHOW_IMPLICIT)
                }
            }) { Icon(Icons.Default.Keyboard, "Keyboard") }
            IconButton(onClick = { webView?.reload() }) { Icon(Icons.Default.Refresh, "Reload") }
            if (type != "qemu") Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("xterm.js") }, onClick = { menu = false; viewer = "xtermjs" })
                    DropdownMenuItem(text = { Text("noVNC") }, onClick = { menu = false; viewer = "novnc" })
                }
            }
        },
    ) { pad ->
        if (client.isTokenAuth) {
            Box(Modifier.padding(pad)) {
                EmptyBox("The console requires a password login. API tokens cannot open VNC or terminal sessions through the web console.")
            }
            return@Screen
        }
        val ticket = client.ticket
        val trusted = client.profile.trustedFingerprints
        AndroidView(
            modifier = Modifier.fillMaxSize().padding(pad).imePadding(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                            val fp = runCatching {
                                val bytes = SslCertificate.saveState(error.certificate).getByteArray("x509-certificate")!!
                                val cert = CertificateFactory.getInstance("X.509")
                                    .generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
                                sha256Fingerprint(cert)
                            }.getOrNull()
                            if (fp != null && trusted.any { it.equals(fp, true) }) handler.proceed() else handler.cancel()
                        }
                    }
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(this, true)
                    if (ticket != null) cm.setCookie(base, "PVEAuthCookie=$ticket; Path=/; Secure")
                    cm.flush()
                    webView = this
                    tag = url
                    loadUrl(url)
                }
            },
            update = { wv -> if (wv.tag != url) { wv.tag = url; wv.loadUrl(url) } },
        )
        DisposableEffect(Unit) {
            onDispose { webView?.destroy() }
        }
    }
}
