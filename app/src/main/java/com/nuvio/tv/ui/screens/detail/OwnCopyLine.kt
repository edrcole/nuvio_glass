package com.nuvio.tv.ui.screens.detail

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Usb
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.myfiles.FileNames
import com.nuvio.tv.myfiles.MyFiles
import com.nuvio.tv.myfiles.OwnCopy
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.RoundButtonShape
import com.nuvio.tv.ui.theme.buttonBorder
import com.nuvio.tv.ui.theme.buttonFocusFill
import com.nuvio.tv.ui.theme.buttonFocusInk
import com.nuvio.tv.ui.theme.buttonGray

/** Next to Play when that starts the viewer's own copy: the normal list of sources. */
@Composable
internal fun OtherSourcesButton(onClick: () -> Unit, onFocused: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.onFocusChanged { if (it.isFocused) onFocused() },
        colors = ButtonDefaults.colors(containerColor = buttonGray(), contentColor = NuvioTheme.colors.TextPrimary, focusedContainerColor = buttonFocusFill(), focusedContentColor = buttonFocusInk()),
        shape = ButtonDefaults.shape(RoundButtonShape),
        border = buttonBorder(),
        scale = ButtonDefaults.scale(focusedScale = 1f)
    ) { Text(stringResource(R.string.my_files_other_sources), maxLines = 1) }
}

/** Which drive the viewer's own copy is on and what it is. While that is away, pressing it says what to plug in. */
@Composable
internal fun OwnCopyLine(copy: OwnCopy, onPlay: () -> Unit, onFocused: () -> Unit) {
    val context = LocalContext.current
    val about = if (copy.connected) listOfNotNull(
        FileNames.quality(copy.file.path), MyFiles.sizeOf(copy.file.size), if (copy.file.subtitles.isNotEmpty()) stringResource(R.string.my_files_subtitles_beside) else null
    ).joinToString(", ") else stringResource(R.string.my_files_card_away)
    Surface(
        onClick = onClick@{
            if (copy.connected) return@onClick onPlay()
            Toast.makeText(context, context.getString(if (copy.isShare) R.string.my_files_turn_on else R.string.my_files_plug_in, copy.on), Toast.LENGTH_LONG).show()
            MyFiles.checkConnected()
        },
        modifier = Modifier.fillMaxWidth(0.6f).onFocusChanged { if (it.isFocused) onFocused() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = com.nuvio.tv.ui.theme.rowBorder(RoundedCornerShape(NuvioTheme.radii.md)),
        colors = ClickableSurfaceDefaults.colors(containerColor = buttonGray(), contentColor = NuvioTheme.colors.TextPrimary, focusedContainerColor = buttonFocusFill(), focusedContentColor = buttonFocusInk())
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(if (copy.isShare) Icons.Default.Computer else Icons.Default.Usb, null, Modifier.size(18.dp))
            Text(stringResource(R.string.my_files_your_copy, copy.on), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(about, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
