package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.nuvio.tv.R
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.parental.RecoveryCode
import com.nuvio.tv.ui.components.HoldToConfirmButton
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ParentalPinViewModel @Inject constructor(private val prefs: LiveTvPreferences) : ViewModel() {
    val hasCode = prefs.hasRecoveryCode
    suspend fun check(code: String): Boolean = prefs.checkRecoveryCode(code)
    suspend fun newPin(pin: String): String = prefs.setParentalPin(pin, freshCode = true).orEmpty()
    suspend fun reset() = prefs.resetLiveTv()
}

/** Asks for the parental PIN, with a way out for someone who forgot it. */
@Composable
internal fun ParentalPinDialog(
    title: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var forgot by remember { mutableStateOf(false) }
    if (forgot) {
        ForgotPinDialog(onDismiss)
        return
    }
    TextInputDialog(
        title = title, initial = "", hint = "PIN", confirmLabel = confirmLabel, numeric = true,
        onDismiss = onDismiss, onConfirm = onConfirm,
        other = stringResource(R.string.pin_forgot) to { forgot = true }
    )
}

private enum class ForgotStep { CODE, PIN, SHOW, RESET }

/**
 * The recovery code, then a new PIN and a new code. Without a code, the only way on is erasing
 * Live TV on this profile.
 */
@Composable
internal fun ForgotPinDialog(onDismiss: () -> Unit, viewModel: ParentalPinViewModel = hiltViewModel()) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<ForgotStep?>(null) }
    var wrong by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var newCode by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { step = if (viewModel.hasCode.first()) ForgotStep.CODE else ForgotStep.RESET }
    fun once(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { try { block() } finally { busy = false } }
    }
    when (step) {
        null -> Unit
        ForgotStep.CODE -> key(step) {
            TextInputDialog(
                title = stringResource(if (wrong) R.string.pin_code_wrong else R.string.pin_code_enter),
                initial = "", hint = stringResource(R.string.pin_code_hint),
                confirmLabel = stringResource(R.string.iptv_settings_next), numeric = true,
                onDismiss = onDismiss,
                onConfirm = { entered -> once { if (viewModel.check(entered)) { wrong = false; step = ForgotStep.PIN } else wrong = true } },
                other = stringResource(R.string.pin_code_lost) to { step = ForgotStep.RESET }
            )
        }
        ForgotStep.PIN -> key(step) {
            TextInputDialog(
                title = stringResource(if (wrong) R.string.iptv_settings_the_pin_needs_4_to_8_digits else R.string.iptv_settings_choose_a_pin_4_to_8_digits),
                initial = "", hint = stringResource(R.string.iptv_settings_new_pin),
                confirmLabel = stringResource(R.string.action_save), numeric = true,
                onDismiss = onDismiss,
                onConfirm = { entered ->
                    val pin = entered.trim()
                    if (pin.length in 4..8 && pin.all(Char::isDigit)) once { newCode = viewModel.newPin(pin); step = ForgotStep.SHOW }
                    else wrong = true
                }
            )
        }
        ForgotStep.SHOW -> RecoveryCodeDialog(newCode, onDismiss)
        ForgotStep.RESET -> {
            val cancel = remember { FocusRequester() }
            LiveDialog(onDismiss = onDismiss) {
                LiveText(stringResource(R.string.pin_reset_title), size = 20.sp, weight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                LiveText(stringResource(R.string.pin_reset_text), size = 15.sp, color = NuvioTheme.colors.TextSecondary, maxLines = 12)
                Spacer(Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuItem(stringResource(R.string.action_cancel), Modifier.focusRequester(cancel), onClick = onDismiss)
                    HoldToConfirmButton(stringResource(R.string.pin_reset_hold), onConfirm = { once { viewModel.reset(); onDismiss() } })
                }
            }
            LaunchedEffect(Unit) { delay(80); runCatching { cancel.requestFocus() } }
        }
    }
}

/** Shows a recovery code to write down. */
@Composable
internal fun RecoveryCodeDialog(code: String, onDismiss: () -> Unit) {
    val done = remember { FocusRequester() }
    LiveDialog(onDismiss = onDismiss) {
        LiveText(stringResource(R.string.pin_code_title), size = 20.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        LiveText(RecoveryCode.shown(code), size = 34.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        LiveText(stringResource(R.string.pin_code_text), size = 15.sp, color = NuvioTheme.colors.TextSecondary, maxLines = 8)
        Spacer(Modifier.height(16.dp))
        MenuItem(stringResource(R.string.pin_code_done), Modifier.focusRequester(done), onClick = onDismiss)
    }
    LaunchedEffect(Unit) { delay(80); runCatching { done.requestFocus() } }
}
