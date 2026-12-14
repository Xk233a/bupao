package com.acooldog.toolbox.ui

import android.app.Activity
import android.net.Uri
import androidx.compose.runtime.*
import com.acooldog.toolbox.config.SimulationPrefsStore
import com.acooldog.toolbox.mystery.domain.MysteryFeatureConfig
import com.acooldog.toolbox.mystery.ui.MysteryPrefsBridge
import com.acooldog.toolbox.route.domain.model.RouteDefinition
import java.util.function.BooleanSupplier
import java.util.function.Supplier
import kotlin.math.roundToInt
import ui.feice.mochi.basic.MochiSheetState

/** Editing, downloading a preset and auditioning a tone never mutate the running session. */
class SimulationDraft(store: SimulationPrefsStore, panel: RunPanelState, tone: String) {
    var mode by mutableIntStateOf(panel.mode)
    var speed by mutableStateOf(panel.speedText.trim())
    var cadence by mutableStateOf(panel.cadenceText.trim())
    var ratio by mutableStateOf(store.routeLinkRatioNumerator)
    var steps by mutableStateOf(store.routeStepsPerMeter)
    var loops by mutableStateOf(panel.loopText.trim())
    var network by mutableStateOf(store.isNetworkSimulationEnabled)
    var satellites by mutableIntStateOf(store.nmeaSatelliteCount)
    var quality by mutableIntStateOf(store.nmeaSignalQuality)
    var hdop by mutableIntStateOf((store.nmeaHdop * 10).roundToInt())
    var interval by mutableIntStateOf(store.locationUpdateIntervalMillis / 100)
    var dynamic by mutableStateOf(panel.speedFloat)
    var intensity by mutableStateOf(store.routeIntensityVariationRange)
    var frequency by mutableIntStateOf((store.routeIntensityVariationFrequency * 100).roundToInt())
    var path by mutableStateOf(store.isRouteNaturalPathVariationEnabled)
    var amplitude by mutableStateOf(store.routePathVariationAmplitude)
    var altitude by mutableStateOf(store.isRouteNaturalAltitudeVariationEnabled)
    var base by mutableStateOf(store.routeAltitudeBaseMeters)
    var range by mutableStateOf(store.routeAltitudeVariationRange)
    var height by mutableStateOf(store.routeAltitudeVariationHeightCm)
    var probability by mutableIntStateOf((store.routeAltitudeVariationProbability * 100).roundToInt())
    var floating by mutableStateOf(store.isRouteFloatingWindowEnabled)
    var scale by mutableIntStateOf((store.routeFloatingWindowScale * 100).roundToInt())
    var size by mutableIntStateOf(store.routeFloatingWindowButtonSizeDp.roundToInt())
    var mystery: MysteryFeatureConfig by mutableStateOf(MysteryPrefsBridge.load(store))
    var toneTitle by mutableStateOf(tone)
    var toneUri: Uri? by mutableStateOf(null)
    enum class Loading { RINGTONES, PRESETS }
    var loading by mutableStateOf<Loading?>(null)
        private set
    var scanProgress by mutableFloatStateOf(0f)
    internal var sheet: MochiSheetState? = null

    // hide() changes isVisible immediately, before the dismissal animation finishes.
    fun beginLoading(request: Loading): Boolean {
        if (sheet?.isVisible != true || loading != null) return false
        loading = request
        scanProgress = 0f
        return true
    }

    fun finishLoading(): Boolean {
        loading = null
        return sheet?.isVisible == true
    }

    fun show(activity: Activity, routes: Supplier<List<RouteDefinition>?>, save: BooleanSupplier,
             ringtone: Runnable, upload: Runnable, download: Runnable, dismiss: Runnable) {
        activity.overlay { close ->
            SimulationSettingsSheet(this, routes, save, ringtone, upload, download) {
                dismiss.run()
                close()
            }
        }
    }
}
