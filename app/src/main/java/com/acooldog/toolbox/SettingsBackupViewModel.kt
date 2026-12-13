package com.acooldog.toolbox

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.acooldog.toolbox.backup.BackupCoordinator
import com.acooldog.toolbox.backup.domain.BackupService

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

    internal fun export(coordinator: BackupCoordinator, uri: android.net.Uri) {
        if (isBusy || pendingImport != null) return
        working = true
        coordinator.export(uri, completion<Void?> {
            notice = BackupNotice.Message(R.string.setting_backup_export_ok)
        })
    }

    internal fun parse(coordinator: BackupCoordinator, uri: android.net.Uri) {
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
