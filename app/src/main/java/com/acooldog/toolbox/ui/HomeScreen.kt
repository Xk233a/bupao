package com.acooldog.toolbox.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import com.acooldog.toolbox.route.domain.model.RouteDefinition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.acooldog.toolbox.R
import com.acooldog.toolbox.update.GiteeReleaseInfo
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.theme.MochiTheme

@Composable
fun HomeScreen(
    mockReady: Boolean,
    locationGranted: Boolean,
    routes: List<RouteDefinition>,
    onRunRoute: (RouteDefinition) -> Unit,
    mockDialogVisible: Boolean,
    onOpenCreate: () -> Unit,
    onOpenRun: () -> Unit,
    onOpenLibrary: () -> Unit,
    onMockStatusClick: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onDismissMockDialog: () -> Unit,
) {
    val ready = mockReady && locationGranted
    val colors = MochiTheme.colorScheme
    MochiLargeTitleScaffold(title = stringResource(R.string.app_name)) {
        MochiListSection {
            MochiListRow(
                title = stringResource(when {
                    ready -> R.string.home_mock_on_title
                    !locationGranted -> R.string.home_location_needed
                    else -> R.string.home_mock_off_title
                }),
                subtitle = stringResource(when {
                    ready -> R.string.home_mock_on_detail
                    !locationGranted -> R.string.home_location_detail
                    else -> R.string.home_mock_off_detail
                }),
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = {
                    MochiIonicon(
                        if (ready) "checkmark-circle" else "alert-circle",
                        tint = if (ready) colors.primary else colors.error,
                    )
                },
                chevron = !ready,
                onClick = if (ready) null else onMockStatusClick,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MochiButton(onClick = onOpenRun, modifier = Modifier.weight(1f)) {
                MochiIonicon("navigate", size = 18.dp)
                Text(stringResource(R.string.home_route_run), modifier = Modifier.padding(start = 6.dp))
            }
            MochiButton(onClick = onOpenCreate, modifier = Modifier.weight(1f), style = MochiButtonStyle.Tonal) {
                MochiIonicon("create", size = 18.dp)
                Text(stringResource(R.string.home_route_create), modifier = Modifier.padding(start = 6.dp))
            }
        }
        if (routes.isNotEmpty()) {
            MochiListSection(header = stringResource(R.string.recent_routes)) {
                routes.take(3).forEach { route ->
                    RouteRow(route, onClick = { onRunRoute(route) })
                }
                MochiListRow(
                    title = stringResource(R.string.all_routes),
                    value = routes.size.toString(), chevron = true, onClick = onOpenLibrary,
                )
            }
        } else {
            MochiListSection {
                MochiListRow(
                    title = stringResource(R.string.tab_routes),
                    subtitle = stringResource(R.string.home_route_library_summary),
                    leading = { MochiIonicon("folder-open") },
                    chevron = true, onClick = onOpenLibrary,
                )
            }
        }
    }

    MochiDialog(
        visible = mockDialogVisible,
        onDismissRequest = onDismissMockDialog,
        title = stringResource(R.string.home_mock_off_title),
        message = stringResource(R.string.home_mock_off_detail),
        dismissOnOutsideTap = true,
        actions = persistentListOf(
            MochiDialogAction(
                label = stringResource(R.string.route_share_cancel),
                role = MochiDialogActionRole.Cancel,
                onClick = onDismissMockDialog,
            ),
            MochiDialogAction(
                label = stringResource(R.string.home_mock_dialog_action),
                role = MochiDialogActionRole.Primary,
                onClick = onOpenDeveloperOptions,
            ),
        ),
    )

}

@Composable
fun ReleasePrompt(
    releaseDialog: GiteeReleaseInfo?,
    onDismissUpdate: () -> Unit,
    onDownloadUpdate: (GiteeReleaseInfo) -> Unit,
    onIgnoreUpdate: (GiteeReleaseInfo) -> Unit,
) {
    val release = releaseDialog
    if (release != null) {
        MochiDialog(
            visible = true,
            onDismissRequest = onDismissUpdate,
            title = stringResource(R.string.update_dialog_title),
            message = stringResource(R.string.update_dialog_version, release.tagName),
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.update_dialog_acknowledged),
                    role = MochiDialogActionRole.Cancel,
                    onClick = { onIgnoreUpdate(release) },
                ),
                MochiDialogAction(
                    label = stringResource(R.string.update_dialog_download),
                    role = MochiDialogActionRole.Primary,
                    onClick = { onDownloadUpdate(release) },
                ),
            ),
        ) {
            val changelog = release.changelog.ifEmpty {
                stringResource(R.string.update_dialog_empty_log)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = changelog,
                    style = MochiTheme.textStyles.subhead,
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
