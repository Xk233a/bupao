package com.acooldog.toolbox.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.acooldog.toolbox.R
import com.acooldog.toolbox.route.domain.model.RouteDefinition
import java.util.function.BooleanSupplier
import java.util.function.Supplier
import kotlin.math.roundToInt
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.*
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.*
import ui.feice.mochi.theme.MochiTheme

@Composable
internal fun SimulationSettingsSheet(
    d: SimulationDraft, routes: Supplier<List<RouteDefinition>?>, save: BooleanSupplier,
    ringtone: Runnable, upload: Runnable, download: Runnable, close: () -> Unit,
) {
    val sheet = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Large))
    var query by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    DisposableEffect(d, sheet) {
        d.sheet = sheet
        sheet.show()
        onDispose { d.sheet = null }
    }
    LaunchedEffect(query) { scroll.scrollTo(0) }
    MochiSheet(state = sheet, onDismiss = close) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MochiSheetScaffold(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                scrollState = scroll,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                header = { RouteSheetHeader(stringResource(R.string.route_link_settings_title), sheet) },
            ) {
                MochiSearchBar(query = query, onQueryChange = { query = it }, onCancel = { query = "" },
                    placeholder = stringResource(R.string.route_settings_search_hint))
                val resources = androidx.compose.ui.platform.LocalContext.current.resources
                val matches = { ids: List<Int> -> query.isBlank() || ids.any { resources.getString(it).contains(query.trim(), true) } }
                val groups = listOf(
                    listOf(R.string.route_mode_speed, R.string.route_mode_cadence, R.string.route_link_ratio_label,
                        R.string.route_link_steps_per_meter_label, R.string.route_loop_label),
                    listOf(R.string.route_nmea_settings_title, R.string.route_network_simulation_label, R.string.route_nmea_signal_quality_label,
                        R.string.route_nmea_satellite_label, R.string.route_nmea_hdop_label, R.string.route_nmea_update_interval_label),
                    listOf(R.string.route_speed_float, R.string.route_dynamic_intensity_range_label, R.string.route_dynamic_intensity_frequency_label),
                    listOf(R.string.route_path_variation_label, R.string.route_path_variation_param_label),
                    listOf(R.string.route_altitude_variation_label, R.string.route_altitude_base_label, R.string.route_altitude_variation_range_label,
                        R.string.route_altitude_variation_height_label, R.string.route_altitude_variation_probability_label),
                    listOf(R.string.route_floating_window_label, R.string.route_floating_window_button_size_default),
                    listOf(R.string.route_mystery_title, R.string.route_mystery_mappings_title, R.string.route_mystery_entry_policy_label,
                        R.string.route_mystery_refresh_diagnostic),
                    listOf(R.string.route_link_ringtone_button, R.string.route_link_ringtone_help),
                    listOf(R.string.route_settings_upload_button, R.string.route_settings_download_button, R.string.route_settings_download_title),
                ).map(matches)
                if (groups.none { it }) Text(stringResource(R.string.app_search_null))
                if (groups[0]) MochiListSection(footer = stringResource(
                    if (d.mode == 0) R.string.route_link_ratio_help else R.string.route_link_mode_speed_only)) {
                    FormColumn {
                        MochiSegmentedControl(selectedIndex = d.mode, onSelect = { d.mode = it },
                            items = persistentListOf(stringResource(R.string.route_mode_speed), stringResource(R.string.route_mode_cadence)),
                            modifier = Modifier.fillMaxWidth())
                        if (d.mode == 0) {
                            Numeric(R.string.route_speed_label, d.speed, stringResource(R.string.route_speed_unit)) { d.speed = it }
                        } else {
                            Numeric(R.string.route_cadence_label, d.cadence, stringResource(R.string.route_cadence_unit)) { d.cadence = it }
                        }
                        Numeric(R.string.route_link_ratio_label, d.ratio, if (d.mode == 0) " : ${d.speed}" else "") { d.ratio = it }
                        Numeric(R.string.route_link_steps_per_meter_label, d.steps) { d.steps = it }
                        Numeric(R.string.route_loop_label, d.loops, integer = true) { d.loops = it }
                    }
                }
                if (groups[1]) SignalSection(d)
                if (groups[2]) OptionalGroup(R.string.route_speed_float, R.string.route_dynamic_intensity_help, d.dynamic, { d.dynamic = it }) {
                    Numeric(R.string.route_dynamic_intensity_range_label, d.intensity, stringResource(R.string.route_speed_unit)) { d.intensity = it }
                    SliderRow(R.string.route_dynamic_intensity_frequency_label, d.frequency, 0..100,
                        stringResource(R.string.route_dynamic_intensity_frequency_value, d.frequency / 100f)) { d.frequency = it }
                }
                if (groups[3]) OptionalGroup(R.string.route_path_variation_label, R.string.route_path_variation_help, d.path, { d.path = it }) {
                    Numeric(R.string.route_path_variation_param_label, d.amplitude, stringResource(R.string.route_distance_unit)) { d.amplitude = it }
                }
                if (groups[4]) OptionalGroup(R.string.route_altitude_variation_label, R.string.route_altitude_variation_help, d.altitude, { d.altitude = it }) {
                    Numeric(R.string.route_altitude_base_label, d.base, stringResource(R.string.route_distance_unit)) { d.base = it }
                    Numeric(R.string.route_altitude_variation_range_label, d.range, stringResource(R.string.route_distance_unit)) { d.range = it }
                    Numeric(R.string.route_altitude_variation_height_label, d.height, stringResource(R.string.route_altitude_variation_height_unit)) { d.height = it }
                    SliderRow(R.string.route_altitude_variation_probability_label, d.probability, 0..100,
                        stringResource(R.string.route_altitude_variation_probability_value, d.probability / 100f)) { d.probability = it }
                }
                if (groups[5]) OptionalGroup(R.string.route_floating_window_label, R.string.route_floating_window_help, d.floating, { d.floating = it }) {
                    SliderRow(0, d.scale, 35..90, stringResource(R.string.route_floating_window_scale_format, d.scale)) { d.scale = it }
                    SliderRow(0, d.size, 32..72, stringResource(R.string.route_floating_window_button_size_format, d.size)) { d.size = it }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxWidth(d.scale / 100f).height(180.dp)) {
                            FloatingCard(stringResource(R.string.route_floating_window_title), d.size) {
                                MochiIonicon("map", size = 32.dp, tint = MochiTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                if (groups[6]) MysterySection(d, routes)
                val busy = d.loading != null
                if (groups[7]) MochiListSection(footer = stringResource(R.string.route_link_ringtone_help)) {
                    val scanning = d.loading == SimulationDraft.Loading.RINGTONES
                    MochiListRow(title = stringResource(R.string.route_link_ringtone_button),
                        subtitle = if (scanning) stringResource(R.string.route_link_loading_ringtones) else d.toneTitle,
                        loading = scanning, chevron = !scanning, onClick = ringtone::run, enabled = !busy)
                    if (scanning) MochiProgressBar(d.scanProgress, Modifier.fillMaxWidth().padding(16.dp))
                }
                if (groups[8]) MochiListSection {
                    val downloading = d.loading == SimulationDraft.Loading.PRESETS
                    MochiListRow(title = stringResource(R.string.route_settings_upload_button), onClick = upload::run, chevron = true, enabled = !busy)
                    MochiListRow(title = stringResource(R.string.route_settings_download_button), onClick = download::run,
                        subtitle = if (downloading) stringResource(R.string.route_settings_download_loading) else null,
                        loading = downloading, chevron = !downloading, enabled = !busy)
                }
            }
            MochiButton(onClick = { if (sheet.isVisible && save.asBoolean) sheet.hide() }, style = MochiButtonStyle.Filled,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                Text(stringResource(R.string.route_link_settings_confirm))
            }
        }
    }
}

@Composable
private fun SignalSection(d: SimulationDraft) {
    MochiListSection(header = stringResource(R.string.route_nmea_settings_title)) {
        ToggleRow(R.string.route_network_simulation_label, d.network) { d.network = it }
        FormColumn {
            SliderRow(R.string.route_nmea_satellite_label, d.satellites, 1..12,
                stringResource(R.string.route_nmea_satellite_value, d.satellites)) { d.satellites = it }
            Text(stringResource(R.string.route_nmea_signal_quality_label), style = MochiTheme.textStyles.subhead)
            MochiSegmentedControl(selectedIndex = 2 - d.quality, onSelect = { d.quality = 2 - it },
                items = persistentListOf(stringResource(R.string.route_nmea_signal_quality_strong),
                    stringResource(R.string.route_nmea_signal_quality_medium), stringResource(R.string.route_nmea_signal_quality_weak)),
                modifier = Modifier.fillMaxWidth())
            SliderRow(R.string.route_nmea_hdop_label, d.hdop, 5..30,
                stringResource(R.string.route_nmea_hdop_value, d.hdop / 10f)) { d.hdop = it }
            SliderRow(R.string.route_nmea_update_interval_label, d.interval, 1..20,
                stringResource(R.string.route_nmea_update_interval_value, d.interval * 100)) { d.interval = it }
        }
    }
}

@Composable
private fun OptionalGroup(title: Int, help: Int, checked: Boolean, change: (Boolean) -> Unit, content: @Composable () -> Unit) {
    MochiListSection(footer = if (checked) stringResource(help) else null) {
        ToggleRow(title, checked, change)
        if (checked) FormColumn(content)
    }
}

@Composable
internal fun ToggleRow(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
    MochiListRow(title = stringResource(label), trailing = { MochiSwitch(checked, change) })
}

@Composable
private fun FormColumn(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}

@Composable
private fun Numeric(label: Int, text: String, suffix: String = "", integer: Boolean = false, change: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), Modifier.weight(1f), style = MochiTheme.textStyles.subhead)
        MochiTextField(value = text, onValueChange = change, modifier = Modifier.weight(1f), clearButton = false,
            keyboardOptions = KeyboardOptions(keyboardType = if (integer) KeyboardType.Number else KeyboardType.Decimal))
        if (suffix.isNotEmpty()) Text(suffix, style = MochiTheme.textStyles.footnote, color = MochiTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SliderRow(label: Int, value: Int, range: IntRange, display: String, change: (Int) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (label != 0) Text(stringResource(label), Modifier.weight(1f), style = MochiTheme.textStyles.subhead)
            Text(display, style = MochiTheme.textStyles.subhead, color = MochiTheme.colorScheme.primary)
        }
        MochiSlider(value.toFloat(), { change(it.roundToInt().coerceIn(range)) }, Modifier.fillMaxWidth(),
            valueRange = range.first.toFloat()..range.last.toFloat(), steps = range.last - range.first - 1)
    }
}
