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
import com.acooldog.toolbox.BaseActivity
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
import androidx.compose.ui.platform.LocalConfiguration
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.theme.MochiTheme

object RunPanelBinding {
    @JvmStatic
    fun bind(view: ComposeView, state: RunPanelState) {
        view.setContent {
            PaodouTheme {
                RunPanel(state)
                (view.context as? BaseActivity)?.routeNotices?.Host()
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
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * .68f).dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp)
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
            Text(state.routeLabel, style = textStyles.titleMedium, color = colors.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            MochiIconButton(onClick = { state.onSettings?.run() }, style = MochiButtonStyle.Tonal) {
                MochiIonicon("options", contentDescription = stringResource(R.string.route_params_button), tint = colors.primary)
            }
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
        }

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
            val speed = state.mode == 0
            Column(Modifier.weight(1.3f)) {
                Text(stringResource(if (speed) R.string.route_speed_label else R.string.route_cadence_label) +
                    " · " + stringResource(if (speed) R.string.route_speed_unit else R.string.route_cadence_unit),
                    style = textStyles.footnote, color = colors.onSurfaceVariant)
                MochiTextField(
                    value = if (speed) state.speedText else state.cadenceText,
                    onValueChange = {
                        if (speed) {
                            state.speedText = it
                            state.onSpeedChange?.onValue(it)
                        } else {
                            state.cadenceText = it
                            state.onCadenceChange?.onValue(it)
                        }
                    },
                    clearButton = false, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.route_loop_label), style = textStyles.footnote, color = colors.onSurfaceVariant)
                MochiTextField(
                    value = state.loopText,
                    onValueChange = {
                        state.loopText = it
                        state.onLoopChange?.onValue(it)
                    },
                    clearButton = false, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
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
            if (state.sessionActive) {
                Spacer(Modifier.width(8.dp))
                MochiButton(onClick = { state.onEnd?.run() }, style = MochiButtonStyle.Tonal) {
                    Text(stringResource(R.string.route_end_session))
                }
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

    if (state.pickerVisible) {
        val switching = state.pickerSwitchMode
        val routes = state.pickerRoutes
        ChoiceSheet(
            title = stringResource(if (switching) R.string.route_switch_pick_title else R.string.route_pick_title),
            description = if (switching) stringResource(R.string.route_switch_pick_summary) else null,
            labels = remember(routes) { routes.map { it.label } },
            action = if (switching) stringResource(R.string.route_switch_action) else null,
            secondary = if (switching) stringResource(R.string.route_enqueue_action) else null,
            onSecondary = { state.onEnqueueRoute?.onValue(routes[it].id) },
            onSelect = { (if (switching) state.onSwitchRoute else state.onPickRoute)?.onValue(routes[it].id) },
            close = { state.pickerVisible = false },
        )
    }
}
