package com.acooldog.toolbox.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.preference.PreferenceManager
import com.acooldog.toolbox.R
import com.acooldog.toolbox.backup.data.BackupSettingsStores
import com.acooldog.toolbox.backup.domain.BackupService
import com.acooldog.toolbox.ui.theme.PREF_APPEARANCE_MODE
import com.acooldog.toolbox.ui.theme.PREF_APPEARANCE_MONET
import com.acooldog.toolbox.utils.GoUtils
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListPickerRow
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.theme.MochiTheme


private const val APPEARANCE_SYSTEM = "system"
private const val APPEARANCE_LIGHT = "light"
private const val APPEARANCE_DARK = "dark"

@Composable
fun SettingsScreen(
    checkingUpdate: Boolean,
    onCheckUpdate: () -> Unit,
    onOpenAbout: () -> Unit,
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
    MochiLargeTitleScaffold(
        title = stringResource(R.string.app_settings),
    ) {
        MochiListSection(header = stringResource(R.string.setting_section_appearance)) {
            val appearanceMode = values[PREF_APPEARANCE_MODE] as? String ?: APPEARANCE_SYSTEM
            val monet = values[PREF_APPEARANCE_MONET] as? Boolean ?: true
            MochiListPickerRow(
                title = stringResource(R.string.setting_appearance_mode),
                options = persistentListOf(
                    stringResource(R.string.setting_appearance_system),
                    stringResource(R.string.setting_appearance_light),
                    stringResource(R.string.setting_appearance_dark),
                ),
                selectedIndex = when (appearanceMode) {
                    APPEARANCE_LIGHT -> 1
                    APPEARANCE_DARK -> 2
                    else -> 0
                },
                onSelect = { index ->
                    val mode = when (index) {
                        1 -> APPEARANCE_LIGHT
                        2 -> APPEARANCE_DARK
                        else -> APPEARANCE_SYSTEM
                    }
                    prefs.edit().putString(PREF_APPEARANCE_MODE, mode).apply()
                },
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

        MochiListSection(header = stringResource(R.string.setting_section_backup)) {
            MochiListRow(
                title = stringResource(R.string.setting_backup_export),
                leading = { MochiIonicon("cloud-upload") },
                leadingStyle = MochiListLeadingStyle.Symbol,
                subtitle = stringResource(
                    if (backupBusy) R.string.setting_backup_in_progress else R.string.setting_backup_export_summary
                ),
                chevron = true,
                enabled = canEdit,
                onClick = onExport,
            )
            MochiListRow(
                title = stringResource(R.string.setting_backup_import),
                leading = { MochiIonicon("cloud-download") },
                leadingStyle = MochiListLeadingStyle.Symbol,
                subtitle = stringResource(
                    if (backupBusy) R.string.setting_backup_in_progress else R.string.setting_backup_import_summary
                ),
                chevron = true,
                enabled = canEdit,
                onClick = onImport,
            )
        }

        MochiListSection(header = stringResource(R.string.setting_section_about)) {
            MochiListRow(
                title = stringResource(R.string.home_update_title),
                leading = { MochiIonicon("refresh") },
                leadingStyle = MochiListLeadingStyle.Symbol,
                loading = checkingUpdate,
                enabled = !checkingUpdate,
                onClick = onCheckUpdate,
                value = GoUtils.getVersionName(context).orEmpty(),
            )
            MochiListRow(
                title = stringResource(R.string.about_title),
                leading = { MochiIonicon("information-circle") },
                leadingStyle = MochiListLeadingStyle.Symbol,
                chevron = true,
                onClick = onOpenAbout,
            )
        }
    }

    val pending = pendingImport
    if (pending != null) {
        val confirmed = remember(pending) { mutableStateOf(false) }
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
            onDismissRequest = { if (!confirmed.value) onCancelImport() },
            title = stringResource(R.string.setting_backup_import_title),
            dismissOnOutsideTap = false,
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.route_share_cancel),
                    role = MochiDialogActionRole.Cancel,
                ),
                MochiDialogAction(
                    label = stringResource(R.string.setting_backup_import_confirm),
                    role = MochiDialogActionRole.Destructive,
                    onClick = { confirmed.value = true; onConfirmImport() },
                ),
            ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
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
