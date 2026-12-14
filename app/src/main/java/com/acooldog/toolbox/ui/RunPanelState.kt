package com.acooldog.toolbox.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

fun interface RunPanelStringCallback {
    fun onValue(value: String)
}

fun interface RunPanelBooleanCallback {
    fun onValue(value: Boolean)
}

fun interface RunPanelIntCallback {
    fun onValue(value: Int)
}

class RunPanelState {
    class PickerRoute(@JvmField val id: String, @JvmField val label: String)

    var routeLabel: String by mutableStateOf("")
    var editHint: String by mutableStateOf("")
    var toggleLabelRes: Int by mutableIntStateOf(0)
    var linkLabelRes: Int by mutableIntStateOf(0)
    var linkEnabled: Boolean by mutableStateOf(true)
    var collapsed: Boolean by mutableStateOf(true)
    var mode: Int by mutableIntStateOf(0)
    var speedText: String by mutableStateOf("15")
    var cadenceText: String by mutableStateOf("")
    var loopText: String by mutableStateOf("1")
    var speedFloat: Boolean by mutableStateOf(true)
    var liveEditChecked: Boolean by mutableStateOf(false)
    var inTransition: Boolean by mutableStateOf(false)
    var queuedCount: Int by mutableIntStateOf(0)
    var pickerVisible: Boolean by mutableStateOf(false)
    var pickerSwitchMode: Boolean by mutableStateOf(false)
    var pickerRoutes: List<PickerRoute> by mutableStateOf(emptyList())
    var completionVisible: Boolean by mutableStateOf(false)

    var sessionActive: Boolean by mutableStateOf(false)
    var onEnd: Runnable? = null
    var onToggle: Runnable? = null
    var onLoad: Runnable? = null
    var onSettings: Runnable? = null
    var onLink: Runnable? = null
    var onCollapseToggle: Runnable? = null
    var onCollapseChange: RunPanelBooleanCallback? = null
    var onSpeedChange: RunPanelStringCallback? = null
    var onCadenceChange: RunPanelStringCallback? = null
    var onLoopChange: RunPanelStringCallback? = null
    var onSpeedFloatChange: RunPanelBooleanCallback? = null
    var onModeChange: RunPanelIntCallback? = null
    var onLiveEditChange: RunPanelBooleanCallback? = null
    var onPickRoute: RunPanelStringCallback? = null
    var onSwitchRoute: RunPanelStringCallback? = null
    var onEnqueueRoute: RunPanelStringCallback? = null
    var onClearQueue: Runnable? = null
    var onCompletionAck: Runnable? = null
}