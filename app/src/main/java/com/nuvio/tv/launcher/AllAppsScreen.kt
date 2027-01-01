@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nuvio.tv.launcher

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.theme.NuvioTheme

/** Every app on this TV, opened from the end of the apps row or from Apps in the menu. */
@Composable
fun AllAppsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val installed by InstalledApps.apps.collectAsState()
    val choices by LauncherSettings.state.collectAsState()
    var menuFor by remember { mutableStateOf<InstalledApp?>(null) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { InstalledApps.start(context) }
    BackHandler(onBack = onBack)
    val apps = installed
    val onHome = remember(apps, choices.homeApps) { homeApps(apps.orEmpty(), choices.homeApps).map { it.packageName } }

    Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(top = 30.dp)) {
        Row(Modifier.padding(horizontal = 48.dp), verticalAlignment = Alignment.Bottom) {
            LauncherText(stringResource(R.string.launcher_all_apps), size = 24f, weight = FontWeight.Bold)
            if (apps != null) LauncherText(
                stringResource(R.string.launcher_apps_count, apps.size), Modifier.padding(start = 12.dp, bottom = 3.dp),
                size = 13f, color = NuvioTheme.colors.TextSecondary
            )
        }
        if (apps == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(6),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                var focused by remember { mutableStateOf(false) }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                        .onFocusChanged { focused = it.isFocused }
                        .combinedClickable(
                            remember { MutableInteractionSource() }, null,
                            onLongClick = { menuFor = app },
                            onClick = { if (!InstalledApps.open(context, app.packageName)) toast(context, R.string.launcher_app_gone) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AppCircle(app.packageName, focused, false, Modifier.padding(4.dp))
                    LauncherText(
                        app.name, Modifier.padding(top = 5.dp, start = 4.dp, end = 4.dp), size = 12.5f,
                        weight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (focused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
                    )
                }
            }
        }
        LauncherText(
            stringResource(if (choices.showApps) R.string.launcher_apps_hold else R.string.launcher_apps_row_off),
            Modifier.align(Alignment.CenterHorizontally).padding(bottom = 18.dp), size = 12.5f, color = NuvioTheme.colors.TextSecondary
        )
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { first.requestFocus() }
        }
    }

    menuFor?.let { app ->
        val here = app.packageName in onHome
        LauncherMenu(
            app.name,
            buildList {
                add(stringResource(R.string.launcher_app_open) to { InstalledApps.open(context, app.packageName); Unit })
                if (choices.showApps) add(
                    stringResource(if (here) R.string.launcher_app_remove else R.string.launcher_app_add) to {
                        LauncherSettings.update { it.copy(homeApps = if (here) onHome - app.packageName else onHome + app.packageName) }
                        Toast.makeText(
                            context, context.getString(if (here) R.string.launcher_app_removed else R.string.launcher_app_added, app.name), Toast.LENGTH_SHORT
                        ).show()
                    }
                )
                add(stringResource(R.string.launcher_app_info) to { InstalledApps.openInfo(context, app.packageName); Unit })
            }
        ) { menuFor = null }
    }
}
