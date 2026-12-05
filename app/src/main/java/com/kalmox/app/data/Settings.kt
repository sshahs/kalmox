package com.kalmox.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode { SYSTEM, LIGHT, DARK }

object Settings {
    private lateinit var prefs: SharedPreferences

    var theme by mutableStateOf(ThemeMode.SYSTEM)
        private set
    var dynamicColor by mutableStateOf(true)
        private set
    var refreshSeconds by mutableIntStateOf(5)
        private set
    var appLock by mutableStateOf(false)
        private set
    var lastServerId by mutableStateOf<String?>(null)
        private set

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", "SYSTEM")!!) }.getOrDefault(ThemeMode.SYSTEM)
        dynamicColor = prefs.getBoolean("dynamic", true)
        refreshSeconds = prefs.getInt("refresh", 5)
        appLock = prefs.getBoolean("lock", false)
        lastServerId = prefs.getString("last", null)
    }

    fun updateTheme(t: ThemeMode) { theme = t; prefs.edit().putString("theme", t.name).apply() }
    fun updateDynamic(b: Boolean) { dynamicColor = b; prefs.edit().putBoolean("dynamic", b).apply() }
    fun updateRefresh(s: Int) { refreshSeconds = s; prefs.edit().putInt("refresh", s).apply() }
    fun updateAppLock(b: Boolean) { appLock = b; prefs.edit().putBoolean("lock", b).apply() }
    fun updateLastServer(id: String?) { lastServerId = id; prefs.edit().putString("last", id).apply() }
}
