package com.acooldog.toolbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.acooldog.toolbox.R
import com.acooldog.toolbox.ui.theme.PaodouTheme
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.shape.G2PillShape
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.theme.MochiTheme

object RunPanelBinding {
    @JvmStatic
    fun bind(view: ComposeView, state: RunPanelState) {
        view.setContent {
            PaodouTheme {
                RunPanel(state)
            }
        }
    }

    @JvmStatic
    fun bindMask(view: ComposeView) {
        view.setContent {
            PaodouTheme {
                RunPrivacyMask()
            }
        }
    }
}

@Composable
private fun RunPrivacyMask() {
    val colors = MochiTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            MochiIonicon("lock-closed", size = 40.dp, tint = colors.onSurfaceVariant)
            Text(
                text = stringResource(R.string.route_privacy_overlay_message),
                style = MochiTheme.textStyles.titleMedium.copy(textAlign = TextAlign.Center),
                color = colors.onSurface,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
fun RunPanel(state: RunPanelState) {
    val colors = MochiTheme.colorScheme
    val textStyles = MochiTheme.textStyles
    val dragThresholdPx = with(LocalDensity.current) { 24.dp.toPx() }
    var dragAccum by remember { mutableFloatStateOf(0f) }

    MochiListCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .pointerInput(state.collapsed) {
                    detectVerticalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragAccum += dragAmount
                        },
                        onDragEnd = {
                            if (dragAccum > dragThresholdPx) {
                                state.onCollapseChange?.onValue(true)
                            } else if (dragAccum < -dragThresholdPx) {
                                state.onCollapseChange?.onValue(false)
                            }
                            dragAccum = 0f
                        },
                        onDragCancel = { dragAccum = 0f }
                    )
                }
                .clickable { state.onCollapseToggle?.run() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(width = 48.dp, height = 4.dp)
                    .background(colors.onSurfaceVariant.copy(alpha = 0.4f), G2PillShape)
            )
            MochiIconButton(
                onClick = { state.onCollapseToggle?.run() },
                style = MochiButtonStyle.Text,
                size = 32.dp,
            ) {
                MochiIonicon(
                    if (state.collapsed) "chevron-up" else "chevron-down",
                    contentDescription = stringResource(R.string.route_panel_handle_label),
                    tint = colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.weight(1f))
        }

        Text(
            text = state.routeLabel,
            style = textStyles.titleMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )

        if (state.inTransition) {
            Text(
                text = stringResource(R.string.route_switch_transitioning),
                style = textStyles.footnote,
                color = colors.primary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (state.queuedCount > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.route_switch_queue_count, state.queuedCount),
                    style = textStyles.footnote,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                MochiButton(
                    onClick = { state.onClearQueue?.run() },
                    style = MochiButtonStyle.Text,
                    minHeight = 32.dp,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(stringResource(R.string.route_switch_clear_queue), style = textStyles.footnote)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.mode == 0) {
                Text(
                    text = stringResource(R.string.route_speed_label),
                    style = textStyles.footnote,
                    color = colors.onSurfaceVariant
                )
                MochiTextField(
                    value = state.speedText,
                    onValueChange = {
                        state.speedText = it
                        state.onSpeedChange?.onValue(it)
                    },
                    clearButton = false,
                    textStyle = textStyles.subhead,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .width(84.dp)
                )
                Text(
                    text = stringResource(R.string.route_speed_unit),
                    style = textStyles.footnote,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp)
                )
            } else {
                Text(
                    text = stringResource(R.string.route_cadence_label),
                    style = textStyles.footnote,
                    color = colors.onSurfaceVariant
                )
                MochiTextField(
                    value = state.cadenceText,
                    onValueChange = {
                        state.cadenceText = it
                        state.onCadenceChange?.onValue(it)
                    },
                    clearButton = false,
                    textStyle = textStyles.subhead,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .width(84.dp)
                )
                Text(
                    text = stringResource(R.string.route_cadence_unit),
                    style = textStyles.footnote,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.route_loop_label),
                style = textStyles.footnote,
                color = colors.onSurfaceVariant
            )
            MochiTextField(
                value = state.loopText,
                onValueChange = {
                    state.loopText = it
                    state.onLoopChange?.onValue(it)
                },
                clearButton = false,
                textStyle = textStyles.subhead,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .padding(start = 4.dp)
                    .width(64.dp)
            )
            MochiButton(
                onClick = { state.onSettings?.run() },
                style = MochiButtonStyle.Tonal,
                minHeight = 36.dp,
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Text(stringResource(R.string.route_params_button), style = textStyles.subhead)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
        ) {
            MochiButton(
                onClick = { state.onLoad?.run() },
                style = MochiButtonStyle.Tonal,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.route_pick_button))
            }
            Spacer(Modifier.width(8.dp))
            MochiButton(
                onClick = { state.onToggle?.run() },
                style = MochiButtonStyle.Filled,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(state.toggleLabelRes))
            }
        }

        if (!state.collapsed) {
            Column(Modifier.padding(top = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.route_mode_label),
                        style = textStyles.footnote,
                        color = colors.onSurfaceVariant
                    )
                    MochiSegmentedControl(
                        selectedIndex = state.mode,
                        onSelect = {
                            state.mode = it
                            state.onModeChange?.onValue(it)
                        },
                        items = persistentListOf(
                            stringResource(R.string.route_mode_speed),
                            stringResource(R.string.route_mode_cadence),
                        ),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.route_speed_float),
                        style = textStyles.subhead,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    MochiSwitch(
                        checked = state.speedFloat,
                        onCheckedChange = {
                            state.speedFloat = it
                            state.onSpeedFloatChange?.onValue(it)
                        }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.route_live_edit_switch),
                        style = textStyles.subhead,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    MochiSwitch(
                        checked = state.liveEditChecked,
                        onCheckedChange = {
                            state.liveEditChecked = it
                            state.onLiveEditChange?.onValue(it)
                        }
                    )
                }

                Text(
                    text = state.editHint,
                    style = textStyles.footnote,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )

                MochiButton(
                    onClick = { state.onLink?.run() },
                    enabled = state.linkEnabled,
                    style = MochiButtonStyle.Tonal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Text(stringResource(state.linkLabelRes))
                }
            }
        }
    }
    }

    MochiDialog(
        visible = state.completionVisible,
        onDismissRequest = {},
        title = stringResource(R.string.route_link_completed_title),
        message = stringResource(R.string.route_link_completed_message),
        dismissOnOutsideTap = false,
        dismissOnBack = false,
        actions = persistentListOf(
            MochiDialogAction(
                label = stringResource(R.string.route_link_completed_acknowledge),
                role = MochiDialogActionRole.Primary,
                onClick = { state.onCompletionAck?.run() },
            ),
        ),
    )

    MochiDialog(
        visible = state.pickerVisible,
        onDismissRequest = { state.pickerVisible = false },
        title = stringResource(
            if (state.pickerSwitchMode) R.string.route_switch_pick_title else R.string.route_pick_title
        ),
        message = if (state.pickerSwitchMode) stringResource(R.string.route_switch_pick_summary) else null,
        dismissOnOutsideTap = true,
        actions = persistentListOf(
            MochiDialogAction(
                label = stringResource(R.string.route_share_cancel),
                role = MochiDialogActionRole.Cancel,
                onClick = { state.pickerVisible = false },
            ),
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (state.pickerSwitchMode) {
                state.pickerRoutes.forEach { route ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = route.label,
                            style = textStyles.subhead,
                            color = colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        MochiButton(
                            onClick = {
                                state.pickerVisible = false
                                state.onSwitchRoute?.onValue(route.id)
                            },
                            style = MochiButtonStyle.Text,
                            minHeight = 32.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(stringResource(R.string.route_switch_action), style = textStyles.footnote)
                        }
                        MochiButton(
                            onClick = {
                                state.pickerVisible = false
                                state.onEnqueueRoute?.onValue(route.id)
                            },
                            style = MochiButtonStyle.Text,
                            minHeight = 32.dp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(stringResource(R.string.route_enqueue_action), style = textStyles.footnote)
                        }
                    }
                }
            } else {
                MochiListCard(modifier = Modifier.fillMaxWidth()) {
                    state.pickerRoutes.forEach { route ->
                        MochiListRow(
                            title = route.label,
                            onClick = {
                                state.pickerVisible = false
                                state.onPickRoute?.onValue(route.id)
                            },
                        )
                    }
                }
            }
        }
    }
}