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
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.utils.mochiEnableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager
import com.acooldog.toolbox.ui.HomeScreen
import com.acooldog.toolbox.ui.theme.PaodouTheme
import com.acooldog.toolbox.update.GiteeReleaseChecker
import com.acooldog.toolbox.update.GiteeReleaseInfo
import com.acooldog.toolbox.update.UpdateCheckPolicy
import com.acooldog.toolbox.utils.GoUtils
import okhttp3.OkHttpClient
import java.util.concurrent.Executors

class HomeActivity : ComponentActivity() {
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private lateinit var sharedPreferences: SharedPreferences
    private val okHttpClient = OkHttpClient()
    private var updateCheckInFlight = false
    private var toastState by mutableStateOf<MochiToastState?>(null)

    private var mockReady by mutableStateOf(false)
    private var locationGranted by mutableStateOf(false)
    private var checkingUpdate by mutableStateOf(false)
    private var releaseDialog by mutableStateOf<GiteeReleaseInfo?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        refreshMockStatus()
        if (results.values.any { !it }) {
            toastState?.show(getString(R.string.app_error_permission))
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
                SideEffect { toastState = state }
                MochiToastHost(state)
                HomeScreen(
                    mockReady = mockReady,
                    locationGranted = locationGranted,
                    checkingUpdate = checkingUpdate,
                    releaseDialog = releaseDialog,
                    onOpenCreate = { startActivity(Intent(this, RouteCreateActivity::class.java)) },
                    onOpenRun = { startActivity(Intent(this, RouteRunActivity::class.java)) },
                    onOpenLibrary = { startActivity(Intent(this, RouteActivity::class.java)) },
                    onOpenSettings = { startActivity(Intent(this, SettingsActivity::class.java)) },
                    onCheckUpdate = { checkReleaseUpdate(manual = true) },
                    onMockStatusClick = { openMockLocationSettings() },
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
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshMockStatus()
    }

    override fun onDestroy() {
        ioExecutor.shutdownNow()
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
            GoUtils.showEnableMockLocationDialog(this)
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

    companion object {
        private const val PREF_IGNORED_RELEASE = "pref_ignored_gitee_release"
        private const val PREF_LAST_AUTO_CHECK_TIME = "pref_last_auto_check_time"
    }
}