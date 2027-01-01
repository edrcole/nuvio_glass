package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.home.HomeRowsSetupViewModel
import com.nuvio.tv.myfiles.HomeVideos
import com.nuvio.tv.myfiles.MyFiles
import com.nuvio.tv.ui.screens.library.FileWindow
import com.nuvio.tv.ui.screens.library.MyFilesPage
import com.nuvio.tv.ui.screens.library.MyFilesWindows
import com.nuvio.tv.ui.screens.library.placeLabel
import com.nuvio.tv.ui.screens.library.videosLabel
import com.nuvio.tv.ui.util.uiText
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Library settings: what a downloaded title keeps with it.
 *
 * These sit here rather than under Live TV: a download is a saved movie or series, and the
 * poster it keeps belongs to the downloads library, not to recordings.
 *
 * Laid out like the other settings sections: each group is a titled [SettingsGroupCard].
 */
@Composable
internal fun LibrarySettingsContent(
    viewModel: LibrarySettingsViewModel = hiltViewModel(),
    initialFocusRequester: FocusRequester? = null
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val firstRow = remember { FocusRequester() }
    val context = LocalContext.current
    var showShareDialog by remember { mutableStateOf(false) }
    var askPin by remember { mutableStateOf(false) }
    // Bumped after the share is saved or removed, so the row's label is read again.
    var shareVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        initialFocusRequester?.let { runCatching { it.requestFocus() } }
    }

    if (askPin) {
        LoginPinDialog(settings, onDismiss = { askPin = false }, onUnlocked = { askPin = false; showShareDialog = true })
    }
    if (showShareDialog) {
        SmbShareDialog(
            hidePassword = com.nuvio.tv.livetv.parental.ParentalControls.hideLogins(settings),
            onDismiss = { showShareDialog = false },
            onSaved = { shareVersion++ },
            onRemoved = { shareVersion++; viewModel.onShareRemoved() }
        )
    }

    SettingsPageColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsGroupCard(title = uiText("Storage")) {
            // Where downloads can be kept besides this device: one network share, set up once.
            val shareLabel = remember(shareVersion) { com.nuvio.tv.livetv.record.RecordingStorage.smbLabel(context) }
            val shareConfigured = remember(shareVersion) { com.nuvio.tv.livetv.record.RecordingStorage.isSmbConfigured(context) }
            SettingsActionRow(
                title = stringResource(if (shareConfigured) R.string.iptv_rec_smb_change else R.string.iptv_rec_smb_set_up),
                subtitle = stringResource(R.string.iptv_rec_smb_desc),
                value = shareLabel ?: stringResource(R.string.iptv_rec_smb_not_set_up),
                modifier = Modifier.focusRequester(firstRow),
                onClick = { if (com.nuvio.tv.livetv.parental.ParentalControls.loginsLocked(settings)) askPin = true else showShareDialog = true }
            )
        }
        MyFilesSettings()
        SettingsGroupCard(title = uiText("Posters")) {
            SettingsActionRow(
                title = stringResource(R.string.iptv_settings_download_posters),
                subtitle = stringResource(
                    if (settings.downloadPostersEnabled) R.string.iptv_settings_download_posters_on
                    else R.string.iptv_settings_download_posters_off
                ),
                value = stringResource(
                    if (settings.downloadPostersEnabled) R.string.iptv_settings_on
                    else R.string.iptv_settings_off
                ),
                onClick = { viewModel.setDownloadPostersEnabled(!settings.downloadPostersEnabled) }
            )
            if (settings.downloadPostersEnabled) {
                SettingsActionRow(
                    title = stringResource(R.string.iptv_settings_download_poster_location),
                    subtitle = stringResource(
                        if (settings.downloadPosterLocation == "ALONGSIDE") R.string.iptv_settings_download_poster_alongside_note
                        else R.string.iptv_settings_download_poster_device_note
                    ),
                    value = stringResource(
                        if (settings.downloadPosterLocation == "ALONGSIDE") R.string.iptv_settings_download_poster_alongside
                        else R.string.iptv_settings_download_poster_device
                    ),
                    onClick = {
                        viewModel.setDownloadPosterLocation(
                            if (settings.downloadPosterLocation == "ALONGSIDE") "DEVICE" else "ALONGSIDE"
                        )
                    }
                )
            }
        }
    }
}

/** The same choices as Folders and scanning on the Library's My Files tab, with the same windows behind them. */
@Composable
private fun MyFilesSettings(homeSetup: HomeRowsSetupViewModel = hiltViewModel()) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { MyFiles.start(context) }
    val files by MyFiles.state.collectAsState()
    val homeRows by homeSetup.rows.collectAsState()
    val changes by HomeVideos.changes.collectAsState()
    val inContinue = remember(changes) { HomeVideos.onHome(context) }
    val page = remember { MyFilesPage() }

    SettingsGroupCard(title = stringResource(R.string.my_files_tab)) {
        files.places.forEach { place ->
            androidx.compose.runtime.key(place.id) {
                SettingsActionRow(title = place.name, subtitle = placeLabel(files, place), onClick = { page.open(FileWindow.One(place.id)) })
            }
        }
        SettingsActionRow(title = stringResource(R.string.my_files_add_folder), subtitle = null, onClick = { page.open(FileWindow.Where()) })
        val scan = files.scan
        SettingsActionRow(
            title = stringResource(R.string.my_files_look),
            subtitle = when {
                scan == null -> stringResource(R.string.my_files_look_help)
                scan.done == 0 -> stringResource(R.string.my_files_scan_finding, scan.place, videosLabel(scan.total))
                else -> stringResource(R.string.my_files_scan, scan.place, scan.done, videosLabel(scan.total))
            },
            onClick = { MyFiles.scan(again = true) }
        )
        val titles = homeRows.firstOrNull { it.kind == HomeLiveRow.KIND_FILES && it.source == HomeLiveRow.FILES_TITLES }
        SettingsToggleRow(
            title = stringResource(R.string.my_files_row_titles), subtitle = stringResource(R.string.my_files_row_titles_help), checked = titles != null,
            onToggle = { if (titles != null) homeSetup.remove(titles) else homeSetup.add(HomeLiveRow.files(HomeLiveRow.FILES_TITLES)) }
        )
        val homes = homeRows.firstOrNull { it.kind == HomeLiveRow.KIND_FILES && it.source == HomeLiveRow.FILES_HOME }
        SettingsToggleRow(
            title = stringResource(R.string.my_files_row_home), subtitle = stringResource(R.string.my_files_row_home_help), checked = homes != null,
            onToggle = { if (homes != null) homeSetup.remove(homes) else homeSetup.add(HomeLiveRow.files(HomeLiveRow.FILES_HOME)) }
        )
        SettingsToggleRow(
            title = stringResource(R.string.my_files_on_home), subtitle = stringResource(R.string.my_files_on_home_help), checked = inContinue,
            onToggle = { HomeVideos.setOnHome(context, !inContinue) }
        )
    }
    // Videos are not played from here: none of these windows leads to one.
    MyFilesWindows(files, page) { _, _, _ -> }
}
