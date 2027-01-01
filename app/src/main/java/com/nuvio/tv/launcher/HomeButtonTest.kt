package com.nuvio.tv.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.nuvio.tv.ui.theme.pillContent
import com.nuvio.tv.ui.theme.pillControl

/** Asks for the Home button and tells whether it came back to the app. */
@Composable
internal fun HomeButtonTest(kind: TvKind, test: HomeTest, onGoHome: () -> Unit, onSetUp: () -> Unit, onClose: () -> Unit) {
    // Left for the TV's own Home and came back some other way: the button doesn't open the app.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    DisposableEffect(lifecycle) {
        var left = false
        val watch = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) left = true
            if (event == Lifecycle.Event.ON_RESUME && left) {
                left = false
                scope.launch { delay(500); HomeButton.testCameBackAnotherWay() }
            }
        }
        lifecycle.addObserver(watch)
        onDispose { lifecycle.removeObserver(watch) }
    }
    val (title, text) = when (test) {
        HomeTest.WORKED -> R.string.launcher_test_yes to if (kind == TvKind.FIRE_TV) R.string.launcher_test_yes_fire else R.string.launcher_test_yes_text
        HomeTest.FAILED -> R.string.launcher_test_no to if (kind == TvKind.ANDROID_TV) R.string.launcher_test_no_picker else R.string.launcher_test_no_text
        else -> R.string.launcher_test_ask to R.string.launcher_test_ask_text
    }
    val buttons = when (test) {
        HomeTest.WORKED -> listOf(R.string.launcher_go_home to onGoHome, R.string.launcher_back_to_settings to onClose)
        HomeTest.FAILED -> listOf(R.string.launcher_set_up to onSetUp, R.string.launcher_back_to_settings to onClose)
        else -> listOf(R.string.launcher_not_now to onClose)
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val first = remember { FocusRequester() }
        Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    when (test) { HomeTest.WORKED -> Icons.Outlined.CheckCircle; HomeTest.FAILED -> Icons.Outlined.WarningAmber; else -> Icons.Outlined.Home },
                    null, Modifier.size(56.dp), tint = if (test == HomeTest.FAILED) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.Secondary
                )
                LauncherText(stringResource(title), Modifier.padding(top = 14.dp), size = 28f, weight = FontWeight.Bold)
                LauncherText(
                    stringResource(text), Modifier.padding(top = 6.dp).widthIn(max = 460.dp), size = 15f, maxLines = 3, color = NuvioTheme.colors.TextSecondary
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    buttons.forEachIndexed { index, (label, act) ->
                        var focused by remember { mutableStateOf(false) }
                        Box(
                            (if (index == 0) Modifier.focusRequester(first) else Modifier)
                                .height(36.dp)
                                .pillControl(focused)
                                .onFocusChanged { focused = it.isFocused }
                                .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = act)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center
                        ) { LauncherText(stringResource(label), size = 14f, weight = FontWeight.SemiBold, color = pillContent(focused)) }
                    }
                }
            }
        }
        LaunchedEffect(test) { first.requestFocusAfterFrames() }
    }
}
