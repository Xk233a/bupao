package com.acooldog.toolbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.acooldog.toolbox.R
import com.acooldog.toolbox.utils.GoUtils
import ui.feice.mochi.icons.MochiIonicon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiCompactTitleScaffold

@Composable
fun AboutScreen(onOpenRepo: () -> Unit) {
    val context = LocalContext.current
    MochiCompactTitleScaffold(
        title = stringResource(R.string.about_title),
        navigationIcon = { MochiBackButton() },
    ) {
        MochiListSection {
            MochiListRow(
                title = stringResource(R.string.app_name),
                subtitle = stringResource(R.string.home_intro_detail),
                leading = { MochiIonicon("footsteps") },
            )
            MochiListRow(
                title = stringResource(R.string.setting_version),
                value = GoUtils.getVersionName(context).orEmpty(),
            )
        }
        MochiListSection(footer = stringResource(R.string.about_repo_footer)) {
            MochiListRow(
                title = stringResource(R.string.about_repo),
                subtitle = stringResource(R.string.about_repo_url),
                leading = { MochiIonicon("logo-github") },
                chevron = true,
                onClick = onOpenRepo,
            )
        }
    }
}