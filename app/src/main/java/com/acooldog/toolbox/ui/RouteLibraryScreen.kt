package com.acooldog.toolbox.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.acooldog.toolbox.R
import com.acooldog.toolbox.route.domain.model.RouteDefinition
import com.acooldog.toolbox.route.presentation.RouteListViewModel
import com.acooldog.toolbox.utils.GoUtils
import com.acooldog.toolbox.utils.SearchSortUtils
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiBarButton
import ui.feice.mochi.basic.MochiBarIconDropdown
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiSwipeAction
import ui.feice.mochi.list.MochiSwipeRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.MochiTheme

@Composable
fun RouteLibraryScreen(
    viewModel: RouteListViewModel,
    toastState: MochiToastState,
    deleteTarget: RouteDefinition?,
    onImport: () -> Unit,
    onBatchImport: () -> Unit,
    onCreate: () -> Unit,
    onRun: (RouteDefinition) -> Unit,
    onEdit: (RouteDefinition) -> Unit,
    onShare: (RouteDefinition) -> Unit,
    onRequestDelete: (RouteDefinition) -> Unit,
    onConfirmDelete: (RouteDefinition) -> Unit,
    onCancelDelete: () -> Unit,
) {
    val messageResources = androidx.compose.ui.platform.LocalResources.current
    val routes by viewModel.routes.observeAsState(emptyList())
    val loading by viewModel.isLoading.observeAsState(false)
    val error by viewModel.error.observeAsState(0)
    val message by viewModel.message.observeAsState(0)
    val batchMessage by viewModel.batchMessage.observeAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var importMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        if (message != 0) {
            toastState.show(messageResources.getString(message))
            viewModel.consumeMessage()
        }
    }

    LaunchedEffect(batchMessage) {
        batchMessage?.let {
            toastState.show(it)
            viewModel.consumeBatchMessage()
        }
    }

    val trimmedQuery = query.trim()
    val filtered = routes.filter { SearchSortUtils.matches(trimmedQuery, it.name) }
    val failed = error != 0 && error != R.string.route_skipped
    val skippedMessage = stringResource(R.string.route_skipped)
    LaunchedEffect(error) {
        if (error == R.string.route_skipped) toastState.show(skippedMessage)
    }
    val colors = MochiTheme.colorScheme
    val listFooter = stringResource(
        if (trimmedQuery.isEmpty()) R.string.route_count_all else R.string.route_count_filtered,
        filtered.size,
    )

    MochiLazyLargeTitleScaffold(
        title = stringResource(R.string.tab_routes),
        listState = rememberLazyListState(),
        actions = {
            MochiBarIconDropdown(
                expanded = importMenuExpanded,
                onExpandedChange = { importMenuExpanded = it },
                items = persistentListOf(
                    MochiItem(stringResource(R.string.route_import_button)),
                    MochiItem(stringResource(R.string.route_import_batch_button)),
                ),
                onItemClick = { index ->
                    importMenuExpanded = false
                    if (index == 0) onImport() else onBatchImport()
                },
                contentKey = "import",
            ) {
                MochiIonicon("download", contentDescription = stringResource(R.string.route_import_button))
            }
            MochiBarButton(text = stringResource(R.string.home_route_create), onClick = onCreate)
        },
        searchBar = {
            MochiSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(R.string.route_library_search_hint),
                onCancel = { query = "" },
            )
        },
    ) {
        if (failed) {
            item(key = "error") {
                MochiEmptyState(
                    title = stringResource(error),
                    action = {
                        MochiButton(
                            onClick = { viewModel.refresh() },
                            style = MochiButtonStyle.Tonal,
                        ) {
                            Text(stringResource(R.string.route_retry))
                        }
                    },
                )
            }
        } else if (filtered.isEmpty() && !loading) {
            item(key = "empty") {
                MochiEmptyState(
                    title = stringResource(
                        if (trimmedQuery.isEmpty()) R.string.route_library_empty else R.string.route_library_search_empty
                    ),
                    icon = { MochiIonicon("map") },
                    action = if (trimmedQuery.isEmpty()) {
                        {
                            MochiButton(
                                onClick = onCreate,
                                style = MochiButtonStyle.Tonal,
                            ) {
                                Text(stringResource(R.string.home_route_create))
                            }
                        }
                    } else {
                        null
                    },
                )
            }
        } else {
            mochiListSection(
                key = "routes",
                footer = listFooter,
            ) {
                rows(filtered, key = { it.id }) { route ->
                    val readOnlyPrivacyRoute = route.isDownloadedFromShared && route.isPrivacyProtected
                    val actions = buildList {
                        if (!readOnlyPrivacyRoute) {
                            add(MochiSwipeAction(
                                label = stringResource(R.string.route_item_edit),
                                color = colors.primary,
                                onClick = { onEdit(route) },
                            ))
                        }
                        add(MochiSwipeAction(
                            label = stringResource(R.string.route_item_export),
                            color = colors.tertiary,
                            onClick = { onShare(route) },
                        ))
                        add(MochiSwipeAction(
                            label = stringResource(R.string.route_item_delete),
                            color = colors.error,
                            onClick = { onRequestDelete(route) },
                        ))
                    }
                    MochiSwipeRow(actions = actions, fullSwipe = false) {
                        RouteRow(route, enabled = !loading, onClick = { onRun(route) })
                    }
                }
            }
        }
    }

    val target = deleteTarget
    if (target != null) {
        val deleteHandled = remember(target.id) { mutableStateOf(false) }
        MochiDialog(
            visible = true,
            onDismissRequest = { if (!deleteHandled.value) onCancelDelete() },
            title = stringResource(R.string.route_delete_title),
            message = stringResource(R.string.route_delete_named, target.name),
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.route_share_cancel),
                    role = MochiDialogActionRole.Cancel,
                    onClick = { deleteHandled.value = true; onCancelDelete() },
                ),
                MochiDialogAction(
                    label = stringResource(R.string.route_item_delete),
                    role = MochiDialogActionRole.Destructive,
                    onClick = { deleteHandled.value = true; onConfirmDelete(target) },
                ),
            ),
        )
    }
}

@Composable
internal fun RouteRow(route: RouteDefinition, enabled: Boolean = true, onClick: () -> Unit) {
    val tag = when {
        route.shouldMaskMapForSimulation() -> R.string.tag_private
        route.isDownloadedFromShared -> R.string.tag_downloaded
        route.isSharedRoute -> R.string.tag_shared
        else -> R.string.tag_local
    }
    MochiListRow(
        title = route.name,
        subtitle = stringResource(
            R.string.route_meta_format, stringResource(tag), route.points.size,
            GoUtils.timeStamp2Date((route.updatedAt / 1000L).toString()),
        ),
        leading = { MochiIonicon(if (route.shouldMaskMapForSimulation()) "lock-closed" else "map") },
        chevron = true, enabled = enabled, onClick = onClick,
    )
}
