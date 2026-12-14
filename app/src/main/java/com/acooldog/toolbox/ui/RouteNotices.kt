package com.acooldog.toolbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.rememberMochiToastState

/** One host per map activity, shared by the map panels and their dialogs. */
class RouteNotices {
    private var state: MochiToastState? = null

    @Composable
    fun Host() {
        val current = rememberMochiToastState()
        DisposableEffect(current) {
            state = current
            onDispose { state = null }
        }
        MochiToastHost(current)
    }

    fun show(message: String): Boolean {
        val host = state ?: return false
        host.show(message)
        return true
    }
}
