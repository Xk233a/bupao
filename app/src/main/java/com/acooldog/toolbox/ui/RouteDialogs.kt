package com.acooldog.toolbox.ui

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.acooldog.toolbox.R
import com.acooldog.toolbox.ui.theme.PaodouTheme
import java.util.function.IntConsumer
import kotlinx.collections.immutable.toPersistentList
import ui.feice.mochi.basic.*
import ui.feice.mochi.theme.MochiTheme

/** Each overlay gets its own anchor, so closing one cannot remove a newly opened child. */
internal fun Activity.overlay(content: @Composable (close: () -> Unit) -> Unit) {
    if (isFinishing || isDestroyed) return
    val anchor = ComposeView(this).apply { id = View.generateViewId(); tag = RouteDialogs }
    val parent = findViewById<ViewGroup>(android.R.id.content)
    val close = { parent.removeView(anchor) }
    anchor.setContent { PaodouTheme { content(close) } }
    parent.addView(anchor, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
}

object RouteDialogs {
    @JvmStatic
    fun isShowing(activity: Activity): Boolean =
        activity.findViewById<ViewGroup>(android.R.id.content).findViewWithTag<View>(this) != null

    fun interface Submit { fun accept(text: String, extra: String, checked: Boolean): Boolean }
    enum class Field { NONE, NAME, NUMBER, DECIMAL, SHARE, NFC }

    @JvmStatic
    fun permission(context: Context, title: Int, message: Int, confirm: Runnable) {
        if (context is Activity) prompt(context, title, context.getString(message), R.string.app_settings,
            Field.NONE, "", "", 0, 0, null) { _, _, _ -> confirm.run(); true }
    }

    @JvmStatic
    fun decision(activity: Activity, title: Int, message: Int, primary: Int, confirm: Runnable,
                 other: Int, alternative: Runnable) {
        prompt(activity, title, if (message == 0) null else activity.getString(message), primary,
            Field.NONE, "", "", 0, other, alternative) { _, _, _ -> confirm.run(); true }
    }

    @JvmStatic
    fun input(activity: Activity, title: Int, message: String?, confirm: Int, field: Field,
              initial: String?, extra: String?, hint: Int, submit: Submit) {
        prompt(activity, title, message, confirm, field, initial.orEmpty(), extra.orEmpty(), hint, 0, null, submit)
    }

    private fun prompt(activity: Activity, title: Int, message: String?, confirm: Int, field: Field,
                       initial: String, extra: String, hint: Int, other: Int, alternative: Runnable?, submit: Submit) {
        activity.overlay { close ->
            var text by remember { mutableStateOf(initial) }
            var second by remember { mutableStateOf(extra) }
            var checked by remember { mutableStateOf(false) }
            // Mochi calls onDismissRequest immediately after any action, including invalid input.
            val keepOpen = remember { mutableStateOf(false) }
            val actions = mutableListOf(MochiDialogAction(stringResource(R.string.route_share_cancel), MochiDialogActionRole.Cancel))
            if (alternative != null) actions += MochiDialogAction(stringResource(other), onClick = alternative::run)
            actions += MochiDialogAction(stringResource(confirm), MochiDialogActionRole.Primary,
                enabled = field == Field.NONE || (text.isNotBlank() && (field != Field.NFC || second.isNotBlank())),
                onClick = { keepOpen.value = !submit.accept(text.trim(), second.trim(), checked) })
            MochiDialog(visible = true, title = stringResource(title), message = message,
                actions = actions.toPersistentList(), onDismissRequest = {
                    if (keepOpen.value) keepOpen.value = false else close()
                }) {
                if (field != Field.NONE) Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochiDialogTextField(value = text, onValueChange = { text = it },
                        placeholder = if (hint == 0) "" else stringResource(hint),
                        keyboardOptions = KeyboardOptions(keyboardType = when (field) {
                            Field.NUMBER -> KeyboardType.Number
                            Field.DECIMAL -> KeyboardType.Decimal
                            Field.NFC -> KeyboardType.Uri
                            else -> KeyboardType.Text
                        }))
                    if (field == Field.NFC) MochiDialogTextField(value = second, onValueChange = { second = it },
                        autoFocus = false, placeholder = stringResource(R.string.nfc_label_package))
                    if (field == Field.SHARE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.route_share_privacy_label), modifier = Modifier.weight(1f))
                            MochiSwitch(checked = checked, onCheckedChange = { checked = it })
                        }
                        Text(stringResource(R.string.route_share_privacy_hint), style = MochiTheme.textStyles.footnote,
                            color = MochiTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    @JvmStatic
    fun pick(activity: Activity, title: Int, labels: List<String>, select: IntConsumer) {
        activity.overlay { close -> ChoiceSheet(stringResource(title), labels, onSelect = select::accept, close = close) }
    }

    @JvmStatic
    fun pickWithPreview(activity: Activity, title: Int, labels: List<String>, preview: IntConsumer,
                        select: IntConsumer, onClose: Runnable) {
        activity.overlay { close ->
            ChoiceSheet(stringResource(title), labels, preview = preview::accept, onSelect = select::accept,
                close = { onClose.run(); close() })
        }
    }
}
