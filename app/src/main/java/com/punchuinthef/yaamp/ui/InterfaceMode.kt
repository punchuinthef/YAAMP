package com.punchuinthef.yaamp.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

internal enum class InterfaceMode(val label: String, val description: String) {
    AUTOMATIC("Automatic", "Adapt to available window space"),
    MOBILE("Mobile", "Use the existing touch-first interface"),
    DESKTOP("Desktop", "Prefer the desktop interface when available")
}

internal fun resolveInterfaceMode(mode: InterfaceMode, widthDp: Int, heightDp: Int): InterfaceMode =
    if (mode == InterfaceMode.AUTOMATIC) {
        if (widthDp >= 840 && heightDp >= 480) InterfaceMode.DESKTOP else InterfaceMode.MOBILE
    } else mode

private fun interfacePreferences(context: Context) =
    context.getSharedPreferences("yaamp_interface", Context.MODE_PRIVATE)

private fun readInterfaceMode(prefs: SharedPreferences): InterfaceMode =
    InterfaceMode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: InterfaceMode.AUTOMATIC

internal fun saveInterfaceMode(context: Context, mode: InterfaceMode) {
    interfacePreferences(context).edit().putString("mode", mode.name).apply()
}

@Composable
internal fun rememberInterfaceMode(): InterfaceMode {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { interfacePreferences(context) }
    var mode by remember(prefs) { mutableStateOf(readInterfaceMode(prefs)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "mode") mode = readInterfaceMode(prefs)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        mode = readInterfaceMode(prefs)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return mode
}

@Composable
internal fun currentInterfaceMode(): InterfaceMode {
    val configuration = LocalConfiguration.current
    return resolveInterfaceMode(rememberInterfaceMode(), configuration.screenWidthDp, configuration.screenHeightDp)
}
