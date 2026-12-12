package com.acooldog.toolbox.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.preference.PreferenceManager
import com.acooldog.toolbox.R
import com.acooldog.toolbox.backup.domain.BackupService
import com.acooldog.toolbox.utils.GoUtils
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiDialogTextField
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme

private data class EditingField(val key: String, val titleResId: Int)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAbout: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    pendingImport: BackupService.PendingImport?,
    onConfirmImport: () -> Unit,
    onCancelImport: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var revision by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<EditingField?>(null) }
    var editText by remember { mutableStateOf("") }

    fun stringValue(key: String, defaultResId: Int): String {
        @Suppress("UNUSED_EXPRESSION")
        revision
        return prefs.getString(key, context.getString(defaultResId)) ?: context.getString(defaultResId)
    }

    fun boolValue(key: String): Boolean {
        @Suppress("UNUSED_EXPRESSION")
        revision
        return prefs.getBoolean(key, false)
    }

    fun startEditing(key: String, titleResId: Int, defaultResId: Int) {
        editText = stringValue(key, defaultResId)
        editing = EditingField(key, titleResId)
    }

    MochiCompactTitleScaffold(
        title = stringResource(R.string.app_settings),
        navigationIcon = {
            MochiBarIconButton(onClick = onBack) {
                MochiIonicon("arrow-back", contentDescription = stringResource(R.string.route_share_cancel))
            }
        },
    ) {
        MochiListSection {
                MochiListRow(
                    title = stringResource(R.string.setting_walk),
                    value = stringValue("setting_walk", R.string.setting_walk_default),
                    chevron = true,
                    onClick = { startEditing("setting_walk", R.string.setting_walk, R.string.setting_walk_default) },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_run),
                    value = stringValue("setting_run", R.string.setting_run_default),
                    chevron = true,
                    onClick = { startEditing("setting_run", R.string.setting_run, R.string.setting_run_default) },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_bike),
                    value = stringValue("setting_bike", R.string.setting_bike_default),
                    chevron = true,
                    onClick = { startEditing("setting_bike", R.string.setting_bike, R.string.setting_bike_default) },
                )
            }
            MochiListSection {
                val randomOffset = boolValue("setting_random_offset")
                MochiListRow(
                    title = stringResource(R.string.setting_random_offset),
                    subtitle = stringResource(R.string.setting_random_offset_summary),
                    trailing = {
                        MochiSwitch(
                            checked = randomOffset,
                            onCheckedChange = {
                                prefs.edit().putBoolean("setting_random_offset", it).apply()
                                revision++
                            },
                        )
                    },
                    onClick = {
                        prefs.edit().putBoolean("setting_random_offset", !randomOffset).apply()
                        revision++
                    },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_lat_max_offset),
                    value = stringValue("setting_lat_max_offset", R.string.setting_random_offset_default),
                    chevron = true,
                    onClick = {
                        startEditing(
                            "setting_lat_max_offset",
                            R.string.setting_lat_max_offset,
                            R.string.setting_random_offset_default,
                        )
                    },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_lon_max_offset),
                    value = stringValue("setting_lon_max_offset", R.string.setting_random_offset_default),
                    chevron = true,
                    onClick = {
                        startEditing(
                            "setting_lon_max_offset",
                            R.string.setting_lon_max_offset,
                            R.string.setting_random_offset_default,
                        )
                    },
                )
            }
            MochiListSection {
                val logOff = boolValue("setting_log_off")
                MochiListRow(
                    title = stringResource(R.string.setting_log_off),
                    trailing = {
                        MochiSwitch(
                            checked = logOff,
                            onCheckedChange = {
                                prefs.edit().putBoolean("setting_log_off", it).apply()
                                revision++
                            },
                        )
                    },
                    onClick = {
                        prefs.edit().putBoolean("setting_log_off", !logOff).apply()
                        revision++
                    },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_pos_history),
                    value = stringValue("setting_pos_history", R.string.history_expiration),
                    chevron = true,
                    onClick = {
                        startEditing("setting_pos_history", R.string.setting_pos_history, R.string.history_expiration)
                    },
                )
            }
            MochiListSection {
                MochiListRow(
                    title = stringResource(R.string.setting_backup_export),
                    subtitle = stringResource(R.string.setting_backup_export_summary),
                    chevron = true,
                    onClick = onExport,
                )
                MochiListRow(
                    title = stringResource(R.string.setting_backup_import),
                    subtitle = stringResource(R.string.setting_backup_import_summary),
                    chevron = true,
                    onClick = onImport,
                )
            }
            MochiListSection {
                MochiListRow(
                    title = stringResource(R.string.setting_version),
                    value = GoUtils.getVersionName(context).orEmpty(),
                )
                MochiListRow(
                    title = stringResource(R.string.about_title),
                    leading = { MochiIonicon("information-circle") },
                    chevron = true,
                    onClick = onOpenAbout,
                )
            }
    }

    val field = editing
    if (field != null) {
        MochiDialog(
            visible = true,
            onDismissRequest = { editing = null },
            title = stringResource(field.titleResId),
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.route_share_cancel),
                    role = MochiDialogActionRole.Cancel,
                    onClick = { editing = null },
                ),
                MochiDialogAction(
                    label = stringResource(R.string.setting_value_confirm),
                    role = MochiDialogActionRole.Primary,
                    onClick = {
                        val trimmed = editText.trim()
                        if (trimmed.isEmpty()) {
                            GoUtils.DisplayToast(context, context.getString(R.string.app_error_input_null))
                        } else {
                            prefs.edit().putString(field.key, trimmed).apply()
                            revision++
                            editing = null
                        }
                    },
                ),
            ),
        ) {
            MochiDialogTextField(
                value = editText,
                onValueChange = { editText = it },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        }
    }

    val pending = pendingImport
    if (pending != null) {
        val pendingLine = stringResource(
            R.string.setting_backup_import_pending_line,
            pending.routeCount,
            pending.overwrittenRouteCount,
            pending.settingsCount,
        )
        val missingLine = if (pending.warnings.isEmpty()) "" else "\n" + stringResource(
            R.string.setting_backup_import_missing,
            pending.warnings.size,
            pending.warnings.joinToString("、"),
        )
        MochiDialog(
            visible = true,
            onDismissRequest = onCancelImport,
            title = stringResource(R.string.setting_backup_import_title),
            dismissOnOutsideTap = false,
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.route_share_cancel),
                    role = MochiDialogActionRole.Cancel,
                    onClick = onCancelImport,
                ),
                MochiDialogAction(
                    label = stringResource(R.string.setting_backup_import_confirm),
                    role = MochiDialogActionRole.Destructive,
                    onClick = onConfirmImport,
                ),
            ),
        ) {
            Column(modifier = androidx.compose.ui.Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.setting_backup_import_warning),
                    color = MochiTheme.colorScheme.error,
                )
                Text(
                    text = pendingLine + missingLine,
                    style = MochiTheme.textStyles.footnote,
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}