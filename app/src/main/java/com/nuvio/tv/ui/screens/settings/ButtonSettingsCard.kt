package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ButtonsPreview
import com.nuvio.tv.launcher.LauncherSettings

private val BUTTONS: SettingsPreview = { ButtonsPreview(Modifier.fillMaxSize()) }

/** How the app's buttons look, with a few of them on the right side while these are changed. */
@Composable
internal fun ButtonSettingsCard() {
    val s by LauncherSettings.state.collectAsState()
    CompositionLocalProvider(LocalSettingsPreview provides remember { { _: SettingsRowInfo -> BUTTONS } }) {
        SettingsGroupCard(modifier = Modifier.fillMaxWidth(), title = stringResource(R.string.buttons_group), subtitle = stringResource(R.string.buttons_group_help)) {
            SettingsToggleRow(
                title = stringResource(R.string.launcher_highlight),
                subtitle = stringResource(if (s.fullHighlight) R.string.launcher_highlight_on else R.string.launcher_highlight_off),
                checked = s.fullHighlight,
                onToggle = { LauncherSettings.update { it.copy(fullHighlight = !it.fullHighlight) } }
            )
            SliderSettingsItem(
                title = stringResource(R.string.launcher_transparency),
                subtitle = stringResource(R.string.launcher_transparency_help),
                values = LauncherSettings.TRANSPARENCY,
                selected = s.buttonTransparency,
                valueText = "${s.buttonTransparency}%",
                onValueChange = { picked -> LauncherSettings.update { it.copy(buttonTransparency = picked) } }
            )
            SettingsToggleRow(
                title = stringResource(R.string.launcher_border),
                subtitle = stringResource(R.string.launcher_border_help),
                checked = s.buttonBorder,
                onToggle = { LauncherSettings.update { it.copy(buttonBorder = !it.buttonBorder) } }
            )
        }
    }
}
