package com.acooldog.toolbox.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.acooldog.toolbox.R
import com.acooldog.toolbox.utils.GoUtils
import com.acooldog.toolbox.mystery.domain.*
import com.acooldog.toolbox.mystery.service.MysteryMonitorBridge
import com.acooldog.toolbox.route.domain.model.RouteDefinition
import java.util.Date
import java.util.function.Supplier
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.*
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.*
import ui.feice.mochi.theme.MochiTheme

@Composable
internal fun MysterySection(draft: SimulationDraft, provider: Supplier<List<RouteDefinition>?>) {
    val context = LocalContext.current
    val config = draft.mystery
    val mappings = config.mappings
    val routes = provider.get().orEmpty()
    var editor by remember { mutableStateOf<CheckpointRouteMapping?>(null) }
    var editing by remember { mutableStateOf(false) }
    val noRoutes = stringResource(R.string.route_mystery_no_routes_available)
    val duplicate = stringResource(R.string.route_mystery_checkpoint_duplicate)
    fun edit(mapping: CheckpointRouteMapping?) {
        if (routes.isEmpty()) GoUtils.DisplayToast(context, noRoutes)
        else {
            editor = mapping
            editing = true
        }
    }
    fun update(items: List<CheckpointRouteMapping>) {
        draft.mystery = MysteryFeatureConfig(config.isEnabled, config.entryPolicy, items)
    }
    MochiListSection(footer = stringResource(R.string.route_mystery_subtitle)) {
        ToggleRow(R.string.route_mystery_title, config.isEnabled) {
            draft.mystery = MysteryFeatureConfig(it, config.entryPolicy, mappings)
        }
    }
    if (!config.isEnabled) return
    MochiListSection(header = stringResource(R.string.route_mystery_entry_policy_label),
        footer = stringResource(R.string.route_mystery_entry_policy_help)) {
        for (policy in listOf(MysteryEntryPolicy.NEAREST_POINT, MysteryEntryPolicy.ROUTE_START)) {
            MochiListRow(title = stringResource(if (policy == MysteryEntryPolicy.ROUTE_START)
                R.string.route_mystery_entry_policy_start else R.string.route_mystery_entry_policy_nearest),
                checked = config.entryPolicy == policy, onClick = { draft.mystery = MysteryFeatureConfig(true, policy, mappings) })
        }
    }
    MochiListSection(header = stringResource(R.string.route_mystery_mappings_title),
        footer = stringResource(R.string.route_mystery_mappings_help)) {
        if (mappings.isEmpty()) MochiListRow(title = stringResource(R.string.route_mystery_mappings_empty), enabled = false)
        mappings.forEach { mapping ->
            val route = routes.find { it.id == mapping.routeId }
            MochiListRow(title = mapping.checkpointName, subtitle = route?.name ?: stringResource(R.string.route_mystery_route_missing),
                destructive = route == null, onClick = { edit(mapping) }, trailing = {
                    MochiIconButton(onClick = { update(mappings - mapping) }, style = MochiButtonStyle.Text) {
                        MochiIonicon("trash", contentDescription = stringResource(R.string.route_mystery_delete), tint = MochiTheme.colorScheme.error)
                    }
                })
        }
        MochiListRow(title = stringResource(R.string.route_mystery_add_mapping), onClick = { edit(null) }, chevron = true)
    }
    var diagnostic by remember { mutableStateOf(diagnosticText(context)) }
    MochiListSection {
        Text(diagnostic, Modifier.padding(16.dp), style = MochiTheme.textStyles.footnote)
        MochiListRow(title = stringResource(R.string.route_mystery_refresh_diagnostic), onClick = { diagnostic = diagnosticText(context) })
    }
    if (editing) {
        var name by remember { mutableStateOf(editor?.checkpointName.orEmpty()) }
        var selected by remember { mutableStateOf(routes.find { it.id == editor?.routeId } ?: routes.firstOrNull()) }
        var picking by remember { mutableStateOf(false) }
        MochiDialog(visible = true, onDismissRequest = { editing = false },
            title = stringResource(if (editor == null) R.string.route_mystery_add_mapping_title else R.string.route_mystery_edit_mapping_title),
            actions = persistentListOf(
                MochiDialogAction(stringResource(R.string.route_share_cancel), MochiDialogActionRole.Cancel),
                MochiDialogAction(stringResource(R.string.route_link_settings_confirm), MochiDialogActionRole.Primary,
                    enabled = name.isNotBlank() && selected != null, onClick = {
                        val key = name.trim()
                        if (mappings.any { it !== editor && it.checkpointName == key }) {
                            GoUtils.DisplayToast(context, duplicate)
                        }
                        update(mappings.filterNot { it === editor || it.checkpointName == key } + CheckpointRouteMapping(key, selected!!.id))
                    }),
            )) {
            Column {
                MochiDialogTextField(name, { name = it }, placeholder = stringResource(R.string.route_mystery_checkpoint_hint))
                MochiListRow(title = stringResource(R.string.route_mystery_select_route_label), subtitle = selected?.name,
                    onClick = { picking = true }, chevron = true)
            }
        }
        if (picking) ChoiceSheet(stringResource(R.string.route_mystery_select_route_label), routes.map { it.name },
            onSelect = { selected = routes[it] }, close = { picking = false })
    }
}

private fun diagnosticText(context: Context): String {
    val status = MysteryMonitorBridge.getInstance().diagnosticStatus
    val time = Date(status.updatedAtMillis)
    return context.getString(R.string.route_mystery_diagnostic_summary,
        context.getString(if (status.running) R.string.monitor_active else R.string.monitor_inactive), status.sessionMessage,
        if (status.width > 0) "${status.width}×${status.height}" else "—", status.frameState.label,
        status.ocrPreview.ifEmpty { "—" }, status.checkpoints?.activeCheckpoints ?: "—",
        status.checkpoints?.completedCheckpoints ?: "—", status.decision.ifEmpty { "—" }, status.lastAction.ifEmpty { "—" },
        if (status.updatedAtMillis == 0L) "—" else DateFormat.getDateFormat(context).format(time) + " " + DateFormat.getTimeFormat(context).format(time))
}
