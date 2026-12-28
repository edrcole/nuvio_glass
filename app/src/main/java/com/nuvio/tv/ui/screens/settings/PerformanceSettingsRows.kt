package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.performance.DevicePerformance

/** The choices that belong to this box: lighter looks, See all on long rows, and launcher services. */
@Composable
internal fun PerformanceSettingsRows() {
    val state by DevicePerformance.state.collectAsStateWithLifecycle()
    SettingsToggleRow(
        title = stringResource(R.string.performance_mode),
        subtitle = stringResource(R.string.performance_mode_sub),
        checked = state.lighter,
        onToggle = { DevicePerformance.setLighter(!state.lighter) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.performance_see_all),
        subtitle = stringResource(R.string.performance_see_all_sub),
        checked = state.seeAllRows,
        onToggle = { DevicePerformance.setSeeAllRows(!state.seeAllRows) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.performance_launcher),
        subtitle = stringResource(R.string.performance_launcher_sub),
        checked = state.quietForLaunchers,
        onToggle = { DevicePerformance.setQuietForLaunchers(!state.quietForLaunchers) }
    )
}
