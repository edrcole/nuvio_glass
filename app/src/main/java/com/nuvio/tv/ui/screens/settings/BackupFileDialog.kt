package com.nuvio.tv.ui.screens.settings

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.backup.SetupBackup
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.livetv.crash.RestoreFromPhoneServer
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class BackupFileViewModel @Inject constructor(private val backup: SetupBackup) : ViewModel() {
    private val _received = MutableStateFlow<SetupBackup.Read.Ready?>(null)

    /** A file the phone sent, waiting for a yes. */
    internal val received: StateFlow<SetupBackup.Read.Ready?> = _received
    val restore: StateFlow<SetupBackup.Restore> = backup.restore
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved

    /** Opening starts at the code again (a restore still running keeps showing). */
    fun open() {
        _received.value = null
        _saved.value = false
        backup.clearResult()
    }

    /** Called on the phone page's own thread. */
    fun export(): String = runBlocking { backup.export() }.also { _saved.value = true }

    /** Also on that thread: null when the file can be restored, otherwise what's wrong with it. */
    fun receive(text: String): Int? = when (val file = backup.read(text)) {
        is SetupBackup.Read.Ready -> { _received.value = file; null }
        SetupBackup.Read.TooNew -> R.string.backup_file_too_new
        SetupBackup.Read.NotABackup -> R.string.backup_file_not_a_backup
    }

    fun confirm() { _received.value?.let(backup::startRestore) }
}

/**
 * One code, two jobs: the phone page saves this TV's setup as a .json file, or sends one back.
 * Nothing changes until Restore is chosen here. The page only works while this is open.
 */
@Composable
internal fun BackupFileDialog(syncOn: Boolean, onDismiss: () -> Unit) {
    val viewModel: BackupFileViewModel = hiltViewModel()
    LaunchedEffect(viewModel) { viewModel.open() }
    val received by viewModel.received.collectAsStateWithLifecycle()
    val restore by viewModel.restore.collectAsStateWithLifecycle()
    when {
        restore != SetupBackup.Restore.IDLE -> RestoreProgress(restore, onDismiss)
        received != null -> ConfirmRestore(received!!, syncOn, onConfirm = viewModel::confirm, onDismiss = onDismiss)
        else -> PhoneCode(viewModel, onDismiss)
    }
}

@Composable
private fun PhoneCode(viewModel: BackupFileViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    var handle by remember { mutableStateOf<RestoreFromPhoneServer.Handle?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    val accent = NuvioTheme.colors.Secondary.toArgb()
    DisposableEffect(accent) {
        val h = RestoreFromPhoneServer.start(
            texts = phoneTexts(context),
            accent = String.format(Locale.US, "#%06X", accent and 0xFFFFFF),
            save = RestoreFromPhoneServer.Save(
                heading = context.getString(R.string.backup_file_phone_save_heading),
                text = context.getString(R.string.backup_file_phone_save_text),
                button = context.getString(R.string.backup_file_phone_save_button),
                fileName = { "nuvio-backup-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".json" },
                export = viewModel::export
            )
        ) { body ->
            viewModel.receive(body)?.let { throw RestoreFromPhoneServer.Refused(context.getString(it)) }
            context.getString(R.string.backup_file_phone_check_tv)
        }
        handle = h
        noNetwork = h == null
        onDispose { h?.stop() }
    }
    val qr = remember(handle?.url) { handle?.url?.let { runCatching { QrCodeGenerator.generate(it, 420, margin = 1) }.getOrNull() } }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.backup_file_with_phone), width = 620.dp) {
        if (noNetwork) {
            Note(stringResource(R.string.iptv_settings_connect_this_tv_to_your_home_wi_fi))
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                qr?.let { Image(it.asImageBitmap(), stringResource(R.string.iptv_settings_qr_code), Modifier.size(196.dp)) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                    Note(stringResource(R.string.backup_file_steps))
                    handle?.url?.let {
                        Text(
                            stringResource(R.string.iptv_settings_phone_address, it.removePrefix("http://")),
                            style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextPrimary
                        )
                    }
                }
            }
            if (saved) Text(
                stringResource(R.string.backup_file_sent_to_phone),
                style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.Secondary, modifier = Modifier.fillMaxWidth()
            )
            Note(stringResource(R.string.backup_file_contents))
            Note(stringResource(R.string.backup_file_private))
        }
        Buttons(first = stringResource(R.string.action_close), onFirst = onDismiss)
    }
}

@Composable
private fun ConfirmRestore(file: SetupBackup.Read.Ready, syncOn: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val preview = file.preview
    val locale = LocalContext.current.resources.configuration.locales[0] ?: Locale.getDefault()
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.backup_file_restore_title), width = 620.dp) {
        if (preview.savedAtMs > 0L) {
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(preview.savedAtMs))
            Text(
                if (preview.device.isBlank()) stringResource(R.string.backup_file_saved_on, date)
                else stringResource(R.string.backup_file_saved_on_device, date, preview.device),
                style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary
            )
        }
        if (preview.profiles.isNotEmpty()) Text(
            pluralStringResource(R.plurals.backup_file_profiles, preview.profiles.size, preview.profiles.size, preview.profiles.joinToString(", ")),
            style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary
        )
        Note(stringResource(if (preview.liveTvOnly) R.string.backup_file_replaces_live_tv else R.string.backup_file_replaces))
        if (syncOn) Note(stringResource(R.string.backup_file_other_tvs))
        // Cancel is focused first, so a stray OK press changes nothing.
        Buttons(
            first = stringResource(R.string.action_cancel), onFirst = onDismiss,
            second = stringResource(R.string.iptv_settings_restore), onSecond = onConfirm
        )
    }
}

@Composable
private fun RestoreProgress(state: SetupBackup.Restore, onDismiss: () -> Unit) {
    val working = state == SetupBackup.Restore.WORKING
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(if (working) R.string.backup_file_restoring else R.string.backup_file_restored),
        width = 620.dp
    ) {
        Note(
            stringResource(
                when (state) {
                    SetupBackup.Restore.PARTLY -> R.string.backup_file_partly
                    SetupBackup.Restore.DONE -> R.string.backup_file_done
                    else -> R.string.backup_file_restoring_note
                }
            )
        )
        Buttons(first = stringResource(R.string.action_close), onFirst = onDismiss)
    }
}

@Composable
private fun Note(text: String) = Text(
    text, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, modifier = Modifier.fillMaxWidth()
)

@Composable
private fun Buttons(first: String, onFirst: () -> Unit, second: String? = null, onSecond: () -> Unit = {}) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { focus.requestFocus() }
    }
    SettingsDialogActionRow {
        Box(Modifier.focusRequester(focus)) { SettingsDialogActionButton(text = first, onClick = onFirst) }
        if (second != null) SettingsDialogActionButton(text = second, onClick = onSecond, primary = true)
    }
}

private fun phoneTexts(context: Context): RestoreFromPhoneServer.Texts {
    val tvName = runCatching { android.provider.Settings.Global.getString(context.contentResolver, "device_name") }
        .getOrNull()?.takeIf { it.isNotBlank() } ?: android.os.Build.MODEL ?: context.getString(R.string.iptv_settings_your_tv)
    return RestoreFromPhoneServer.Texts.from(context.resources, tvName).copy(
        title = context.getString(R.string.backup_file_phone_title),
        heading = context.getString(R.string.backup_file_phone_restore_heading),
        instructions = context.getString(R.string.backup_file_phone_restore_text),
        send = context.getString(R.string.iptv_backup_phone_restore_button),
        replace = context.getString(R.string.backup_file_private),
        tooLarge = context.getString(R.string.backup_file_too_large)
    )
}
