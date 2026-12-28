package com.nuvio.tv.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/** How long OK is held before something is erased for good. */
private const val HOLD_MS = 4_000L

/**
 * For what can't be undone: OK has to be held while the button fills up. Letting go or moving away
 * starts over. A press that was already down when the button got the focus doesn't count.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HoldToConfirmButton(text: String, onConfirm: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var done by remember { mutableStateOf(false) }
    val confirm by rememberUpdatedState(onConfirm)
    // Counted by the clock: an animation would finish at once on a TV with animations switched off.
    LaunchedEffect(holding) {
        progress = 0f
        if (!holding || done) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (progress < 1f) {
            withFrameNanos { progress = ((it - start) / 1_000_000f / HOLD_MS).coerceIn(0f, 1f) }
        }
        done = true
        holding = false
        confirm()
    }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (focused) Color(0xFF7A3030) else Color(0xFF4A2323))
            .drawBehind { drawRect(Color(0xFFD64545), size = Size(size.width * progress, size.height)) }
            .border(2.dp, if (focused) NuvioTheme.colors.FocusRing else Color.Transparent, shape)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) holding = false
            }
            .onKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (!isOk(native.keyCode)) return@onKeyEvent false
                when (native.action) {
                    AndroidKeyEvent.ACTION_DOWN -> if (native.repeatCount == 0) holding = true
                    AndroidKeyEvent.ACTION_UP -> holding = false
                }
                true
            }
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    holding = true
                    tryAwaitRelease()
                    holding = false
                })
            }
            .semantics { role = Role.Button }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (holding) stringResource(R.string.hold_keep_holding) else text,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

private fun isOk(keyCode: Int): Boolean = keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
    keyCode == AndroidKeyEvent.KEYCODE_ENTER || keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER ||
    keyCode == AndroidKeyEvent.KEYCODE_BUTTON_A
