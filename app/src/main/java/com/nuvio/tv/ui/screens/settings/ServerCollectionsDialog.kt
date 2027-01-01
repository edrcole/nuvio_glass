@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.R
import com.nuvio.tv.data.mediaserver.ServerConnection
import com.nuvio.tv.data.mediaserver.ServerLibrary
import com.nuvio.tv.data.mediaserver.messageRes
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioDialog

/** Every collection of a server; the ones switched on have their own row on Home. */
@Composable
internal fun ServerCollectionsDialog(connection: ServerConnection, viewModel: MediaServersViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var all by remember { mutableStateOf<List<ServerLibrary>?>(null) }
    val rows = connection.libraries.filter { it.isCollectionRow }
    LaunchedEffect(connection.id) {
        val found = viewModel.collections(connection.id) { Toast.makeText(context, context.getString(it.messageRes()), Toast.LENGTH_SHORT).show() }
            ?: return@LaunchedEffect onDismiss()
        // One that is gone from the server can still be switched off.
        all = rows.filter { row -> found.none { it.id == row.id } } + found
    }
    val list = all
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.servers_collections),
        subtitle = stringResource(if (list?.isEmpty() == true) R.string.servers_collections_none else R.string.servers_collections_note)
    ) {
        if (list == null) {
            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { LoadingIndicator() }
            return@NuvioDialog
        }
        if (list.isEmpty()) return@NuvioDialog SettingsDialogActionButton(text = stringResource(R.string.action_close), onClick = onDismiss)
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            repeat(2) { withFrameNanos { } }
            runCatching { first.requestFocus() }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(list, key = { _, c -> c.id }) { index, collection ->
                val shown = rows.any { it.id == collection.id }
                SettingsToggleRow(
                    title = collection.name,
                    subtitle = null,
                    checked = shown,
                    onToggle = { viewModel.setCollectionRow(connection.id, collection, !shown) },
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier
                )
            }
        }
    }
}
