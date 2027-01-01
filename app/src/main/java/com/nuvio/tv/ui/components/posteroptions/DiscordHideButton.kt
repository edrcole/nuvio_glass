package com.nuvio.tv.ui.components.posteroptions

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.discord.DiscordPresence
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.RoundButtonShape
import com.nuvio.tv.ui.theme.buttonBorder
import com.nuvio.tv.ui.theme.buttonFocusFill
import com.nuvio.tv.ui.theme.buttonFocusInk
import com.nuvio.tv.ui.theme.buttonGray
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DiscordEntryPoint { fun discordPresence(): DiscordPresence }

/** "Hide from Discord" in the menu of a held poster. Nothing until this profile has connected Discord. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DiscordHideButton(id: String, name: String, onDone: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val discord = remember(app) { runCatching { EntryPointAccessors.fromApplication(app, DiscordEntryPoint::class.java).discordPresence() }.getOrNull() } ?: return
    val state by discord.state.collectAsStateWithLifecycle()
    if (!state.connected) return
    val hidden = state.choices.hides(id, name)
    Button(
        onClick = { discord.choose { it.hiding(id, name, !hidden) }; onDone() },
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.colors(
            containerColor = buttonGray(), contentColor = NuvioTheme.colors.TextPrimary,
            focusedContainerColor = buttonFocusFill(), focusedContentColor = buttonFocusInk()
        ),
        shape = ButtonDefaults.shape(RoundButtonShape),
        border = buttonBorder()
    ) { Text(stringResource(if (hidden) R.string.discord_unhide_title else R.string.discord_hide_title)) }
}
