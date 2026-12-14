package com.acooldog.toolbox.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.acooldog.toolbox.R
import com.acooldog.toolbox.utils.SearchSortUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.*
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.theme.MochiTheme

@Composable
internal fun RouteSheetHeader(title: String, sheet: MochiSheetState) {
    MochiSheetHeader(title = title, navigationIcon = {
        MochiBarIconButton(onClick = sheet::hide) {
            MochiIonicon("close", contentDescription = stringResource(R.string.route_share_cancel))
        }
    })
}

@Composable
internal fun ChoiceSheet(
    title: String,
    labels: List<String>,
    description: String? = null,
    action: String? = null,
    secondary: String? = null,
    onSecondary: (Int) -> Unit = {},
    preview: ((Int) -> Unit)? = null,
    onSelect: (Int) -> Unit,
    close: () -> Unit,
) {
    val sheet = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Large))
    var query by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val results by produceState(labels.indices.toList(), labels, query) {
        value = withContext(Dispatchers.Default) {
            labels.indices.filter { query.isBlank() || SearchSortUtils.matches(query, labels[it]) }
        }
        list.scrollToItem(0)
    }
    LaunchedEffect(sheet) { sheet.show() }
    MochiSheet(state = sheet, onDismiss = close) {
        RouteSheetHeader(title, sheet)
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            description?.let { Text(it, style = MochiTheme.textStyles.footnote, color = MochiTheme.colorScheme.onSurfaceVariant) }
            MochiSearchBar(query = query, onQueryChange = { query = it }, onCancel = { query = "" },
                placeholder = stringResource(R.string.app_search_tips))
            LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 16.dp)) {
                if (results.isEmpty()) item { Text(stringResource(R.string.app_search_null)) }
                items(results, key = { it }) { index ->
                    val select = { if (sheet.isVisible) { sheet.hide(); onSelect(index) } }
                    MochiListCard(Modifier.fillMaxWidth()) {
                        MochiListRow(title = labels[index], onClick = select, chevron = action == null && preview == null,
                            trailing = preview?.let { play -> { MochiIconButton(onClick = { play(index) }) {
                                MochiIonicon("play", contentDescription = stringResource(R.string.route_link_ringtone_play))
                            } } })
                        if (action != null && secondary != null) {
                            Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MochiButton(onClick = select, modifier = Modifier.weight(1f)) { Text(action) }
                                MochiButton(onClick = { if (sheet.isVisible) { sheet.hide(); onSecondary(index) } }, style = MochiButtonStyle.Tonal,
                                    modifier = Modifier.weight(1f)) { Text(secondary) }
                            }
                        }
                    }
                }
            }
        }
    }
}
