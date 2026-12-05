package com.kalmox.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.kalmox.app.data.Settings
import com.kalmox.app.data.ThemeMode

val Orange = Color(0xFFE57000)
val Running = Color(0xFF22C55E)
val Stopped = Color(0xFF9CA3AF)
val Warning = Color(0xFFF59E0B)
val Danger = Color(0xFFEF4444)
val Paused = Color(0xFF3B82F6)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF9A3D),
    onPrimary = Color(0xFF3A1A00),
    primaryContainer = Color(0xFF5A2D00),
    onPrimaryContainer = Color(0xFFFFDCC2),
    secondary = Color(0xFF8DB4E8),
    background = Color(0xFF101418),
    surface = Color(0xFF101418),
    surfaceVariant = Color(0xFF2A3038),
    surfaceContainer = Color(0xFF1A1F25),
    surfaceContainerHigh = Color(0xFF22282F),
)

private val Light = lightColorScheme(
    primary = Color(0xFFB45500),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCC2),
    onPrimaryContainer = Color(0xFF3A1A00),
    secondary = Color(0xFF2E5C8A),
)

@Composable
fun KalMoxTheme(content: @Composable () -> Unit) {
    val dark = when (Settings.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val ctx = LocalContext.current
    val scheme = when {
        Settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
