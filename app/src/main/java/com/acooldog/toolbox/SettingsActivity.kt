package com.acooldog.toolbox

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.acooldog.toolbox.backup.BackupCoordinator
import com.acooldog.toolbox.backup.domain.BackupService
import com.acooldog.toolbox.ui.SettingsScreen
import com.acooldog.toolbox.ui.theme.PaodouTheme
import com.acooldog.toolbox.utils.GoUtils
import com.elvishew.xlog.XLog
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

class SettingsActivity : ComponentActivity() {
    private val coordinatorDelegate = lazy { BackupCoordinator(this) }
    private val coordinator by coordinatorDelegate
    private val backupModel: SettingsBackupViewModel by viewModels()
    private var toastState by mutableStateOf<MochiToastState?>(null)

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (!isFinishing && !isDestroyed) {
            backupModel.onPickerResult()
            if (uri != null) backupModel.export(coordinator, uri)
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (!isFinishing && !isDestroyed) {
            backupModel.onPickerResult()
            if (uri != null) backupModel.parse(coordinator, uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            PaodouTheme {
                val state = rememberMochiToastState()
                SideEffect { toastState = state }
                MochiToastHost(state)
                val notice = backupModel.notice
                LaunchedEffect(notice) {
                    if (!isFinishing && !isDestroyed && notice != null) {
                        backupModel.clearNotice()
                        when (notice) {
                            is BackupNotice.Message -> toastState?.show(getString(notice.resId))
                            is BackupNotice.Imported -> showImportResult(notice.result)
                        }
                    }
                }
                SettingsScreen(
                    onBack = { finish() },
                    onOpenAbout = { startActivity(Intent(this, AboutActivity::class.java)) },
                    toastState = state,
                    onExport = { launchPicker { exportLauncher.launch("bupao_backup.json") } },
                    onImport = { launchPicker { importLauncher.launch(arrayOf("application/json", "*/*")) } },
                    externalRevision = backupModel.settingsRevision,
                    backupBusy = backupModel.isBusy,
                    pendingImport = backupModel.pendingImport,
                    onConfirmImport = {
                        if (!isFinishing && !isDestroyed) backupModel.apply(coordinator)
                    },
                    onCancelImport = {
                        if (!isFinishing && !isDestroyed) backupModel.cancelImport()
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        if (coordinatorDelegate.isInitialized()) coordinator.shutdown()
        super.onDestroy()
    }

    private fun launchPicker(launch: () -> Unit) {
        if (isFinishing || isDestroyed || !backupModel.beginPicker()) return
        try {
            launch()
        } catch (exception: RuntimeException) {
            XLog.e("Unable to launch backup document picker", exception)
            backupModel.onPickerResult()
            toastState?.show(getString(R.string.setting_backup_picker_failed))
        }
    }

    private fun showImportResult(result: BackupService.ImportResult) {
        val base = getString(
            R.string.setting_backup_import_done,
            result.routesImported,
            result.routesOverwritten,
            result.settingsApplied,
        )
        val missing = if (result.warnings.isEmpty()) "" else "\n" + getString(
            R.string.setting_backup_import_missing,
            result.warnings.size,
            result.warnings.joinToString("、"),
        )
        toastState?.show(base + missing)
    }
}

internal sealed interface BackupNotice {
    class Message(@StringRes val resId: Int) : BackupNotice
    class Imported(val result: BackupService.ImportResult) : BackupNotice
}

/** Owns operation results without holding an Activity, including across configuration changes. */
class SettingsBackupViewModel : ViewModel() {
    internal var pendingImport by mutableStateOf<BackupService.PendingImport?>(null)
        private set
    internal var settingsRevision by mutableIntStateOf(0)
        private set
    internal var notice by mutableStateOf<BackupNotice?>(null)
        private set
    private var pickerOpen by mutableStateOf(false)
    private var working by mutableStateOf(false)
    private var cleared = false

    internal val isBusy: Boolean get() = pickerOpen || working

    internal fun beginPicker(): Boolean {
        if (isBusy || pendingImport != null) return false
        pickerOpen = true
        return true
    }

    internal fun onPickerResult() {
        pickerOpen = false
    }

    internal fun export(coordinator: BackupCoordinator, uri: Uri) {
        if (isBusy || pendingImport != null) return
        working = true
        coordinator.export(uri, completion<Void?> {
            notice = BackupNotice.Message(R.string.setting_backup_export_ok)
        })
    }

    internal fun parse(coordinator: BackupCoordinator, uri: Uri) {
        if (isBusy || pendingImport != null) return
        working = true
        coordinator.parse(uri, completion { pendingImport = it })
    }

    internal fun apply(coordinator: BackupCoordinator) {
        if (isBusy) return
        val pending = pendingImport ?: return
        working = true
        pendingImport = null
        coordinator.apply(pending, completion(onFailure = { settingsRevision++ }) { result ->
            settingsRevision++
            notice = BackupNotice.Imported(result)
        })
    }

    internal fun cancelImport() {
        pendingImport = null
    }

    internal fun clearNotice() {
        notice = null
    }

    private fun <T> completion(onFailure: () -> Unit = {}, onSuccess: (T) -> Unit) =
        object : BackupCoordinator.Callback<T> {
            override fun onSuccess(result: T) {
                if (cleared) return
                onSuccess.invoke(result)
                working = false
            }

            override fun onError(message: Int) {
                if (cleared) return
                onFailure()
                notice = BackupNotice.Message(message)
                working = false
            }
        }

    override fun onCleared() {
        cleared = true
        super.onCleared()
    }
}
