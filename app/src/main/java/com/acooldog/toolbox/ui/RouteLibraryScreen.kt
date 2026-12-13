package com.acooldog.toolbox.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.livedata.observeAsState
import com.acooldog.toolbox.R
import com.acooldog.toolbox.route.domain.model.RouteDefinition
import com.acooldog.toolbox.route.presentation.RouteListViewModel
import com.acooldog.toolbox.utils.GoUtils
import com.acooldog.toolbox.utils.SearchSortUtils
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiBarButton
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiSwipeAction
import ui.feice.mochi.list.MochiSwipeRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme
import java.util.Locale

@Composable
fun RouteLibraryScreen(
    viewModel: RouteListViewModel,
    toastState: MochiToastState,
    deleteTarget: RouteDefinition?,
    onBack: () -> Unit,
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
    val context = LocalContext.current
    val routes by viewModel.routes.observeAsState(emptyList())
    val loading by viewModel.isLoading.observeAsState(false)
    val error by viewModel.error.observeAsState(0)
    val message by viewModel.message.observeAsState(0)
    val batchMessage by viewModel.batchMessage.observeAsState()
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(message) {
        if (message != 0) {
            toastState.show(context.getString(message))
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
    val failed = error != 0
    val colors = MochiTheme.colorScheme
    val listFooter = stringResource(
        if (trimmedQuery.isEmpty()) R.string.route_count_all else R.string.route_count_filtered,
        filtered.size,
    )

    MochiLazyCompactTitleScaffold(
        title = stringResource(R.string.home_route_library),
        listState = rememberLazyListState(),
        navigationIcon = {
            MochiBarIconButton(onClick = onBack) {
                MochiIonicon("arrow-back", contentDescription = stringResource(R.string.route_share_cancel))
            }
        },
        actions = {
            MochiBarIconButton(onClick = onImport, contentKey = "import") {
                MochiIonicon("add", contentDescription = stringResource(R.string.route_import_button))
            }
            MochiBarButton(text = stringResource(R.string.route_import_batch_button), onClick = onBatchImport)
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
                        MochiListRow(
                            title = route.name,
                            subtitle = buildMeta(route),
                            chevron = true,
                            enabled = !loading,
                            onClick = { onRun(route) },
                        )
                    }
                }
            }
        }
    }

    val target = deleteTarget
    if (target != null) {
        MochiDialog(
            visible = true,
            onDismissRequest = onCancelDelete,
            title = stringResource(R.string.route_delete_title),
            message = stringResource(R.string.route_delete_named, target.name),
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.route_share_cancel),
                    role = MochiDialogActionRole.Cancel,
                    onClick = onCancelDelete,
                ),
                MochiDialogAction(
                    label = stringResource(R.string.route_item_delete),
                    role = MochiDialogActionRole.Destructive,
                    onClick = { onConfirmDelete(target) },
                ),
            ),
        )
    }
}

private fun buildMeta(route: RouteDefinition): String {
    val shareTag = when {
        route.shouldMaskMapForSimulation() -> "[隐私路线] "
        route.isDownloadedFromShared -> "[共享下载] "
        route.isSharedRoute -> "[已共享] "
        else -> "[本地路线] "
    }
    return String.format(
        Locale.getDefault(),
        "%s%d 点 · %s",
        shareTag,
        route.points.size,
        GoUtils.timeStamp2Date((route.updatedAt / 1000L).toString()),
    )
}