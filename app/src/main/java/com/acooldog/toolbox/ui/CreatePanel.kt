package com.acooldog.toolbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.acooldog.toolbox.R
import com.acooldog.toolbox.BaseActivity
import com.acooldog.toolbox.ui.theme.PaodouTheme
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.theme.MochiTheme

object CreatePanelBinding {
    @JvmStatic
    fun bindTop(view: ComposeView, state: CreatePanelState) {
        view.setContent {
            PaodouTheme {
                CreateTopPanel(state)
                (view.context as? BaseActivity)?.routeNotices?.Host()
            }
        }
    }

    @JvmStatic
    fun bindBottom(view: ComposeView, state: CreatePanelState) {
        view.setContent {
            PaodouTheme {
                CreateBottomPanel(state)
            }
        }
    }

    @JvmStatic
    fun bindToolbox(view: ComposeView, state: CreatePanelState) {
        view.setContent {
            PaodouTheme {
                CreateToolbox(state)
            }
        }
    }
}

@Composable
private fun CreateTopPanel(state: CreatePanelState) {
    val colors = MochiTheme.colorScheme
    val textStyles = MochiTheme.textStyles
    MochiListCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * .46f).dp)
                .verticalScroll(rememberScrollState()).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MochiSearchBar(
                query = state.searchQuery,
                onQueryChange = {
                    state.searchQuery = it
                    state.onSearchQueryChange?.onValue(it)
                },
                placeholder = stringResource(R.string.route_search_placeholder),
                onSearch = { state.onSearchQueryChange?.onValue(it) },
                onCancel = {
                    state.searchQuery = ""
                    state.onSearchQueryChange?.onValue("")
                },
            )
            if (state.searchResults.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    state.searchResults.forEachIndexed { index, poi ->
                        MochiListRow(
                            title = poi.name,
                            subtitle = poi.address,
                            onClick = { state.onSearchPick?.onValue(index) },
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                MochiSegmentedControl(
                    modifier = Modifier.weight(1f),
                    selectedIndex = state.mapType,
                    onSelect = {
                        state.mapType = it
                        state.onMapTypeChange?.onValue(it)
                    },
                    items = persistentListOf(
                        stringResource(R.string.map_pic_normal),
                        stringResource(R.string.map_pic_sate),
                    ),
                )
                Spacer(Modifier.width(8.dp))
                MochiIconButton(
                    onClick = { state.onLocate?.run() },
                    style = MochiButtonStyle.Tonal,
                    size = 36.dp,
                ) {
                    MochiIonicon(
                        "locate",
                        contentDescription = stringResource(R.string.cur_position),
                        tint = colors.primary,
                    )
                }
            }
            if (state.hintText.isNotEmpty()) {
                Text(
                    text = state.hintText,
                    style = textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }
            if (state.selectedPointText.isNotEmpty()) {
                Text(
                    text = state.selectedPointText,
                    style = textStyles.footnote,
                    color = colors.primary,
                )
            }
        }
    }
}

@Composable
private fun CreateBottomPanel(state: CreatePanelState) {
    val colors = MochiTheme.colorScheme
    val textStyles = MochiTheme.textStyles
    MochiListCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * .40f).dp)
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        if (state.closeVisible) {
            MochiButton(
                onClick = { state.onClose?.run() },
                style = MochiButtonStyle.Tonal,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Text(stringResource(R.string.route_close_button))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.route_record_mode_switch),
                style = textStyles.subhead,
                color = colors.onSurface,
                modifier = Modifier.weight(1f)
            )
            MochiSwitch(
                checked = state.recordMode,
                onCheckedChange = {
                    state.recordMode = it
                    state.onRecordModeChange?.onValue(it)
                }
            )
            MochiIconButton(
                onClick = { state.onRecordSettings?.run() },
                style = MochiButtonStyle.Text,
                size = 36.dp,
                modifier = Modifier.padding(start = 4.dp),
            ) {
                MochiIonicon(
                    "settings",
                    contentDescription = stringResource(R.string.route_record_setting_title),
                    tint = colors.primary,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
        ) {
            if (state.recordMode) {
                MochiButton(onClick = { state.onRecord?.run() }, enabled = state.recordEnabled,
                    style = MochiButtonStyle.Filled, modifier = Modifier.weight(1f)) {
                    Text(stringResource(state.recordLabelRes))
                }
                Spacer(Modifier.width(8.dp))
            }
            MochiIconButton(
                onClick = { state.onClear?.run() },
                enabled = state.clearEnabled,
                style = MochiButtonStyle.Tonal,
                size = 44.dp,
            ) {
                MochiIonicon("trash", contentDescription = stringResource(R.string.route_clear_button), tint = colors.error)
            }
            Spacer(Modifier.width(8.dp))
            MochiButton(
                onClick = { state.onSave?.run() },
                enabled = state.saveEnabled,
                style = if (state.recordMode) MochiButtonStyle.Tonal else MochiButtonStyle.Filled,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.route_save_button))
            }
        }
    }
    }
}

@Composable
private fun CreateToolbox(state: CreatePanelState) {
    val colors = MochiTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (state.toolboxVisible) {
            MochiListCard(
                modifier = Modifier.width(120.dp),
                showDividers = false,
            ) {
                Column(
                    modifier = Modifier
                        .padding(8.dp)
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ToolButton(R.string.route_tool_draw, state.drawEnabled, state.onDraw)
                    ToolButton(R.string.route_tool_edit, state.editEnabled, state.onEdit)
                    ToolButton(R.string.route_tool_auto_add, state.autoAddEnabled, state.onAutoAdd)
                    ToolButton(R.string.route_tool_auto_reduce, state.autoReduceEnabled, state.onAutoReduce)
                    ToolButton(R.string.route_tool_smooth_corner, state.smoothEnabled, state.onSmooth)
                    ToolButton(R.string.route_tool_snap, state.snapEnabled, state.onSnapToggle, state.snapActive)
                    ToolButton(R.string.route_tool_undo, state.undoEnabled, state.onUndo)
                    ToolButton(R.string.route_tool_redo, state.redoEnabled, state.onRedo)
                    if (state.keepVisible) {
                        ToolButton(R.string.route_tool_keep, true, state.onKeep)
                    }
                    if (state.deleteVisible) {
                        ToolButton(R.string.route_tool_delete, true, state.onDelete)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
        }
        MochiIconButton(
            onClick = { state.onToggleToolbox?.run() },
            style = MochiButtonStyle.Tonal,
            size = 36.dp,
        ) {
            MochiIonicon(
                if (state.toolboxCollapsed) "construct" else "chevron-back",
                contentDescription = stringResource(R.string.route_tool_toggle),
                tint = colors.primary,
            )
        }
    }
}

@Composable
private fun ToolButton(labelRes: Int, enabled: Boolean, onClick: Runnable?, active: Boolean = false) {
    MochiButton(
        onClick = { onClick?.run() },
        enabled = enabled,
        style = if (active) MochiButtonStyle.Filled else MochiButtonStyle.Text,
        minHeight = 40.dp,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(stringResource(labelRes), style = MochiTheme.textStyles.footnote)
    }
}
