package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.ui.util.uiText
import com.nuvio.tv.data.local.AVAILABLE_SUBTITLE_LANGUAGES
import com.nuvio.tv.data.local.AudioLanguageOption
import com.nuvio.tv.data.local.AudioOutputChannels
import com.nuvio.tv.data.local.DownmixLfeLevel
import com.nuvio.tv.data.local.NightMode
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.SoundOutput
import com.nuvio.tv.data.local.displayName
import com.nuvio.tv.music.VideoEqualizerDialog
import com.nuvio.tv.data.local.EvenVolume
import com.nuvio.tv.music.VideoEqualizerSettings
import com.nuvio.tv.ui.screens.player.evenVolumeLabel

/** How loud things are. The same choices are in the player's audio menu. */
@Composable
internal fun PlaybackVolumeSection(
    settings: PlayerSettings,
    onUpdate: PlaybackSettingsUpdate,
    onOpenDialog: (PlaybackDialog) -> Unit
) {
    val enabled = settings.playerPreference != PlayerPreference.EXTERNAL
    // Live TV has its own player, so this one always does something.
    SettingsActionRow(
        title = stringResource(R.string.volume_even),
        subtitle = stringResource(R.string.volume_even_help),
        value = evenVolumeLabel(settings.evenVolume),
        onClick = { onOpenDialog(PlaybackDialog.EVEN_VOLUME) }
    )
    if (settings.usesExoPlayerEngine) SettingsActionRow(
        title = stringResource(R.string.audio_night_mode),
        subtitle = stringResource(R.string.audio_night_mode_sub),
        value = nightModeLabel(settings.nightMode),
        enabled = enabled,
        onClick = { onOpenDialog(PlaybackDialog.NIGHT_MODE) }
    )
    SettingsActionRow(
        title = stringResource(R.string.audio_mix_label),
        subtitle = stringResource(R.string.volume_boost_help),
        value = volumeBoostLabel(if (settings.persistAudioAmplification) settings.audioAmplificationDb else 0),
        enabled = enabled,
        onClick = { onOpenDialog(PlaybackDialog.VOLUME_BOOST) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.volume_boost_keep),
        subtitle = stringResource(R.string.volume_boost_keep_help),
        checked = settings.persistAudioAmplification,
        onToggle = { onUpdate { setPersistAudioAmplification(!settings.persistAudioAmplification) } },
        enabled = enabled
    )
}

@Composable
private fun volumeBoostLabel(db: Int): String =
    if (db <= 0) stringResource(R.string.audio_night_mode_off) else "+$db dB"

@Composable
internal fun PlaybackAudioSection(
    settings: PlayerSettings,
    onUpdate: PlaybackSettingsUpdate,
    onOpenDialog: (PlaybackDialog) -> Unit
) {
    val enabled = settings.playerPreference != PlayerPreference.EXTERNAL
    val isExoEngine = settings.usesExoPlayerEngine

    SettingsNote(text = stringResource(R.string.audio_passthrough_info))

    SettingsActionRow(
        title = stringResource(R.string.audio_preferred_lang),
        subtitle = null,
        value = audioLanguageLabel(settings.preferredAudioLanguage),
        enabled = enabled,
        onClick = { onOpenDialog(PlaybackDialog.AUDIO_LANGUAGE) }
    )
    SettingsActionRow(
        title = stringResource(R.string.sub_secondary_lang),
        subtitle = null,
        value = secondaryAudioLanguageLabel(settings.secondaryPreferredAudioLanguage),
        enabled = enabled,
        onClick = { onOpenDialog(PlaybackDialog.SECONDARY_AUDIO_LANGUAGE) }
    )

    if (isExoEngine) {
        SettingsActionRow(
            title = stringResource(R.string.sound_output),
            subtitle = stringResource(R.string.sound_output_sub),
            value = soundOutputLabel(settings.soundOutput),
            enabled = enabled,
            onClick = { onOpenDialog(PlaybackDialog.SOUND_OUTPUT) }
        )
        SettingsToggleRow(
            title = stringResource(R.string.audio_skip_silence),
            subtitle = stringResource(R.string.audio_skip_silence_sub),
            checked = settings.skipSilence,
            onToggle = { onUpdate { setSkipSilence(!settings.skipSilence) } },
            enabled = enabled
        )
    }

    SettingsToggleRow(
        title = stringResource(R.string.audio_remember_delay_per_device),
        subtitle = stringResource(R.string.audio_remember_delay_per_device_sub),
        checked = settings.rememberAudioDelayPerDevice,
        onToggle = { onUpdate { setRememberAudioDelayPerDevice(!settings.rememberAudioDelayPerDevice) } },
        enabled = enabled
    )

    if (!enabled) return

    VideoEqualizerRow()

    if (!isExoEngine) return

    SettingsSectionLabel(text = stringResource(R.string.audio_advanced_section))
    SettingsNote(text = stringResource(R.string.audio_advanced_warning), tone = SettingsNoteTone.Warning)

    SettingsActionRow(
        title = stringResource(R.string.audio_decoder_priority),
        subtitle = null,
        value = decoderPriorityLabel(settings.decoderPriority),
        enabled = enabled,
        onClick = { onOpenDialog(PlaybackDialog.DECODER_PRIORITY) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.audio_enable_downmix_title),
        subtitle = stringResource(R.string.audio_enable_downmix_subtitle),
        checked = settings.effectiveDownmixEnabled,
        onToggle = { onUpdate { setDownmixEnabled(!settings.effectiveDownmixEnabled) } },
        enabled = enabled && settings.isPreferAppDecoder
    )
    if (settings.effectiveDownmixEnabled) {
        SettingsActionRow(
            title = stringResource(R.string.audio_number_of_channels),
            subtitle = null,
            value = settings.audioOutputChannels.displayLabel,
            enabled = enabled,
            onClick = { onOpenDialog(PlaybackDialog.AUDIO_OUTPUT_CHANNELS) }
        )
        SettingsToggleRow(
            title = stringResource(R.string.audio_maintain_original_audio_on_downmix_title),
            subtitle = stringResource(R.string.audio_maintain_original_audio_on_downmix_subtitle),
            checked = settings.maintainOriginalAudioOnDownmix,
            onToggle = { onUpdate { setMaintainOriginalAudioOnDownmix(!settings.maintainOriginalAudioOnDownmix) } },
            enabled = enabled
        )
        SettingsActionRow(
            title = stringResource(R.string.audio_downmix_lfe_level),
            subtitle = stringResource(R.string.audio_downmix_lfe_level_sub),
            value = downmixLfeLevelLabel(settings.downmixLfeLevel),
            enabled = enabled && !settings.audioOutputChannels.hasLfe,
            onClick = { onOpenDialog(PlaybackDialog.DOWNMIX_LFE_LEVEL) }
        )
    }
    SettingsToggleRow(
        title = stringResource(R.string.audio_tunneled),
        subtitle = stringResource(R.string.audio_tunneled_sub),
        checked = settings.effectiveTunnelingEnabled,
        onToggle = { onUpdate { setTunnelingEnabled(!settings.effectiveTunnelingEnabled) } },
        enabled = enabled && settings.isTunnelingCompatible
    )
    SettingsToggleRow(
        title = stringResource(R.string.sound_output_system),
        subtitle = stringResource(R.string.sound_output_system_sub),
        checked = settings.useSystemPassthrough,
        onToggle = { onUpdate { setUseSystemPassthrough(!settings.useSystemPassthrough) } },
        enabled = enabled && settings.soundOutput == SoundOutput.AUTO
    )
}

/** Movies and shows only. The same page opens from the player's audio menu, where changes can be heard. */
@Composable
private fun VideoEqualizerRow() {
    val context = LocalContext.current
    LaunchedEffect(context) { VideoEqualizerSettings.init(context) }
    val equalizer by VideoEqualizerSettings.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(
        title = uiText("Movies and shows equalizer"),
        subtitle = uiText("Set it for your TV, soundbar or speakers, or tune it by ear. While it's on, the app decodes the sound itself, so Dolby and DTS don't go to a receiver untouched."),
        value = equalizer.summary,
        onClick = { open = true }
    )
    if (open) VideoEqualizerDialog(onDismiss = { open = false })
}

@Composable
internal fun audioLanguageLabel(code: String): String = when (code) {
    AudioLanguageOption.DEFAULT -> stringResource(R.string.audio_lang_default)
    AudioLanguageOption.DEVICE -> stringResource(R.string.audio_lang_device)
    AudioLanguageOption.ORIGINAL -> stringResource(R.string.audio_lang_original)
    else -> AVAILABLE_SUBTITLE_LANGUAGES.find { it.code == code }?.displayName ?: code
}

@Composable
private fun secondaryAudioLanguageLabel(code: String?): String = when {
    code == null -> stringResource(R.string.sub_not_set)
    code.equals(AudioLanguageOption.ORIGINAL, ignoreCase = true) -> stringResource(R.string.audio_lang_original)
    else -> AVAILABLE_SUBTITLE_LANGUAGES.find { it.code == code }?.displayName ?: code
}

@Composable
internal fun decoderPriorityLabel(priority: Int): String = when (priority) {
    0 -> stringResource(R.string.audio_decoder_device_only)
    2 -> stringResource(R.string.audio_decoder_prefer_app)
    else -> stringResource(R.string.audio_decoder_prefer_device)
}

@Composable
private fun downmixLfeLevelLabel(level: DownmixLfeLevel): String = when (level) {
    DownmixLfeLevel.OFF -> stringResource(R.string.audio_downmix_lfe_level_off)
    DownmixLfeLevel.HALF -> stringResource(R.string.audio_downmix_lfe_level_half)
    DownmixLfeLevel.FULL -> stringResource(R.string.audio_downmix_lfe_level_full)
}

@Composable
private fun nightModeLabel(mode: NightMode): String = when (mode) {
    NightMode.OFF -> stringResource(R.string.audio_night_mode_off)
    NightMode.LIGHT -> stringResource(R.string.audio_night_mode_light)
    NightMode.MEDIUM -> stringResource(R.string.audio_night_mode_medium)
    NightMode.STRONG -> stringResource(R.string.audio_night_mode_strong)
}

@Composable
internal fun AudioSettingsDialogs(
    dialog: PlaybackDialog?,
    settings: PlayerSettings,
    onUpdate: PlaybackSettingsUpdate,
    onDismiss: () -> Unit
) {
    when (dialog) {
        PlaybackDialog.AUDIO_LANGUAGE -> AudioLanguageSelectionDialog(
            selectedLanguage = settings.preferredAudioLanguage,
            onLanguageSelected = { language ->
                onUpdate { setPreferredAudioLanguage(language) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.SECONDARY_AUDIO_LANGUAGE -> LanguageSelectionDialog(
            title = stringResource(R.string.sub_secondary_lang),
            selectedLanguage = settings.secondaryPreferredAudioLanguage,
            showNoneOption = true,
            extraOptions = listOf(
                AudioLanguageOption.ORIGINAL to stringResource(R.string.audio_lang_original)
            ),
            onLanguageSelected = { language ->
                onUpdate { setSecondaryPreferredAudioLanguage(language) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.AUDIO_OUTPUT_CHANNELS -> AudioOutputChannelsDialog(
            selectedChannels = settings.audioOutputChannels,
            onChannelsSelected = { channels ->
                onUpdate { setAudioOutputChannels(channels) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.DOWNMIX_LFE_LEVEL -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.audio_downmix_lfe_level),
            subtitle = stringResource(R.string.audio_downmix_lfe_level_desc),
            options = DownmixLfeLevel.entries.map { SettingsPickerOption(it, downmixLfeLevelLabel(it)) },
            selectedValue = settings.downmixLfeLevel,
            onOptionSelected = { level ->
                onUpdate { setDownmixLfeLevel(level) }
                onDismiss()
            },
            onDismiss = onDismiss,
            width = 420.dp,
            maxHeight = 320.dp
        )
        PlaybackDialog.SOUND_OUTPUT -> SoundOutputDialog(
            selected = settings.soundOutput,
            onSelected = { output ->
                onUpdate { setSoundOutput(output) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.EVEN_VOLUME -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.volume_even),
            subtitle = stringResource(R.string.volume_even_help),
            options = EvenVolume.entries.map { SettingsPickerOption(it, evenVolumeLabel(it)) },
            selectedValue = settings.evenVolume,
            onOptionSelected = { mode ->
                onUpdate { setEvenVolume(mode) }
                onDismiss()
            },
            onDismiss = onDismiss,
            width = 420.dp,
            maxHeight = 320.dp
        )
        PlaybackDialog.VOLUME_BOOST -> SettingsSingleChoiceDialog(
            title = stringResource(R.string.audio_mix_label),
            subtitle = stringResource(R.string.volume_boost_help),
            options = (0..10).map { SettingsPickerOption(it, volumeBoostLabel(it)) },
            selectedValue = if (settings.persistAudioAmplification) settings.audioAmplificationDb else 0,
            onOptionSelected = { db ->
                // Chosen here it is meant for every video, so it has to be kept.
                onUpdate { if (db > 0) setPersistAudioAmplification(true, db) else setAudioAmplificationDb(0) }
                onDismiss()
            },
            onDismiss = onDismiss,
            width = 420.dp,
            maxHeight = 420.dp
        )
        PlaybackDialog.NIGHT_MODE -> NightModeDialog(
            selectedMode = settings.nightMode,
            onModeSelected = { mode ->
                onUpdate { setNightMode(mode) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.DECODER_PRIORITY -> DecoderPriorityDialog(
            selectedPriority = settings.decoderPriority,
            onPrioritySelected = { priority ->
                onUpdate { setDecoderPriority(priority) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        else -> Unit
    }
}

@Composable
private fun AudioOutputChannelsDialog(
    selectedChannels: AudioOutputChannels,
    onChannelsSelected: (AudioOutputChannels) -> Unit,
    onDismiss: () -> Unit
) {
    SettingsSingleChoiceDialog(
        title = stringResource(R.string.audio_number_of_channels),
        subtitle = stringResource(R.string.audio_number_of_channels_desc),
        options = AudioOutputChannels.entries.map { SettingsPickerOption(it, it.displayLabel) },
        selectedValue = selectedChannels,
        onOptionSelected = onChannelsSelected,
        onDismiss = onDismiss,
        width = 420.dp,
        maxHeight = 420.dp
    )
}

@Composable
internal fun soundOutputLabel(output: SoundOutput): String = stringResource(
    when (output) {
        SoundOutput.AUTO -> R.string.sound_output_auto
        SoundOutput.DOLBY_51 -> R.string.sound_output_dolby
        SoundOutput.STEREO -> R.string.sound_output_stereo
    }
)

/** Also opened from the player's audio menu. */
@Composable
internal fun SoundOutputDialog(
    selected: SoundOutput,
    onSelected: (SoundOutput) -> Unit,
    onDismiss: () -> Unit
) {
    SettingsSingleChoiceDialog(
        title = stringResource(R.string.sound_output),
        options = SoundOutput.entries.map { output ->
            SettingsPickerOption(
                output,
                soundOutputLabel(output),
                stringResource(
                    when (output) {
                        SoundOutput.AUTO -> R.string.sound_output_auto_desc
                        SoundOutput.DOLBY_51 -> R.string.sound_output_dolby_desc
                        SoundOutput.STEREO -> R.string.sound_output_stereo_desc
                    }
                )
            )
        },
        selectedValue = selected,
        onOptionSelected = onSelected,
        onDismiss = onDismiss,
        width = 460.dp,
        maxHeight = 360.dp
    )
}

@Composable
private fun NightModeDialog(
    selectedMode: NightMode,
    onModeSelected: (NightMode) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        SettingsPickerOption(NightMode.OFF, stringResource(R.string.audio_night_mode_off)),
        SettingsPickerOption(
            NightMode.LIGHT,
            stringResource(R.string.audio_night_mode_light),
            stringResource(R.string.audio_night_mode_light_desc)
        ),
        SettingsPickerOption(
            NightMode.MEDIUM,
            stringResource(R.string.audio_night_mode_medium),
            stringResource(R.string.audio_night_mode_medium_desc)
        ),
        SettingsPickerOption(
            NightMode.STRONG,
            stringResource(R.string.audio_night_mode_strong),
            stringResource(R.string.audio_night_mode_strong_desc)
        )
    )

    SettingsSingleChoiceDialog(
        title = stringResource(R.string.audio_night_mode),
        subtitle = stringResource(R.string.audio_night_mode_desc),
        options = options,
        selectedValue = selectedMode,
        onOptionSelected = onModeSelected,
        onDismiss = onDismiss,
        width = 420.dp,
        maxHeight = 320.dp
    )
}

@Composable
private fun AudioLanguageSelectionDialog(
    selectedLanguage: String,
    onLanguageSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val specialOptions = listOf(
        AudioLanguageOption.DEFAULT to stringResource(R.string.audio_lang_default),
        AudioLanguageOption.DEVICE to stringResource(R.string.audio_lang_device),
        AudioLanguageOption.ORIGINAL to stringResource(R.string.audio_lang_original)
    )
    val originalHint = stringResource(R.string.audio_lang_original_hint)
    val allOptions = specialOptions.map { (code, name) ->
        SettingsPickerOption(
            value = code,
            title = name,
            description = if (code == AudioLanguageOption.ORIGINAL) originalHint else null
        )
    } + AVAILABLE_SUBTITLE_LANGUAGES.sortedBy { it.displayName.lowercase() }.map {
        SettingsPickerOption(
            value = it.code,
            title = it.displayName,
            trailing = it.code.uppercase()
        )
    }

    SettingsSingleChoiceDialog(
        title = stringResource(R.string.audio_preferred_lang),
        options = allOptions,
        selectedValue = selectedLanguage,
        onOptionSelected = onLanguageSelected,
        onDismiss = onDismiss,
        width = 400.dp,
        maxHeight = 320.dp
    )
}

@Composable
internal fun DecoderPriorityDialog(
    selectedPriority: Int,
    onPrioritySelected: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        SettingsPickerOption(0, stringResource(R.string.audio_decoder_device_only), stringResource(R.string.audio_decoder_device_only_desc)),
        SettingsPickerOption(1, stringResource(R.string.audio_decoder_prefer_device), stringResource(R.string.audio_decoder_prefer_device_desc)),
        SettingsPickerOption(2, stringResource(R.string.audio_decoder_prefer_app), stringResource(R.string.audio_decoder_prefer_app_desc))
    )

    SettingsSingleChoiceDialog(
        title = stringResource(R.string.audio_decoder_priority),
        subtitle = stringResource(R.string.audio_decoder_controls),
        options = options,
        selectedValue = selectedPriority,
        onOptionSelected = onPrioritySelected,
        onDismiss = onDismiss,
        width = 420.dp,
        maxHeight = 320.dp
    )
}
