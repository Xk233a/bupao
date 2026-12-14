package com.acooldog.toolbox

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager
import com.acooldog.toolbox.backup.BackupCoordinator
import com.acooldog.toolbox.backup.domain.BackupService
import com.acooldog.toolbox.route.domain.model.RouteDefinition
import com.acooldog.toolbox.route.presentation.RouteListViewModel
import com.acooldog.toolbox.ui.AboutScreen
import com.acooldog.toolbox.ui.HomeScreen
import com.acooldog.toolbox.ui.RouteLibraryScreen
import com.acooldog.toolbox.ui.SettingsScreen
import com.acooldog.toolbox.ui.theme.PaodouTheme
import com.acooldog.toolbox.update.GiteeReleaseChecker
import com.acooldog.toolbox.update.GiteeReleaseInfo
import com.acooldog.toolbox.update.UpdateCheckPolicy
import com.acooldog.toolbox.utils.GoUtils
import com.acooldog.toolbox.utils.ShareUtils
import com.elvishew.xlog.XLog
import okhttp3.OkHttpClient
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.navigation.MochiNavHost
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.res.stringResource
import com.acooldog.toolbox.ui.ReleasePrompt
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.navigation.MochiTabScaffold
import ui.feice.mochi.navigation.rememberMochiTabScaffoldState
import ui.feice.mochi.navigation.rememberMochiNavigator
import ui.feice.mochi.utils.mochiEnableEdgeToEdge
import java.util.concurrent.Executors

private const val ROUTE_HOME = "home"
private const val ROUTE_ABOUT = "about"

class MainActivity : ComponentActivity() {
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private lateinit var sharedPreferences: SharedPreferences
    private val okHttpClient = OkHttpClient()
    private var updateCheckInFlight = false

    private var mockReady by mutableStateOf(false)
    private var locationGranted by mutableStateOf(false)
    private var checkingUpdate by mutableStateOf(false)
    private var releaseDialog by mutableStateOf<GiteeReleaseInfo?>(null)
    private var mockDialogVisible by mutableStateOf(false)

    private val routeListViewModel: RouteListViewModel by viewModels()
    private var deleteTarget by mutableStateOf<RouteDefinition?>(null)

    private val coordinatorDelegate = lazy { BackupCoordinator(this) }
    private val coordinator by coordinatorDelegate
    private val backupModel: SettingsBackupViewModel by viewModels()

    private var toastState by mutableStateOf<MochiToastState?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        refreshMockStatus()
        if (results.values.any { !it }) {
            toastState?.show(getString(R.string.app_error_permission))
        }
    }

    private val routeImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) routeListViewModel.importRoute(uri)
    }

    private val routeBatchImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) routeListViewModel.importRoutes(uris)
    }

    private val backupExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (!isFinishing && !isDestroyed) {
            backupModel.onPickerResult()
            if (uri != null) backupModel.export(coordinator, uri)
        }
    }

    private val backupImportLauncher = registerForActivityResult(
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
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this)
        refreshMockStatus()
        requestMissingPermissions()
        checkReleaseUpdate(manual = false)
        setContent {
            PaodouTheme {
                val state = rememberMochiToastState()
                val nav = rememberMochiNavigator(ROUTE_HOME)
                SideEffect { toastState = state }
                val tabs = rememberMochiTabScaffoldState()
                LaunchedEffect(backupModel.settingsRevision) {
                    if (backupModel.settingsRevision > 0) routeListViewModel.refresh()
                }
                val routes by routeListViewModel.routes.observeAsState(emptyList())
                MochiNavHost(navigator = nav) { route ->
                    when (route) {
                        ROUTE_ABOUT -> AboutScreen(
                            onOpenRepo = {
                                startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.about_repo_url)))
                                )
                            },
                        )

                        else -> {
                            BackHandler(enabled = tabs.selectedIndex != 0 && nav.current == ROUTE_HOME) {
                                tabs.select(0)
                            }
                            MochiTabScaffold(
                                state = tabs,
                                // The library reserves horizontal gestures for row actions.
                                swipeBetweenTabs = false,
                                items = persistentListOf(
                                    MochiTabItem(stringResource(R.string.tab_home)) { MochiIonicon("home", tint = it) },
                                    MochiTabItem(stringResource(R.string.tab_routes)) { MochiIonicon("map", tint = it) },
                                    MochiTabItem(stringResource(R.string.app_settings)) { MochiIonicon("settings", tint = it) },
                                ),
                            ) { index ->
                                when (index) {
                                    1 -> {
                                        RouteLibraryScreen(
                                            viewModel = routeListViewModel,
                                            toastState = state,
                                            deleteTarget = deleteTarget,
                                            onImport = { routeImportLauncher.launch(arrayOf("*/*")) },
                                            onBatchImport = { routeBatchImportLauncher.launch(arrayOf("*/*")) },
                                            onCreate = { startActivity(Intent(this, RouteCreateActivity::class.java)) },
                                            onRun = ::runRoute,
                                            onEdit = { route ->
                                                startActivity(
                                                    Intent(this, RouteCreateActivity::class.java)
                                                        .putExtra(RouteCreateActivity.EXTRA_EDIT_ROUTE_ID, route.id)
                                                )
                                            },
                                            onShare = { route ->
                                                try {
                                                    ShareUtils.shareFile(this, route.file, route.name)
                                                } catch (exception: RuntimeException) {
                                                    state.show(getString(R.string.route_export_failed))
                                                }
                                            },
                                            onRequestDelete = { deleteTarget = it },
                                            onConfirmDelete = { route ->
                                                deleteTarget = null
                                                routeListViewModel.deleteRoute(route)
                                            },
                                            onCancelDelete = { deleteTarget = null },
                                        )
                                    }

                                    2 -> {
                                        val notice = backupModel.notice
                                        LaunchedEffect(notice) {
                                            if (!isFinishing && !isDestroyed && notice != null) {
                                                backupModel.clearNotice()
                                                when (notice) {
                                                    is BackupNotice.Message -> state.show(getString(notice.resId))
                                                    is BackupNotice.Imported -> state.show(buildImportResult(notice.result))
                                                }
                                            }
                                        }
                                        SettingsScreen(
                                            toastState = state,
                                            checkingUpdate = checkingUpdate,
                                            onCheckUpdate = { checkReleaseUpdate(manual = true) },
                                            onOpenAbout = { nav.push(ROUTE_ABOUT) },
                                            onExport = { launchBackupPicker { backupExportLauncher.launch("bupao_backup.json") } },
                                            onImport = {
                                                launchBackupPicker {
                                                    backupImportLauncher.launch(arrayOf("application/json", "*/*"))
                                                }
                                            },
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

                                    else -> HomeScreen(
                                        mockReady = mockReady,
                                        locationGranted = locationGranted,
                                        routes = routes,
                                        onRunRoute = ::runRoute,
                                        mockDialogVisible = mockDialogVisible,
                                        onOpenCreate = { startActivity(Intent(this, RouteCreateActivity::class.java)) },
                                        onOpenRun = { startActivity(Intent(this, RouteRunActivity::class.java)) },
                                        onOpenLibrary = { tabs.select(1) },
                                        onMockStatusClick = { openMockLocationSettings() },
                                        onOpenDeveloperOptions = {
                                            mockDialogVisible = false
                                            try {
                                                startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                                            } catch (exception: RuntimeException) {
                                                XLog.e("Unable to open developer options", exception)
                                            }
                                        },
                                        onDismissMockDialog = { mockDialogVisible = false },
                                    )
                                }
                            }
                        }
                    }
                }
                ReleasePrompt(
                    releaseDialog = releaseDialog,
                    onDismissUpdate = { releaseDialog = null },
                    onDownloadUpdate = { info ->
                        releaseDialog = null
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.downloadUrl)))
                    },
                    onIgnoreUpdate = { info ->
                        releaseDialog = null
                        sharedPreferences.edit().putString(PREF_IGNORED_RELEASE, info.tagName).apply()
                    },
                )
                MochiToastHost(state)
            }
        }
    }

    private fun runRoute(route: RouteDefinition) {
        startActivity(Intent(this, RouteRunActivity::class.java).putExtra(RouteRunActivity.EXTRA_ROUTE_ID, route.id))
    }

    override fun onResume() {
        super.onResume()
        refreshMockStatus()
        routeListViewModel.refresh()
    }

    override fun onDestroy() {
        ioExecutor.shutdownNow()
        if (coordinatorDelegate.isInitialized()) coordinator.shutdown()
        super.onDestroy()
    }

    private fun refreshMockStatus() {
        mockReady = GoUtils.isAllowMockLocation(this)
        locationGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
    }

    private fun openMockLocationSettings() {
        if (!locationGranted) {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
            return
        }
        if (!mockReady) {
            mockDialogVisible = true
        }
    }

    private fun requestMissingPermissions() {
        val missing = mutableListOf<String>()
        fun addIfMissing(permission: String) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                missing.add(permission)
            }
        }
        addIfMissing(Manifest.permission.ACCESS_FINE_LOCATION)
        addIfMissing(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            addIfMissing(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun checkReleaseUpdate(manual: Boolean) {
        if (updateCheckInFlight) return
        val currentVersion = GoUtils.getVersionName(this) ?: return
        if (!manual) {
            val lastCheck = sharedPreferences.getLong(PREF_LAST_AUTO_CHECK_TIME, 0L)
            if (!UpdateCheckPolicy.shouldCheck(System.currentTimeMillis(), lastCheck)) return
        }
        if (!GoUtils.isNetworkAvailable(this)) {
            if (manual) toastState?.show(getString(R.string.app_error_network))
            return
        }
        if (manual) toastState?.show(getString(R.string.update_checking))
        updateCheckInFlight = true
        checkingUpdate = true
        ioExecutor.execute {
            try {
                val checker = GiteeReleaseChecker(okHttpClient)
                val releaseInfo = checker.fetchLatestRelease()
                if (releaseInfo == null) {
                    if (manual) {
                        runOnUiThread { toastState?.show(getString(R.string.update_check_failed)) }
                    }
                    return@execute
                }
                sharedPreferences.edit().putLong(PREF_LAST_AUTO_CHECK_TIME, System.currentTimeMillis()).apply()
                val ignoredTag = sharedPreferences.getString(PREF_IGNORED_RELEASE, "")
                if (!checker.isNewerThan(releaseInfo.tagName, currentVersion)) {
                    if (manual) {
                        runOnUiThread { toastState?.show(getString(R.string.update_last)) }
                    }
                    return@execute
                }
                if (!manual && releaseInfo.tagName == ignoredTag) return@execute
                runOnUiThread { releaseDialog = releaseInfo }
            } catch (exception: Exception) {
                if (manual) {
                    runOnUiThread {
                        toastState?.show(buildDetailedToast(R.string.update_check_failed, exception))
                    }
                }
            } finally {
                runOnUiThread {
                    updateCheckInFlight = false
                    checkingUpdate = false
                }
            }
        }
    }

    private fun buildDetailedToast(prefixResId: Int, exception: Exception?): String {
        val detail = exception?.message?.trim().orEmpty()
        return if (detail.isEmpty()) getString(prefixResId) else getString(prefixResId) + " " + detail
    }

    private fun launchBackupPicker(launch: () -> Unit) {
        if (isFinishing || isDestroyed || !backupModel.beginPicker()) return
        try {
            launch()
        } catch (exception: RuntimeException) {
            XLog.e("Unable to launch backup document picker", exception)
            backupModel.onPickerResult()
            toastState?.show(getString(R.string.setting_backup_picker_failed))
        }
    }

    private fun buildImportResult(result: BackupService.ImportResult): String {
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
        return base + missing
    }

    companion object {
        private const val PREF_IGNORED_RELEASE = "pref_ignored_gitee_release"
        private const val PREF_LAST_AUTO_CHECK_TIME = "pref_last_auto_check_time"
    }
}
