package com.nuvio.tv.ui.screens.settings

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.livetv.thumbs.SeekrKeyServer
import com.nuvio.tv.livetv.thumbs.SeekrSettings
import com.nuvio.tv.livetv.thumbs.seekrKey
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.addon.QrCodeOverlay
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.seekr.previews.android.Seekr
import com.nuvio.tv.ui.theme.RoundButtonShape
import com.nuvio.tv.ui.theme.buttonBorder
import com.nuvio.tv.ui.theme.buttonFocusFill
import com.nuvio.tv.ui.theme.buttonFocusInk
import com.nuvio.tv.ui.theme.buttonGray

/** Settings > Playback > Seek Thumbnails: the Seekr rows. */
@Composable
internal fun SeekrSettingsRows(thumbnailsOn: Boolean) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { SeekrSettings.load(context) }
    val s by SeekrSettings.values.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var keyUnconfirmed by remember { mutableStateOf(false) }
    LaunchedEffect(s.apiKey, s.enabled) {
        keyUnconfirmed = false
        if (s.ready) keyUnconfirmed = withContext(Dispatchers.IO) {
            !runCatching { Seekr.create(apiKey = s.apiKey).validateKey() }.getOrDefault(false)
        }
    }

    SettingsToggleRow(
        title = stringResource(R.string.iptv_seekr_title),
        subtitle = stringResource(R.string.iptv_seekr_subtitle),
        checked = s.enabled,
        enabled = thumbnailsOn,
        onToggle = {
            val on = !s.enabled
            SeekrSettings.save(context) { it.copy(enabled = on) }
            if (on && s.apiKey.isEmpty()) editing = true
        }
    )
    SettingsActionRow(
        title = stringResource(R.string.iptv_seekr_key),
        subtitle = stringResource(R.string.iptv_seekr_key_desc),
        value = stringResource(if (s.apiKey.isEmpty()) R.string.iptv_seekr_key_none else R.string.iptv_seekr_key_set),
        enabled = thumbnailsOn,
        leadingIcon = Icons.Default.VpnKey,
        onClick = { editing = true }
    )
    if (keyUnconfirmed) SettingsNote(stringResource(R.string.iptv_seekr_key_bad), tone = SettingsNoteTone.Warning)
    if (editing) SeekrKeyDialog(hasKey = s.apiKey.isNotEmpty(), onDone = { editing = false })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeekrKeyDialog(hasKey: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<Int?>(null) }
    var server by remember { mutableStateOf<SeekrKeyServer?>(null) }
    val field = remember { FocusRequester() }
    val phone = remember { FocusRequester() }
    val shape = RoundedCornerShape(10.dp)
    DisposableEffect(server) {
        val running = server
        onDispose { running?.stop() }
    }

    fun store(key: String) {
        SeekrSettings.save(context) { it.copy(apiKey = key) }
        onDone()
    }
    fun submit() {
        val key = seekrKey(input)
        if (key == null) message = R.string.iptv_seekr_page_invalid else store(key)
    }
    fun showPhone() {
        if (DeviceIpAddress.get(context) == null) { message = R.string.error_network_required; return }
        val main = Handler(Looper.getMainLooper())
        // A moment before this closes (and the page with it), so the phone gets its answer.
        val running = SeekrKeyServer.start(context) { key -> main.postDelayed({ store(key) }, 1_000L) }
        message = if (running == null) R.string.error_server_ports_unavailable else null
        server = running
    }

    LaunchedEffect(Unit) { phone.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = onDone, title = stringResource(R.string.iptv_seekr_key), subtitle = stringResource(R.string.iptv_seekr_key_desc), width = 700.dp) {
        Card(
            onClick = { field.requestFocus(); keyboard?.show() },
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundElevated,
                focusedContainerColor = NuvioTheme.colors.BackgroundElevated
            ),
            border = CardDefaults.border(
                border = Border(BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border), shape = shape),
                focusedBorder = Border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = shape)
            ),
            shape = CardDefaults.shape(shape),
            scale = CardDefaults.scale(focusedScale = 1f)
        ) {
            Box(Modifier.padding(horizontal = 14.dp, vertical = NuvioTheme.spacing.md)) {
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    // The text editor keeps Down for its cursor, even on a single line.
                    modifier = Modifier.fillMaxWidth().focusRequester(field).onPreviewKeyEvent { event ->
                        val native = event.nativeKeyEvent
                        if (native.keyCode != KeyEvent.KEYCODE_DPAD_DOWN) false else {
                            if (native.action == KeyEvent.ACTION_DOWN) phone.requestFocus()
                            true
                        }
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); submit() }),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = NuvioTheme.colors.TextPrimary),
                    cursorBrush = SolidColor(NuvioTheme.colors.Primary),
                    decorationBox = { inner ->
                        if (input.isEmpty()) Text(
                            stringResource(R.string.iptv_seekr_key_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = NuvioTheme.colors.TextTertiary
                        )
                        inner()
                    }
                )
            }
        }
        message?.let { SettingsNote(stringResource(it), tone = SettingsNoteTone.Warning) }
        // Wraps: the buttons don't fit on one line in every language.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            KeyButton(R.string.iptv_seekr_phone, Modifier.focusRequester(phone), ::showPhone)
            KeyButton(R.string.action_save, onClick = ::submit)
            if (hasKey) KeyButton(R.string.action_clear) { store("") }
            KeyButton(R.string.action_cancel, onClick = onDone)
        }
    }

    server?.let { running ->
        val address = remember(running) { "http://${DeviceIpAddress.get(context)}:${running.listeningPort}${running.path}" }
        val code: @Composable () -> Unit = {
            QrCodeOverlay(
                qrBitmap = remember(address) { runCatching { QrCodeGenerator.generate(address, 420, margin = 1) }.getOrNull() },
                serverUrl = address,
                instruction = stringResource(R.string.iptv_seekr_phone_scan),
                onClose = { server = null }
            )
        }
        if (LocalSettingsHost.current != null) SettingsPane(title = "", onDismiss = { server = null }, wide = true, bare = true, content = code)
        else Dialog(
            onDismissRequest = { server = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            content = code
        )
    }
}

@Composable
private fun KeyButton(label: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.colors(
            containerColor = buttonGray(),
            contentColor = NuvioTheme.colors.TextPrimary,
            focusedContainerColor = buttonFocusFill(),
            focusedContentColor = buttonFocusInk()
        ),
        shape = ButtonDefaults.shape(RoundButtonShape),
        border = buttonBorder()
    ) { Text(stringResource(label)) }
}
