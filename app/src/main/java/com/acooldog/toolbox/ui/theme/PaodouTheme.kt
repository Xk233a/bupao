package com.acooldog.toolbox.ui.theme

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.preference.PreferenceManager
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController

private val BrandKeyColor = Color(0xFF00838F)

const val PREF_APPEARANCE_MODE = "setting_appearance_mode"
const val PREF_APPEARANCE_MONET = "setting_appearance_monet"

private const val MODE_SYSTEM = "system"
private const val MODE_LIGHT = "light"
private const val MODE_DARK = "dark"

private fun readAppearance(prefs: SharedPreferences): Pair<String, Boolean> {
    val mode = prefs.getString(PREF_APPEARANCE_MODE, MODE_SYSTEM) ?: MODE_SYSTEM
    return mode to prefs.getBoolean(PREF_APPEARANCE_MONET, true)
}

private fun resolveMode(mode: String, monet: Boolean): ColorSchemeMode = when {
    mode == MODE_LIGHT && monet -> ColorSchemeMode.MonetLight
    mode == MODE_DARK && monet -> ColorSchemeMode.MonetDark
    mode == MODE_LIGHT -> ColorSchemeMode.Light
    mode == MODE_DARK -> ColorSchemeMode.Dark
    monet -> ColorSchemeMode.MonetSystem
    else -> ColorSchemeMode.System
}

@Composable
fun PaodouTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var appearance by remember { mutableStateOf(readAppearance(prefs)) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { shared, _ ->
            appearance = readAppearance(shared)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val controller = remember { ThemeController(colorSchemeMode = ColorSchemeMode.System, keyColor = BrandKeyColor) }
    val (mode, monet) = appearance
    controller.colorSchemeMode = resolveMode(mode, monet)

    ProvideMochiOverscroll {
        MochiTheme(controller = controller, content = content)
    }
}
