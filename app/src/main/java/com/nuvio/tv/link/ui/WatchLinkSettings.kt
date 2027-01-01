package com.nuvio.tv.link.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Watch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.link.WatchRemote
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionRow
import com.nuvio.tv.ui.screens.settings.SettingsListScope
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.theme.NuvioTheme

/** The phones and watches on the Remote buttons page. */
internal fun SettingsListScope.watchLinkRows(
    on: Boolean,
    portTaken: Boolean,
    known: List<WatchRemote.Known>,
    onToggle: () -> Unit,
    address: suspend () -> String?,
    /** Null where this TV can't put the app on a watch. */
    onInstall: (() -> Unit)? = null,
    /** A watch this TV set up that can have a newer version. */
    updateFor: String? = null,
    onUpdate: () -> Unit = {},
    /** The remote in a phone's browser. */
    onQr: (() -> Unit)? = null,
    onOpen: (WatchRemote.Known) -> Unit
) {
    item(key = "link") {
        SettingsToggleRow(
            title = stringResource(R.string.watch_link_title), subtitle = stringResource(R.string.watch_link_help),
            checked = on, onToggle = onToggle, modifier = Modifier.testTag("watch_link_on")
        )
    }
    if (onQr != null) item(key = "link_qr") {
        SettingsActionRow(
            title = stringResource(R.string.watch_web_row), subtitle = stringResource(R.string.watch_web_row_help),
            leadingIcon = Icons.Default.QrCode2, onClick = onQr, modifier = Modifier.testTag("watch_link_qr")
        )
    }
    if (onInstall != null) item(key = "link_install") {
        SettingsActionRow(
            title = stringResource(R.string.watch_install_row), subtitle = stringResource(R.string.watch_install_row_help),
            leadingIcon = Icons.Default.Watch, onClick = onInstall, modifier = Modifier.testTag("watch_install")
        )
    }
    if (updateFor != null) item(key = "link_update") {
        SettingsActionRow(
            title = stringResource(R.string.watch_install_update_row, updateFor), subtitle = stringResource(R.string.watch_install_update_help),
            leadingIcon = Icons.Default.Watch, onClick = onUpdate, modifier = Modifier.testTag("watch_update")
        )
    }
    if (!on) return
    item(key = "link_address") {
        val here by produceState<String?>(null, portTaken) { value = address() }
        SettingsActionRow(
            title = stringResource(R.string.watch_link_address),
            subtitle = stringResource(if (portTaken) R.string.watch_link_taken_help else R.string.watch_link_address_help),
            value = here?.takeIf { !portTaken } ?: stringResource(R.string.watch_link_unavailable),
            onClick = {}, modifier = Modifier.testTag("watch_link_address")
        )
    }
    item(key = "linked") {
        if (known.isEmpty()) Text(
            stringResource(R.string.watch_link_none), Modifier.padding(horizontal = 6.dp, vertical = 6.dp).testTag("watch_link_none"),
            color = NuvioTheme.colors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp
        ) else KnownRow(known.first(), onOpen)
    }
    items(known.drop(1), key = { "linked_" + it.id }) { KnownRow(it, onOpen) }
}

@Composable
private fun KnownRow(remote: WatchRemote.Known, onOpen: (WatchRemote.Known) -> Unit) = SettingsActionRow(
    title = remote.name,
    subtitle = stringResource(R.string.watch_link_remove_help),
    value = when {
        remote.connected -> stringResource(R.string.watch_link_now)
        remote.lastUsed > 0 -> stringResource(
            R.string.watch_link_last,
            DateUtils.getRelativeTimeSpanString(remote.lastUsed, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        )
        else -> null
    },
    leadingIcon = if (remote.kind != "watch") Icons.Default.PhoneAndroid else Icons.Default.Watch,
    onClick = { onOpen(remote) },
    modifier = Modifier.testTag("watch_link_known")
)

@Composable
internal fun WatchRemoveDialog(name: String, onRemove: () -> Unit, onKeep: () -> Unit) {
    val keep = remember { FocusRequester() }
    LaunchedEffect(Unit) { keep.requestFocusAfterFrames() }
    NuvioDialog(
        onDismiss = onKeep, title = stringResource(R.string.watch_link_remove_title, name),
        subtitle = stringResource(R.string.watch_link_remove_message), compact = true
    ) {
        SettingsDialogActionRow {
            SettingsDialogActionButton(stringResource(R.string.watch_link_remove), onRemove, modifier = Modifier.testTag("watch_link_remove"))
            SettingsDialogActionButton(stringResource(R.string.watch_link_keep), onKeep, modifier = Modifier.focusRequester(keep))
        }
    }
}
