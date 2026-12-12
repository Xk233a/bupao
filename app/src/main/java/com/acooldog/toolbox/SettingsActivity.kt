package com.acooldog.toolbox

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import ui.feice.mochi.utils.mochiEnableEdgeToEdge
import com.acooldog.toolbox.backup.BackupCoordinator
import com.acooldog.toolbox.backup.domain.BackupService
import com.acooldog.toolbox.ui.SettingsScreen
import com.acooldog.toolbox.ui.theme.PaodouTheme
import com.acooldog.toolbox.utils.GoUtils

class SettingsActivity : ComponentActivity() {
    private val coordinator: BackupCoordinator by lazy { BackupCoordinator(this) }
    private val pendingImportModel: PendingImportViewModel by viewModels()

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            coordinator.export(uri, object : BackupCoordinator.ExportCallback {
                override fun onExported() {
                    GoUtils.DisplayToast(this@SettingsActivity, getString(R.string.setting_backup_export_ok))
                }

                override fun onError(message: String) {
                    GoUtils.DisplayToast(this@SettingsActivity, getString(R.string.setting_backup_export_failed))
                }
            })
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            coordinator.parse(uri, object : BackupCoordinator.ParseCallback {
                override fun onParsed(pending: BackupService.PendingImport) {
                    pendingImportModel.pendingImport = pending
                }

                override fun onError(message: String) {
                    GoUtils.DisplayToast(this@SettingsActivity, getString(R.string.setting_backup_invalid_file))
                }
            })
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            PaodouTheme {
                SettingsScreen(
                    onBack = { finish() },
                    onOpenAbout = { startActivity(Intent(this, AboutActivity::class.java)) },
                    onExport = { exportLauncher.launch("bupao_backup.json") },
                    onImport = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                    pendingImport = pendingImportModel.pendingImport,
                    onConfirmImport = {
                        val pending = pendingImportModel.pendingImport
                        if (pending != null) {
                            pendingImportModel.pendingImport = null
                            coordinator.apply(pending, object : BackupCoordinator.ApplyCallback {
                                override fun onApplied(result: BackupService.ImportResult) {
                                    showImportResult(result)
                                }

                                override fun onError(message: String) {
                                    GoUtils.DisplayToast(this@SettingsActivity, getString(R.string.setting_backup_import_failed))
                                }
                            })
                        }
                    },
                    onCancelImport = { pendingImportModel.pendingImport = null },
                )
            }
        }
    }

    private fun showImportResult(result: BackupService.ImportResult) {
        val base = getString(
            R.string.setting_backup_import_done,
            result.routesImported,
            result.routesOverwritten,
            result.settingsApplied
        )
        val missing = if (result.warnings.isEmpty()) "" else "\n" + getString(
            R.string.setting_backup_import_missing,
            result.warnings.size,
            result.warnings.joinToString("、")
        )
        GoUtils.DisplayToast(this, base + missing)
    }
}

/**
 * Holds the parsed pending import while the destructive confirmation dialog is open.
 * Survives recomposition; cleared on cancel or confirm.
 */
private class PendingImportViewModel : ViewModel() {
    var pendingImport by mutableStateOf<BackupService.PendingImport?>(null)
}
