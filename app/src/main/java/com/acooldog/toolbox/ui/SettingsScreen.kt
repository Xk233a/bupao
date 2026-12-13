package com.acooldog.toolbox.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.acooldog.toolbox.backup.data.BackupSettingsStores
import com.acooldog.toolbox.backup.data.BackupSettingsStores.KEY_BIKE
import com.acooldog.toolbox.backup.data.BackupSettingsStores.KEY_LAT_MAX_OFFSET
import com.acooldog.toolbox.backup.data.BackupSettingsStores.KEY_LOG_OFF
import com.acooldog.toolbox.backup.data.BackupSettingsStores.KEY_LON_MAX_OFFSET
import com.acooldog.toolbox.backup.data.BackupSettingsStores.KEY_POS_HISTORY
import com.acooldog.toolbox.backup.data.BackupSettingsStores.KEY_RANDOM_OFFSET
import com.acooldog.toolbox.backup.data.BackupSettingsStores.KEY_RUN
import com.acooldog.toolbox.backup.data.BackupSettingsStores.KEY_WALK
import com.acooldog.toolbox.backup.domain.BackupService
import com.acooldog.toolbox.ui.theme.PREF_APPEARANCE_MODE
import com.acooldog.toolbox.ui.theme.PREF_APPEARANCE_MONET
import com.acooldog.toolbox.utils.GoUtils
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiDialogTextField
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme

private data class EditingField(val key: String, val titleResId: Int)

private const val APPEARANCE_SYSTEM = "system"
private const val APPEARANCE_LIGHT = "light"
private const val APPEARANCE_DARK = "dark"

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAbout: () -> Unit,
    toastState: MochiToastState,
    onExport: () -> Unit,
    onImport: () -> Unit,
    externalRevision: Int,
    backupBusy: Boolean,
    pendingImport: BackupService.PendingImport?,
    onConfirmImport: () -> Unit,
    onCancelImport: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var revision by remember(prefs) { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || BackupSettingsStores.DEFAULT_STORE_KEYS.containsKey(key)
                || key == PREF_APPEARANCE_MODE || key == PREF_APPEARANCE_MONET
            ) revision++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        revision++
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val values = remember(prefs, revision, externalRevision) { prefs.all }
    val canEdit = !backupBusy && pendingImport == null
    var editing by remember(externalRevision) { mutableStateOf<EditingField?>(null) }
    var editText by remember { mutableStateOf("") }
    var appearanceDialogVisible by remember { mutableStateOf(false) }

    fun stringValue(key: String, defaultResId: Int): String {
        return values[key] as? String ?: context.getString(defaultResId)
    }

    fun toggle(key: String) {
        if (!canEdit) return
        val current = prefs.all[key] as? Boolean ?: false
        prefs.edit().putBoolean(key, !current).apply()
    }

    fun startEditing(key: String, titleResId: Int, defaultResId: Int) {
        if (!canEdit) return
        editText = prefs.all[key] as? String ?: context.getString(defaultResId)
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
                val appearanceMode = values[PREF_APPEARANCE_MODE] as? String ?: APPEARANCE_SYSTEM
                val monet = values[PREF_APPEARANCE_MONET] as? Boolean ?: true
                MochiListRow(
                    title = stringResource(R.string.setting_appearance_mode),
                    value = stringResource(
                        when (appearanceMode) {
                            APPEARANCE_LIGHT -> R.string.setting_appearance_light
                            APPEARANCE_DARK -> R.string.setting_appearance_dark
                            else -> R.string.setting_appearance_system
                        }
                    ),
                    chevron = true,
                    onClick = { appearanceDialogVisible = true },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_appearance_monet),
                    trailing = {
                        MochiSwitch(
                            checked = monet,
                            onCheckedChange = { prefs.edit().putBoolean(PREF_APPEARANCE_MONET, it).apply() },
                        )
                    },
                    onClick = { prefs.edit().putBoolean(PREF_APPEARANCE_MONET, !monet).apply() },
                )
            }
            MochiListSection {
                MochiListRow(
                    title = stringResource(R.string.setting_walk),
                    value = stringValue(KEY_WALK, R.string.setting_walk_default),
                    chevron = true,
                    onClick = { startEditing(KEY_WALK, R.string.setting_walk, R.string.setting_walk_default) },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_run),
                    value = stringValue(KEY_RUN, R.string.setting_run_default),
                    chevron = true,
                    onClick = { startEditing(KEY_RUN, R.string.setting_run, R.string.setting_run_default) },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_bike),
                    value = stringValue(KEY_BIKE, R.string.setting_bike_default),
                    chevron = true,
                    onClick = { startEditing(KEY_BIKE, R.string.setting_bike, R.string.setting_bike_default) },
                )
            }
            MochiListSection {
                val randomOffset = values[KEY_RANDOM_OFFSET] as? Boolean ?: false
                MochiListRow(
                    title = stringResource(R.string.setting_random_offset),
                    subtitle = stringResource(R.string.setting_random_offset_summary),
                    trailing = {
                        MochiSwitch(
                            checked = randomOffset,
                            enabled = canEdit,
                            onCheckedChange = { toggle(KEY_RANDOM_OFFSET) },
                        )
                    },
                    onClick = { toggle(KEY_RANDOM_OFFSET) },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_lat_max_offset),
                    value = stringValue(KEY_LAT_MAX_OFFSET, R.string.setting_random_offset_default),
                    chevron = true,
                    onClick = {
                        startEditing(
                            KEY_LAT_MAX_OFFSET,
                            R.string.setting_lat_max_offset,
                            R.string.setting_random_offset_default,
                        )
                    },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_lon_max_offset),
                    value = stringValue(KEY_LON_MAX_OFFSET, R.string.setting_random_offset_default),
                    chevron = true,
                    onClick = {
                        startEditing(
                            KEY_LON_MAX_OFFSET,
                            R.string.setting_lon_max_offset,
                            R.string.setting_random_offset_default,
                        )
                    },
                )
            }
            MochiListSection {
                val logOff = values[KEY_LOG_OFF] as? Boolean ?: false
                MochiListRow(
                    title = stringResource(R.string.setting_log_off),
                    trailing = {
                        MochiSwitch(
                            checked = logOff,
                            enabled = canEdit,
                            onCheckedChange = { toggle(KEY_LOG_OFF) },
                        )
                    },
                    onClick = { toggle(KEY_LOG_OFF) },
                )
                MochiListRow(
                    title = stringResource(R.string.setting_pos_history),
                    value = stringValue(KEY_POS_HISTORY, R.string.history_expiration),
                    chevron = true,
                    onClick = {
                        startEditing(KEY_POS_HISTORY, R.string.setting_pos_history, R.string.history_expiration)
                    },
                )
            }
            MochiListSection {
                MochiListRow(
                    title = stringResource(R.string.setting_backup_export),
                    subtitle = stringResource(if (backupBusy) R.string.setting_backup_in_progress else R.string.setting_backup_export_summary),
                    chevron = true,
                    enabled = canEdit,
                    onClick = onExport,
                )
                MochiListRow(
                    title = stringResource(R.string.setting_backup_import),
                    subtitle = stringResource(if (backupBusy) R.string.setting_backup_in_progress else R.string.setting_backup_import_summary),
                    chevron = true,
                    enabled = canEdit,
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
    if (field != null && canEdit) {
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
                            toastState.show(context.getString(R.string.app_error_input_null))
                        } else {
                            prefs.edit().putString(field.key, trimmed).apply()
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

    MochiDialog(
        visible = appearanceDialogVisible,
        onDismissRequest = { appearanceDialogVisible = false },
        title = stringResource(R.string.setting_appearance_mode),
        actions = persistentListOf(
            MochiDialogAction(
                label = stringResource(R.string.route_share_cancel),
                role = MochiDialogActionRole.Cancel,
                onClick = { appearanceDialogVisible = false },
            ),
        ),
    ) {
        val current = values[PREF_APPEARANCE_MODE] as? String ?: APPEARANCE_SYSTEM
        listOf(
            APPEARANCE_SYSTEM to R.string.setting_appearance_system,
            APPEARANCE_LIGHT to R.string.setting_appearance_light,
            APPEARANCE_DARK to R.string.setting_appearance_dark,
        ).forEach { (mode, labelRes) ->
            MochiListRow(
                title = stringResource(labelRes),
                trailing = {
                    if (mode == current) {
                        MochiIonicon("checkmark", tint = MochiTheme.colorScheme.primary)
                    }
                },
                onClick = {
                    prefs.edit().putString(PREF_APPEARANCE_MODE, mode).apply()
                    appearanceDialogVisible = false
                },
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
