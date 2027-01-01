@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.components.LocalAppleTvBorderEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassButtonsEnabled
import com.nuvio.tv.ui.components.LocalLiquidGlassModeEnabled
import com.nuvio.tv.ui.components.appleLiquidGlassSurface
import com.nuvio.tv.ui.components.appleTvFocusBorderOverlay
import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.key
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.border
import com.nuvio.tv.ui.components.GlassFill
import com.nuvio.tv.ui.components.GlassRimColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.data.local.EvenVolume
import com.nuvio.tv.data.local.NightMode
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.util.dpadRepeatThrottle
import com.nuvio.tv.ui.util.languageCodeToName
import com.nuvio.tv.ui.util.uiText
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
internal fun AudioSelectionOverlay(
    visible: Boolean,
    tracks: List<TrackInfo>,
    selectedIndex: Int,
    audioDelayMs: Int,
    isAudioDelayAvailable: Boolean = true,
    audioAmplificationDb: Int,
    isAmplificationAvailable: Boolean,
    centerMixLevelDb: Int,
    isCenterMixAvailable: Boolean,
    nightMode: NightMode,
    isNightModeAvailable: Boolean,
    persistAmplification: Boolean,
    isTunnelingEnabled: Boolean = false,
    onTrackSelected: (Int) -> Unit,
    onAudioDelayChange: (Int) -> Unit,
    onAmplificationChange: (Int) -> Unit,
    onCenterMixLevelChange: (Int) -> Unit,
    onNightModeChange: (NightMode) -> Unit,
    onPersistAmplificationChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Classic: the whole screen, with the tracks on the left and the other audio settings on the right. */
    fullScreen: Boolean = false,
    showEqualizer: Boolean = false,
    /** Null when the playing engine has no such choice. */
    soundOutput: com.nuvio.tv.data.local.SoundOutput? = null,
    onSoundOutputChange: (com.nuvio.tv.data.local.SoundOutput) -> Unit = {},
    externalAudioSourceName: String? = null,
    audioLengthWarning: String? = null,
    externalAudioNotice: String? = null,
    onChooseExternalAudioSource: (() -> Unit)? = null,
    /** The list of other sources, in place of the menu, while one is being chosen. */
    sources: AudioSourcePage? = null,
    autoSync: AudioAutoSync = AudioAutoSync.IDLE,
    onAutoSync: () -> Unit = {},
    evenVolume: EvenVolume = EvenVolume.OFF,
    onEvenVolumeChange: (EvenVolume) -> Unit = {}
) {
    var soundOutputOpen by remember { mutableStateOf(false) }
    if (visible && soundOutputOpen && soundOutput != null) {
        com.nuvio.tv.ui.screens.settings.SoundOutputDialog(
            selected = soundOutput,
            onSelected = {
                soundOutputOpen = false
                if (it != soundOutput) onSoundOutputChange(it)
            },
            onDismiss = { soundOutputOpen = false }
        )
    }
    val soundOutputLabel = soundOutput?.let { com.nuvio.tv.ui.screens.settings.soundOutputLabel(it) }
    var equalizerOpen by remember { mutableStateOf(false) }
    if (visible && equalizerOpen) {
        com.nuvio.tv.music.VideoEqualizerDialog(onDismiss = { equalizerOpen = false })
    }
    val onOpenEqualizer: (() -> Unit)? = if (showEqualizer) ({ equalizerOpen = true }) else null
    val tracksFocusRequester = remember { FocusRequester() }
    val pickFocusRequester = remember { FocusRequester() }
    val heardElsewhere = tracks.firstOrNull { it.index == selectedIndex }?.isExternalAudio == true
    val onSyncAutomatically: (() -> Unit)? = onAutoSync.takeIf { heardElsewhere }
    // Back from the list without a choice lands on the row that opened it.
    var leftListWith by remember { mutableStateOf<Int?>(null) }
    val delayMinusFocusRequester = remember { FocusRequester() }
    val delayPlusFocusRequester = remember { FocusRequester() }
    val ampMinusFocusRequester = remember { FocusRequester() }
    val ampPlusFocusRequester = remember { FocusRequester() }
    val centerMinusFocusRequester = remember { FocusRequester() }
    val centerPlusFocusRequester = remember { FocusRequester() }
    val nightModeFocusRequester = remember { FocusRequester() }
    val persistFocusRequester = remember { FocusRequester() }
    val currentDelayMs = audioDelayMs.coerceIn(AUDIO_DELAY_MIN_MS, AUDIO_DELAY_MAX_MS)
    val canDecreaseDelay = isAudioDelayAvailable && currentDelayMs > AUDIO_DELAY_MIN_MS
    val canIncreaseDelay = isAudioDelayAvailable && currentDelayMs < AUDIO_DELAY_MAX_MS
    val currentDb = audioAmplificationDb.coerceIn(AUDIO_AMPLIFICATION_MIN_DB, AUDIO_AMPLIFICATION_MAX_DB)
    val canDecreaseAmp = isAmplificationAvailable && currentDb > AUDIO_AMPLIFICATION_MIN_DB
    val canIncreaseAmp = isAmplificationAvailable && currentDb < AUDIO_AMPLIFICATION_MAX_DB
    val currentCenterMixDb = centerMixLevelDb.coerceIn(CENTER_MIX_LEVEL_MIN_DB, CENTER_MIX_LEVEL_MAX_DB)
    val canDecreaseCenterMix = isCenterMixAvailable && currentCenterMixDb > CENTER_MIX_LEVEL_MIN_DB
    val canIncreaseCenterMix = isCenterMixAvailable && currentCenterMixDb < CENTER_MIX_LEVEL_MAX_DB
    val firstControlFocusRequester = when {
        canDecreaseDelay -> delayMinusFocusRequester
        canIncreaseDelay -> delayPlusFocusRequester
        canDecreaseAmp -> ampMinusFocusRequester
        canIncreaseAmp -> ampPlusFocusRequester
        canDecreaseCenterMix -> centerMinusFocusRequester
        canIncreaseCenterMix -> centerPlusFocusRequester
        isNightModeAvailable -> nightModeFocusRequester
        isAmplificationAvailable -> persistFocusRequester
        else -> null
    }

    var lastFocusedAudioIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingControlFocusTarget by rememberSaveable {
        mutableStateOf<AudioControlFocusTarget?>(null)
    }

    LaunchedEffect(visible, sources != null, tracks, selectedIndex) {
        if (!visible) {
            leftListWith = null
            return@LaunchedEffect
        }
        if (sources != null) {
            leftListWith = selectedIndex
            return@LaunchedEffect
        }
        val backWithoutChoice = leftListWith == selectedIndex && onChooseExternalAudioSource != null
        leftListWith = null
        if (backWithoutChoice) {
            delay(120)
            runCatching { pickFocusRequester.requestFocus() }
        } else if (tracks.isNotEmpty()) {
            delay(120)
            runCatching { tracksFocusRequester.requestFocus() }
        } else {
            delay(120)
            firstControlFocusRequester?.let { requester ->
                runCatching { requester.requestFocus() }
            }
        }
    }

    LaunchedEffect(visible, pendingControlFocusTarget, audioAmplificationDb, isAmplificationAvailable) {
        if (!visible) return@LaunchedEffect
        val target = pendingControlFocusTarget ?: return@LaunchedEffect
        val targetCanFocus = when (target) {
            AudioControlFocusTarget.DelayMinus -> canDecreaseDelay
            AudioControlFocusTarget.DelayPlus -> canIncreaseDelay
            AudioControlFocusTarget.AmpMinus -> canDecreaseAmp
            AudioControlFocusTarget.AmpPlus -> canIncreaseAmp
            AudioControlFocusTarget.CenterMinus -> canDecreaseCenterMix
            AudioControlFocusTarget.CenterPlus -> canIncreaseCenterMix
            AudioControlFocusTarget.Persist -> isAmplificationAvailable
        }
        if (!targetCanFocus) return@LaunchedEffect
        val controlFocusRequester = when (target) {
            AudioControlFocusTarget.DelayMinus -> delayMinusFocusRequester
            AudioControlFocusTarget.DelayPlus -> delayPlusFocusRequester
            AudioControlFocusTarget.AmpMinus -> ampMinusFocusRequester
            AudioControlFocusTarget.AmpPlus -> ampPlusFocusRequester
            AudioControlFocusTarget.CenterMinus -> centerMinusFocusRequester
            AudioControlFocusTarget.CenterPlus -> centerPlusFocusRequester
            AudioControlFocusTarget.Persist -> persistFocusRequester
        }
        delay(80)
        controlFocusRequester.requestFocusAfterFrames(frames = 2)
        delay(200)
        runCatching { controlFocusRequester.requestFocus() }
        pendingControlFocusTarget = null
    }

    PlayerOverlayScaffold(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
        captureKeys = false,
        // Side drawer, like the subtitle menu: a translucent panel on the right, video visible on the left.
        drawerEnd = true,
        overlayTint = Color.Black.copy(alpha = 0.08f),
        contentPadding = if (fullScreen) PaddingValues(0.dp) else PaddingValues(start = 160.dp, end = 8.dp, top = 24.dp, bottom = 24.dp)
    ) {
        if (fullScreen) {
            // Classic full-screen audio: the tracks on the left, the other audio settings on the right.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    // About 20% opaque, so the video shows through behind the audio panel.
                    .background(Color(0x33101014))
                    .padding(NuvioTheme.spacing.md),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Column(modifier = Modifier.weight(0.4f).fillMaxHeight()) {
                    Text(
                        text = stringResource(if (sources != null) R.string.audio_external_source_choose else R.string.audio_dialog_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        modifier = Modifier.padding(bottom = NuvioTheme.spacing.sm)
                    )
                    if (sources != null) {
                        AudioSourcePageContent(sources, externalAudioNotice, Modifier.weight(1f))
                    } else Box(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                        AudioTracksContent(
                            tracks = tracks,
                            selectedIndex = selectedIndex,
                            initialFocusRequester = tracksFocusRequester,
                            rightFocusRequester = when {
                                canDecreaseDelay -> delayMinusFocusRequester
                                canIncreaseDelay -> delayPlusFocusRequester
                                canDecreaseAmp -> ampMinusFocusRequester
                                canIncreaseAmp -> ampPlusFocusRequester
                                canDecreaseCenterMix -> centerMinusFocusRequester
                                canIncreaseCenterMix -> centerPlusFocusRequester
                                else -> persistFocusRequester
                            },
                            onTrackFocused = { lastFocusedAudioIndex = it },
                            onTrackSelected = onTrackSelected,
                            externalAudioSourceName = externalAudioSourceName,
                            onChooseExternalAudioSource = onChooseExternalAudioSource,
                            pickFocusRequester = pickFocusRequester,
                            lengthWarning = audioLengthWarning
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(0.6f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                ) {
                    AudioControlsContent(
                        audioDelayMs = audioDelayMs,
                        isAudioDelayAvailable = isAudioDelayAvailable,
                        isTunnelingEnabled = isTunnelingEnabled,
                        externalAudioNotice = externalAudioNotice.takeIf { sources == null },
                        autoSync = autoSync,
                        onAutoSync = onSyncAutomatically,
                        audioAmplificationDb = audioAmplificationDb,
                        isAmplificationAvailable = isAmplificationAvailable,
                        centerMixLevelDb = centerMixLevelDb,
                        isCenterMixAvailable = isCenterMixAvailable,
                        nightMode = nightMode,
                        isNightModeAvailable = isNightModeAvailable,
                        persistAmplification = persistAmplification,
                        delayMinusFocusRequester = delayMinusFocusRequester,
                        delayPlusFocusRequester = delayPlusFocusRequester,
                        ampMinusFocusRequester = ampMinusFocusRequester,
                        ampPlusFocusRequester = ampPlusFocusRequester,
                        centerMinusFocusRequester = centerMinusFocusRequester,
                        centerPlusFocusRequester = centerPlusFocusRequester,
                        nightModeFocusRequester = nightModeFocusRequester,
                        persistFocusRequester = persistFocusRequester,
                        leftFocusRequester = tracksFocusRequester,
                        onAudioDelayChange = onAudioDelayChange,
                        onAmplificationChange = { nextDb, focusTarget ->
                            pendingControlFocusTarget = focusTarget
                            onAmplificationChange(nextDb)
                        },
                        onCenterMixLevelChange = onCenterMixLevelChange,
                        onNightModeChange = onNightModeChange,
                        evenVolume = evenVolume,
                        onEvenVolumeChange = onEvenVolumeChange,
                        onPersistAmplificationChange = onPersistAmplificationChange,
                        onOpenEqualizer = onOpenEqualizer,
                        soundOutputLabel = soundOutputLabel,
                        onOpenSoundOutput = { soundOutputOpen = true }
                    )
                }
            }
        } else {
        // A narrow, shorter liquid-glass card, the same look as the subtitle menu.
        Column(
            modifier = Modifier
                .width(360.dp)
                .align(Alignment.CenterEnd)
                .background(GlassFill, RoundedCornerShape(22.dp))
                .border(NuvioTheme.spacing.hairline, GlassRimColor, RoundedCornerShape(22.dp))
                .padding(NuvioTheme.spacing.md),
            verticalArrangement = Arrangement.Top
        ) {
            Text(
                text = stringResource(if (sources != null) R.string.audio_external_source_choose else R.string.audio_dialog_title),
                style = if (sources != null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                color = Color.White,
                modifier = Modifier.padding(bottom = NuvioTheme.spacing.sm)
            )

            // One scrolling card: the tracks first, then the audio controls (sync and the rest) below.
            if (sources != null) AudioSourcePageContent(sources, externalAudioNotice, Modifier.heightIn(max = 420.dp)) else Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    AudioTracksContent(
                        tracks = tracks,
                        selectedIndex = selectedIndex,
                        initialFocusRequester = tracksFocusRequester,
                        rightFocusRequester = firstControlFocusRequester,
                        onTrackFocused = { lastFocusedAudioIndex = it },
                        onTrackSelected = onTrackSelected,
                        externalAudioSourceName = externalAudioSourceName,
                        onChooseExternalAudioSource = onChooseExternalAudioSource,
                        pickFocusRequester = pickFocusRequester,
                        lengthWarning = audioLengthWarning
                    )
                }
                Column(modifier = Modifier.fillMaxWidth().padding(top = NuvioTheme.spacing.sm)) {
                    AudioControlsContent(
                        audioDelayMs = audioDelayMs,
                        isAudioDelayAvailable = isAudioDelayAvailable,
                        externalAudioNotice = externalAudioNotice.takeIf { sources == null },
                        autoSync = autoSync,
                        onAutoSync = onSyncAutomatically,
                        audioAmplificationDb = audioAmplificationDb,
                        isAmplificationAvailable = isAmplificationAvailable,
                        centerMixLevelDb = centerMixLevelDb,
                        isCenterMixAvailable = isCenterMixAvailable,
                        nightMode = nightMode,
                        isNightModeAvailable = isNightModeAvailable,
                        persistAmplification = persistAmplification,
                        isTunnelingEnabled = isTunnelingEnabled,
                        delayMinusFocusRequester = delayMinusFocusRequester,
                        delayPlusFocusRequester = delayPlusFocusRequester,
                        ampMinusFocusRequester = ampMinusFocusRequester,
                        ampPlusFocusRequester = ampPlusFocusRequester,
                        centerMinusFocusRequester = centerMinusFocusRequester,
                        centerPlusFocusRequester = centerPlusFocusRequester,
                        nightModeFocusRequester = nightModeFocusRequester,
                        persistFocusRequester = persistFocusRequester,
                        leftFocusRequester = tracksFocusRequester,
                        onAudioDelayChange = onAudioDelayChange,
                        onAmplificationChange = { nextDb, focusTarget ->
                            pendingControlFocusTarget = focusTarget
                            onAmplificationChange(nextDb)
                        },
                        onCenterMixLevelChange = onCenterMixLevelChange,
                        onNightModeChange = onNightModeChange,
                        evenVolume = evenVolume,
                        onEvenVolumeChange = onEvenVolumeChange,
                        onPersistAmplificationChange = onPersistAmplificationChange,
                        onOpenEqualizer = onOpenEqualizer,
                        soundOutputLabel = soundOutputLabel,
                        onOpenSoundOutput = { soundOutputOpen = true }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun AudioTracksContent(
    tracks: List<TrackInfo>,
    selectedIndex: Int,
    initialFocusRequester: FocusRequester,
    rightFocusRequester: FocusRequester?,
    onTrackFocused: (Int) -> Unit,
    onTrackSelected: (Int) -> Unit,
    externalAudioSourceName: String? = null,
    onChooseExternalAudioSource: (() -> Unit)? = null,
    pickFocusRequester: FocusRequester = remember { FocusRequester() },
    lengthWarning: String? = null
) {
    val own = tracks.filterNot { it.isExternalAudio }
    val other = tracks.filter { it.isExternalAudio }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = NuvioTheme.spacing.sm)
            // A held key repeats faster than a slow box moves focus here over playback, which
            // starves frames: the list freezes, then jumps on release.
            .dpadRepeatThrottle()
    ) {
        @Composable
        fun rows(list: List<TrackInfo>) = list.forEach { track ->
            key(track.index) {
                AudioTrackCard(
                    track = track,
                    isSelected = track.index == selectedIndex,
                    onFocused = { onTrackFocused(track.index) },
                    onClick = { onTrackSelected(track.index) },
                    rightFocusRequester = rightFocusRequester,
                    focusRequester = if (track.index == selectedIndex || (selectedIndex < 0 && track == tracks.firstOrNull())) {
                        initialFocusRequester
                    } else {
                        null
                    }
                )
            }
        }
        if (tracks.isEmpty()) {
            Text(
                text = stringResource(R.string.audio_lang_default),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.padding(vertical = NuvioTheme.spacing.sm)
            )
        }
        if (other.isNotEmpty()) AudioMenuHeading(stringResource(R.string.audio_in_this_video))
        rows(own)
        if (other.isNotEmpty()) {
            AudioMenuHeading(
                stringResource(
                    R.string.audio_from_other_source,
                    externalAudioSourceName ?: stringResource(R.string.audio_external_source_addon)
                )
            )
            rows(other)
        }
        if (lengthWarning != null) AudioNote(lengthWarning)
        if (onChooseExternalAudioSource != null) {
            AudioActionCard(
                text = stringResource(if (other.isEmpty()) R.string.audio_external_source_choose else R.string.audio_external_source_other),
                detail = if (other.isEmpty()) stringResource(R.string.audio_external_source_choose_help) else null,
                arrow = true,
                onClick = onChooseExternalAudioSource,
                rightFocusRequester = rightFocusRequester,
                focusRequester = pickFocusRequester
            )
        }
    }
}

@Composable
private fun AudioMenuHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = Color.White.copy(alpha = 0.72f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = NuvioTheme.spacing.md, top = NuvioTheme.spacing.sm)
    )
}

@Composable
private fun AudioNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = Color(0xFFFFE7A3),
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0x22FFC400), RoundedCornerShape(NuvioTheme.radii.md))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    )
}

private const val AUDIO_STATUS_ROW = "status"
private const val AUDIO_EVERY_ROW = "every"

/** What the list of other sources shows. */
internal class AudioSourcePage(
    val choices: AudioSourceChoices,
    val loading: Boolean,
    val pickingKey: String?,
    val failedKey: String?,
    /** The source, and the languages it was picked for. */
    val onPick: (AudioSourceChoice, List<String>) -> Unit,
    val onReload: () -> Unit,
    /** The list opens on the first of these that a source has. */
    val wantedLanguages: List<String> = emptyList()
)

/** Other sources to take the sound from, by language and kind of sound. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun AudioSourcePageContent(page: AudioSourcePage, notice: String?, modifier: Modifier = Modifier) {
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    val languages = page.choices.languages
    // Until a language is picked, or the remote has moved into the list, it follows the viewer's own.
    var settledLanguage by rememberSaveable { mutableStateOf(false) }
    val chosen = if (settledLanguage) language?.takeIf { it in languages } else page.wantedLanguages.firstOrNull { it in languages }
    var filters by remember { mutableStateOf(emptySet<AudioSourceFilter>()) }
    var everything by remember { mutableStateOf(false) }
    val offeredFilters = page.choices.filters
    val scope = rememberCoroutineScope()
    val languageRow = androidx.compose.foundation.lazy.rememberLazyListState()
    val chosenFocusRequester = remember { FocusRequester() }
    val filterFocusRequester = remember { FocusRequester() }
    // The remote always has a place on this page: the row it was on, or the first one when that row has gone.
    val rowFocusRequester = remember { FocusRequester() }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var lastRow by remember { mutableStateOf<String?>(null) }
    var inside by remember { mutableStateOf(false) }
    val matching = remember(page.choices, chosen, filters) { page.choices.matching(chosen, filters) }
    val shown = remember(matching, everything, lastRow, page.pickingKey, page.failedKey) {
        if (everything) matching else AudioSourceChoices.fewOfEach(matching, setOf(lastRow, page.pickingKey, page.failedKey))
    }
    val rows = shown.map { it.key }
    val home = lastRow?.takeIf { it in rows } ?: rows.firstOrNull() ?: AUDIO_STATUS_ROW
    LaunchedEffect(inside, home, page.pickingKey, page.failedKey) {
        if (inside) return@LaunchedEffect
        delay(120)
        val at = rows.indexOf(home)
        if (at >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.key == home }) listState.scrollToItem(at)
        repeat(5) {
            if (inside) return@LaunchedEffect
            runCatching { rowFocusRequester.requestFocus() }
            delay(60)
        }
    }
    // Looking starts a moment after the page opens, and its first answers take a moment to be listed.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(page.loading, page.choices) {
        settled = false
        if (page.loading) return@LaunchedEffect
        delay(1_000)
        settled = true
    }
    Column(modifier.fillMaxWidth().onFocusChanged { inside = it.hasFocus }) {
        if (notice != null) AudioNote(notice)
        if (languages.size > 1) {
            LazyRow(
                state = languageRow,
                // Up from the list goes to the language that is on, not to whichever is nearest.
                modifier = Modifier.focusProperties {
                    onEnter = {
                        if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Up) runCatching { chosenFocusRequester.requestFocus() }
                    }
                }.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 6.dp, horizontal = 2.dp)
            ) {
                items(listOf<String?>(null) + languages) { name ->
                    AudioLanguagePill(
                        text = name ?: stringResource(R.string.audio_external_source_all),
                        selected = name == chosen,
                        modifier = if (name == chosen) Modifier.focusRequester(chosenFocusRequester) else Modifier,
                        onClick = {
                            settledLanguage = true
                            language = name
                            // Kept in place, the list would hide what is new above its old first row.
                            lastRow = null
                            listState.requestScrollToItem(0)
                        }
                    )
                }
            }
        }
        if (offeredFilters.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(start = 2.dp, end = 2.dp, bottom = 6.dp)
            ) {
                items(offeredFilters, key = { it.name }) { filter ->
                    AudioLanguagePill(
                        text = when (filter) {
                            AudioSourceFilter.SAME_VERSION -> stringResource(R.string.audio_external_source_same_version)
                            AudioSourceFilter.ATMOS -> "Atmos"
                            AudioSourceFilter.SURROUND -> stringResource(R.string.audio_external_source_surround)
                            AudioSourceFilter.STEREO -> stringResource(R.string.audio_external_source_stereo)
                            AudioSourceFilter.LOSSLESS -> stringResource(R.string.audio_external_source_lossless)
                        },
                        selected = filter in filters,
                        checked = filter in filters,
                        modifier = if (filter == offeredFilters.first()) Modifier.focusRequester(filterFocusRequester) else Modifier,
                        onClick = {
                            filters = filter.pressed(filters)
                            lastRow = null
                            listState.requestScrollToItem(0)
                        }
                    )
                }
            }
        }
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs),
            modifier = Modifier.fillMaxWidth().dpadRepeatThrottle().onPreviewKeyEvent { event ->
                // Left goes back to the top, to the buttons there: the list can be long.
                if (event.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 && shown.isNotEmpty()) scope.launch {
                    if (languages.size > 1) {
                        languageRow.scrollToItem(if (chosen == null) 0 else languages.indexOf(chosen) + 1)
                        withFrameNanos { }
                        runCatching { chosenFocusRequester.requestFocus() }
                    } else if (offeredFilters.isNotEmpty()) {
                        runCatching { filterFocusRequester.requestFocus() }
                    }
                    lastRow = null
                    listState.scrollToItem(0)
                    if (languages.size <= 1 && offeredFilters.isEmpty()) {
                        withFrameNanos { }
                        runCatching { rowFocusRequester.requestFocus() }
                    }
                }
                true
            }
        ) {
            items(shown, key = { it.key }) { choice ->
                val picking = page.pickingKey == choice.key
                AudioActionCard(
                    text = choice.languages.joinToString(", ").ifEmpty { stringResource(R.string.audio_external_source_no_language) },
                    detail = when {
                        picking -> stringResource(R.string.audio_external_source_getting)
                        page.failedKey == choice.key -> stringResource(R.string.audio_external_source_not_opened)
                        choice.lossless -> stringResource(R.string.audio_external_source_lossless) + ", " + choice.detail
                        else -> choice.detail
                    },
                    tag = if (choice.sameVersion && !picking) stringResource(R.string.audio_external_source_same_version) else null,
                    busy = picking,
                    onClick = { if (page.pickingKey == null) page.onPick(choice, chosen?.let(::listOf) ?: choice.languages) },
                    rightFocusRequester = null,
                    focusRequester = if (choice.key == home) rowFocusRequester else null,
                    onFocused = {
                        lastRow = choice.key
                        // Another language must not take the list away from under the remote.
                        if (!settledLanguage && choice.key != rows.first()) {
                            language = chosen
                            settledLanguage = true
                        }
                    }
                )
            }
            if (matching.size > shown.size) item(key = AUDIO_EVERY_ROW) {
                AudioActionCard(
                    text = stringResource(R.string.audio_external_source_every, matching.size),
                    detail = stringResource(R.string.audio_external_source_every_help),
                    onClick = {
                        // This row goes away, so the remote moves to the one above it first.
                        scope.launch {
                            lastRow = rows.last()
                            repeat(2) { withFrameNanos { } }
                            runCatching { rowFocusRequester.requestFocus() }
                            everything = true
                        }
                    },
                    rightFocusRequester = null,
                    focusRequester = null
                )
            }
            if (matching.isEmpty() && page.choices.list.isNotEmpty()) item(key = AUDIO_STATUS_ROW) {
                AudioActionCard(
                    text = stringResource(R.string.audio_external_source_clear),
                    detail = stringResource(R.string.audio_external_source_no_match),
                    onClick = {
                        filters = emptySet()
                        language = null
                        settledLanguage = true
                        lastRow = null
                        // This row goes away too, and the first source takes its place.
                        scope.launch {
                            repeat(3) {
                                withFrameNanos { }
                                runCatching { rowFocusRequester.requestFocus() }
                            }
                        }
                    },
                    rightFocusRequester = null,
                    focusRequester = rowFocusRequester
                )
            }
            if (page.choices.list.isEmpty()) {
                item(key = AUDIO_STATUS_ROW) {
                    AudioActionCard(
                        text = stringResource(if (settled) R.string.sources_reload else R.string.audio_external_source_looking),
                        detail = if (settled) stringResource(R.string.audio_external_source_none) else null,
                        busy = !settled,
                        onClick = { if (settled) page.onReload() },
                        rightFocusRequester = null,
                        focusRequester = rowFocusRequester
                    )
                }
            }
            if (page.choices.leftOut > 0) item {
                Text(
                    text = pluralStringResource(R.plurals.audio_external_source_left_out, page.choices.leftOut, page.choices.leftOut),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.66f),
                    modifier = Modifier.padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm)
                )
            }
        }
    }
}

@Composable
private fun AudioLanguagePill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, checked: Boolean = false) {
    val shape = RoundedCornerShape(50)
    Card(
        onClick = onClick,
        colors = CardDefaults.colors(
            containerColor = Color.White.copy(alpha = if (selected) 0.2f else 0.06f),
            contentColor = Color.White,
            focusedContainerColor = NuvioTheme.colors.Secondary,
            focusedContentColor = NuvioTheme.colors.OnSecondary
        ),
        shape = CardDefaults.shape(shape),
        border = CardDefaults.border(focusedBorder = Border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = shape)),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f),
        modifier = modifier.semantics { this.selected = selected }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)) {
            if (checked) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.padding(end = 4.dp).size(14.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** A row that does something: a name, a line under it, and a mark at the end. */
@Composable
private fun AudioActionCard(
    text: String,
    onClick: () -> Unit,
    rightFocusRequester: FocusRequester?,
    focusRequester: FocusRequester?,
    detail: String? = null,
    tag: String? = null,
    arrow: Boolean = false,
    busy: Boolean = false,
    onFocused: () -> Unit = {}
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusProperties { right = rightFocusRequester ?: FocusRequester.Cancel },
        colors = CardDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.06f),
            contentColor = Color.White,
            focusedContainerColor = NuvioTheme.colors.Secondary,
            focusedContentColor = NuvioTheme.colors.OnSecondary
        ),
        shape = CardDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            ),
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            )
        ),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        val color = androidx.tv.material3.LocalContentColor.current
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm)
        ) {
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!detail.isNullOrBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = color.copy(alpha = 0.76f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (tag != null) {
                Text(
                    text = tag,
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    modifier = Modifier.background(color.copy(alpha = 0.16f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            if (busy) androidx.compose.material3.CircularProgressIndicator(color = color, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            if (arrow) Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = color)
        }
    }
}

@Composable
private fun AudioTrackCard(
    track: TrackInfo,
    isSelected: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    rightFocusRequester: FocusRequester?,
    focusRequester: FocusRequester?
) {
    val metadata = listOfNotNull(
        track.codec,
        track.channelCount?.let { "$it ch" },
        track.sampleRate?.let { "${it / 1000} kHz" }
    ).joinToString(" | ")

    val liquidGlassEnabled = LocalLiquidGlassButtonsEnabled.current
    val showBorder = LocalAppleTvBorderEnabled.current
    var isFocused by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(if (liquidGlassEnabled) 14.dp else NuvioTheme.radii.md)

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusProperties { right = rightFocusRequester ?: FocusRequester.Cancel }
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .then(
                if (liquidGlassEnabled) {
                    Modifier
                        .appleLiquidGlassSurface(
                            shape = cardShape,
                            hazeState = null,
                            blurEnabled = true,
                            tintAlpha = if (isSelected || isFocused) 0.54f else 0.34f,
                            isHighlighted = isFocused || isSelected
                        )
                        .appleTvFocusBorderOverlay(
                            enabled = showBorder && isFocused,
                            cornerRadius = 14.dp
                        )
                } else {
                    Modifier
                }
            ),
        colors = if (liquidGlassEnabled) {
            CardDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.White.copy(alpha = 0.14f)
            )
        } else {
            CardDefaults.colors(
                containerColor = if (isSelected) NuvioTheme.colors.Secondary else Color.Transparent,
                focusedContainerColor = if (isSelected) NuvioTheme.colors.Secondary else Color.Transparent
            )
        },
        shape = CardDefaults.shape(cardShape),
        border = if (liquidGlassEnabled) {
            CardDefaults.border()
        } else {
            CardDefaults.border(
                border = Border(
                    border = BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent),
                    shape = RoundedCornerShape(NuvioTheme.radii.md)
                ),
                focusedBorder = Border(
                    border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                    shape = RoundedCornerShape(NuvioTheme.radii.md)
                )
            )
        },
        scale = CardDefaults.scale(focusedScale = if (liquidGlassEnabled) 1.03f else 1f, pressedScale = 1f)
    ) {
        val primaryTextColor = if (isSelected && !liquidGlassEnabled) NuvioTheme.colors.OnSecondary else Color.White
        val secondaryTextColor = if (isSelected && !liquidGlassEnabled) {
            NuvioTheme.colors.OnSecondary.copy(alpha = 0.82f)
        } else {
            Color.White.copy(alpha = 0.72f)
        }
        val metadataTextColor = if (isSelected && !liquidGlassEnabled) {
            NuvioTheme.colors.OnSecondary.copy(alpha = 0.72f)
        } else if (liquidGlassEnabled) {
            Color.White.copy(alpha = 0.68f)
        } else {
            NuvioTheme.colors.TextTertiary
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
            ) {
                Text(
                    text = track.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = primaryTextColor
                )
                if (!track.language.isNullOrBlank() && track.language != "und") {
                    Text(
                        text = languageCodeToName(track.language),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTextColor
                    )
                }
                if (metadata.isNotBlank()) {
                    Text(
                        text = metadata,
                        style = MaterialTheme.typography.bodySmall,
                        color = metadataTextColor
                    )
                }
            }

            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = NuvioTheme.colors.OnSecondary
                )
            }
        }
    }
}

@Composable
private fun AudioControlsContent(
    audioDelayMs: Int,
    isAudioDelayAvailable: Boolean,
    externalAudioNotice: String? = null,
    autoSync: AudioAutoSync = AudioAutoSync.IDLE,
    /** Null when there is no second sound to line up. */
    onAutoSync: (() -> Unit)? = null,
    audioAmplificationDb: Int,
    isAmplificationAvailable: Boolean,
    centerMixLevelDb: Int,
    isCenterMixAvailable: Boolean,
    nightMode: NightMode,
    isNightModeAvailable: Boolean,
    persistAmplification: Boolean,
    isTunnelingEnabled: Boolean,
    delayMinusFocusRequester: FocusRequester,
    delayPlusFocusRequester: FocusRequester,
    ampMinusFocusRequester: FocusRequester,
    ampPlusFocusRequester: FocusRequester,
    centerMinusFocusRequester: FocusRequester,
    centerPlusFocusRequester: FocusRequester,
    nightModeFocusRequester: FocusRequester,
    persistFocusRequester: FocusRequester,
    leftFocusRequester: FocusRequester,
    onAudioDelayChange: (Int) -> Unit,
    onAmplificationChange: (Int, AudioControlFocusTarget) -> Unit,
    onCenterMixLevelChange: (Int) -> Unit,
    onNightModeChange: (NightMode) -> Unit,
    evenVolume: EvenVolume,
    onEvenVolumeChange: (EvenVolume) -> Unit,
    onPersistAmplificationChange: (Boolean) -> Unit,
    onOpenEqualizer: (() -> Unit)?,
    soundOutputLabel: String?,
    onOpenSoundOutput: () -> Unit
) {
    val equalizerFocusRequester = remember { FocusRequester() }
    val evenVolumeFocusRequester = remember { FocusRequester() }
    val soundOutputFocusRequester = remember { FocusRequester() }
    // The rows at the bottom that open a page of their own, whichever of them are there.
    val firstPageRowFocusRequester = when {
        soundOutputLabel != null -> soundOutputFocusRequester
        onOpenEqualizer != null -> equalizerFocusRequester
        else -> null
    }
    val currentDelayMs = audioDelayMs.coerceIn(AUDIO_DELAY_MIN_MS, AUDIO_DELAY_MAX_MS)
    val canDecreaseDelay = isAudioDelayAvailable && currentDelayMs > AUDIO_DELAY_MIN_MS
    val canIncreaseDelay = isAudioDelayAvailable && currentDelayMs < AUDIO_DELAY_MAX_MS
    val currentDb = audioAmplificationDb.coerceIn(AUDIO_AMPLIFICATION_MIN_DB, AUDIO_AMPLIFICATION_MAX_DB)
    val canDecreaseAmp = isAmplificationAvailable && currentDb > AUDIO_AMPLIFICATION_MIN_DB
    val canIncreaseAmp = isAmplificationAvailable && currentDb < AUDIO_AMPLIFICATION_MAX_DB
    val currentCenterMixDb = centerMixLevelDb.coerceIn(CENTER_MIX_LEVEL_MIN_DB, CENTER_MIX_LEVEL_MAX_DB)
    val canDecreaseCenterMix = isCenterMixAvailable && currentCenterMixDb > CENTER_MIX_LEVEL_MIN_DB
    val canIncreaseCenterMix = isCenterMixAvailable && currentCenterMixDb < CENTER_MIX_LEVEL_MAX_DB
    val canPersistAmp = isAmplificationAvailable
    val showNightMode = isNightModeAvailable || isTunnelingEnabled

    val belowCenterFocusRequester = when {
        isNightModeAvailable -> nightModeFocusRequester
        canPersistAmp -> persistFocusRequester
        else -> firstPageRowFocusRequester
    }
    val firstDelayFocusRequester = when {
        canDecreaseDelay -> delayMinusFocusRequester
        canIncreaseDelay -> delayPlusFocusRequester
        else -> null
    }
    val firstAmpFocusRequester = when {
        canDecreaseAmp -> ampMinusFocusRequester
        canIncreaseAmp -> ampPlusFocusRequester
        canDecreaseCenterMix -> centerMinusFocusRequester
        canIncreaseCenterMix -> centerPlusFocusRequester
        else -> belowCenterFocusRequester
    }
    val firstCenterFocusRequester = when {
        canDecreaseCenterMix -> centerMinusFocusRequester
        canIncreaseCenterMix -> centerPlusFocusRequester
        else -> belowCenterFocusRequester
    }
    val aboveNightModeFocusRequester = when {
        canDecreaseCenterMix -> centerMinusFocusRequester
        canIncreaseCenterMix -> centerPlusFocusRequester
        canDecreaseAmp -> ampMinusFocusRequester
        canIncreaseAmp -> ampPlusFocusRequester
        canDecreaseDelay -> delayMinusFocusRequester
        canIncreaseDelay -> delayPlusFocusRequester
        else -> null
    }
    val persistUpFocusRequester = if (isNightModeAvailable) {
        evenVolumeFocusRequester
    } else {
        aboveNightModeFocusRequester
    }
    val delayPlusLeftFocusRequester = if (canDecreaseDelay) {
        delayMinusFocusRequester
    } else {
        leftFocusRequester
    }
    val ampPlusLeftFocusRequester = if (canDecreaseAmp) {
        ampMinusFocusRequester
    } else {
        leftFocusRequester
    }
    val centerPlusLeftFocusRequester = if (canDecreaseCenterMix) {
        centerMinusFocusRequester
    } else {
        leftFocusRequester
    }
    val persistLeftFocusRequester = when {
        canIncreaseCenterMix -> centerPlusFocusRequester
        canDecreaseCenterMix -> centerMinusFocusRequester
        canIncreaseAmp -> ampPlusFocusRequester
        canDecreaseAmp -> ampMinusFocusRequester
        else -> leftFocusRequester
    }
    val delayHelperText = if (!isAudioDelayAvailable && isTunnelingEnabled) {
        stringResource(R.string.audio_unavailable_tunneled)
    } else {
        stringResource(
            R.string.audio_delay_range,
            AUDIO_DELAY_MIN_MS / 1000f,
            AUDIO_DELAY_MAX_MS / 1000f
        )
    }
    val centerHelperText = if (isCenterMixAvailable) {
        stringResource(R.string.audio_center_mix_help)
    } else {
        stringResource(R.string.audio_center_mix_unavailable)
    }

    val amplificationHelperText = when {
        !isAmplificationAvailable && !isTunnelingEnabled -> stringResource(R.string.audio_mix_unavailable)
        persistAmplification -> stringResource(
            R.string.audio_mix_range_saved,
            AUDIO_AMPLIFICATION_MIN_DB,
            AUDIO_AMPLIFICATION_MAX_DB
        )
        else -> stringResource(
            R.string.audio_mix_range,
            AUDIO_AMPLIFICATION_MIN_DB,
            AUDIO_AMPLIFICATION_MAX_DB
        )
    }

    // No scroll of its own: the drawer's one scroll (AudioSelectionOverlay) covers the whole card.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = NuvioTheme.spacing.xs, bottom = NuvioTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        externalAudioNotice?.let { notice ->
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFFFE7A3),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x22FFC400), RoundedCornerShape(NuvioTheme.radii.md))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
        if (onAutoSync != null) {
            AudioActionCard(
                text = stringResource(R.string.audio_auto_sync),
                detail = when (autoSync) {
                    AudioAutoSync.IDLE -> stringResource(R.string.audio_auto_sync_help)
                    AudioAutoSync.RUNNING -> stringResource(R.string.audio_auto_sync_running)
                    AudioAutoSync.MATCHED -> stringResource(R.string.audio_auto_sync_matched, currentDelayMs)
                    AudioAutoSync.FAILED -> stringResource(R.string.audio_auto_sync_failed)
                },
                busy = autoSync == AudioAutoSync.RUNNING,
                onClick = onAutoSync,
                rightFocusRequester = null,
                focusRequester = null
            )
        }
        AdjustmentSection(
            title = stringResource(R.string.audio_delay_label),
            valueText = formatAudioDelay(if (isAudioDelayAvailable) currentDelayMs else 0),
            helperText = delayHelperText,
            enabled = isAudioDelayAvailable,
            canDecrease = canDecreaseDelay,
            canIncrease = canIncreaseDelay,
            minusFocusRequester = delayMinusFocusRequester,
            plusFocusRequester = delayPlusFocusRequester,
            minusLeftFocusRequester = leftFocusRequester,
            plusLeftFocusRequester = delayPlusLeftFocusRequester,
            upFocusRequester = null,
            downFocusRequester = firstAmpFocusRequester,
            onDecrease = {
                val nextDelayMs = currentDelayMs - AUDIO_DELAY_STEP_MS
                onAudioDelayChange(nextDelayMs)
                if (nextDelayMs <= AUDIO_DELAY_MIN_MS && canIncreaseDelay) {
                    runCatching { delayPlusFocusRequester.requestFocus() }
                }
            },
            onIncrease = {
                val nextDelayMs = currentDelayMs + AUDIO_DELAY_STEP_MS
                onAudioDelayChange(nextDelayMs)
                if (nextDelayMs >= AUDIO_DELAY_MAX_MS && canDecreaseDelay) {
                    runCatching { delayMinusFocusRequester.requestFocus() }
                }
            },
            onDecreaseHold = { stepMs ->
                val nextDelayMs = currentDelayMs - stepMs
                onAudioDelayChange(nextDelayMs)
                if (nextDelayMs <= AUDIO_DELAY_MIN_MS && canIncreaseDelay) {
                    runCatching { delayPlusFocusRequester.requestFocus() }
                }
            },
            onIncreaseHold = { stepMs ->
                val nextDelayMs = currentDelayMs + stepMs
                onAudioDelayChange(nextDelayMs)
                if (nextDelayMs >= AUDIO_DELAY_MAX_MS && canDecreaseDelay) {
                    runCatching { delayMinusFocusRequester.requestFocus() }
                }
            }
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AdjustmentSection(
                title = stringResource(R.string.audio_mix_label),
                valueText = stringResource(
                    R.string.audio_mix_value_db,
                    if (isAmplificationAvailable) currentDb else AUDIO_AMPLIFICATION_MIN_DB
                ),
                helperText = amplificationHelperText,
                enabled = isAmplificationAvailable,
                canDecrease = canDecreaseAmp,
                canIncrease = canIncreaseAmp,
                minusFocusRequester = ampMinusFocusRequester,
                plusFocusRequester = ampPlusFocusRequester,
                minusLeftFocusRequester = leftFocusRequester,
                plusLeftFocusRequester = ampPlusLeftFocusRequester,
                upFocusRequester = firstDelayFocusRequester,
                downFocusRequester = firstCenterFocusRequester,
                onDecrease = {
                    val nextDb = currentDb - 1
                    val target = if (nextDb <= AUDIO_AMPLIFICATION_MIN_DB && canIncreaseAmp) {
                        AudioControlFocusTarget.AmpPlus
                    } else {
                        AudioControlFocusTarget.AmpMinus
                    }
                    onAmplificationChange(nextDb, target)
                    if (nextDb <= AUDIO_AMPLIFICATION_MIN_DB && canIncreaseAmp) {
                        runCatching { ampPlusFocusRequester.requestFocus() }
                    }
                },
                onIncrease = {
                    val nextDb = currentDb + 1
                    val target = if (nextDb >= AUDIO_AMPLIFICATION_MAX_DB && canDecreaseAmp) {
                        AudioControlFocusTarget.AmpMinus
                    } else {
                        AudioControlFocusTarget.AmpPlus
                    }
                    onAmplificationChange(nextDb, target)
                    if (nextDb >= AUDIO_AMPLIFICATION_MAX_DB && canDecreaseAmp) {
                        runCatching { ampMinusFocusRequester.requestFocus() }
                    }
                }
            )

            AdjustmentSection(
                title = stringResource(R.string.audio_center_mix_label),
                valueText = stringResource(R.string.audio_center_mix_value_db, currentCenterMixDb),
                helperText = centerHelperText,
                enabled = isCenterMixAvailable,
                canDecrease = canDecreaseCenterMix,
                canIncrease = canIncreaseCenterMix,
                minusFocusRequester = centerMinusFocusRequester,
                plusFocusRequester = centerPlusFocusRequester,
                minusLeftFocusRequester = leftFocusRequester,
                plusLeftFocusRequester = centerPlusLeftFocusRequester,
                upFocusRequester = firstAmpFocusRequester,
                downFocusRequester = belowCenterFocusRequester,
                onDecrease = {
                    val nextDb = currentCenterMixDb - 1
                    onCenterMixLevelChange(nextDb)
                    if (nextDb <= CENTER_MIX_LEVEL_MIN_DB && canIncreaseCenterMix) {
                        runCatching { centerPlusFocusRequester.requestFocus() }
                    }
                },
                onIncrease = {
                    val nextDb = currentCenterMixDb + 1
                    onCenterMixLevelChange(nextDb)
                    if (nextDb >= CENTER_MIX_LEVEL_MAX_DB && canDecreaseCenterMix) {
                        runCatching { centerMinusFocusRequester.requestFocus() }
                    }
                }
            )

            if (showNightMode) {
                val displayedNightMode = if (isNightModeAvailable) nightMode else NightMode.OFF
                val nightModeOn = isNightModeAvailable && displayedNightMode != NightMode.OFF
                val liquidGlassEnabled = LocalLiquidGlassButtonsEnabled.current
                val showBorder = LocalAppleTvBorderEnabled.current
                var isNightFocused by remember { mutableStateOf(false) }
                val nightShape = RoundedCornerShape(if (liquidGlassEnabled) 14.dp else NuvioTheme.radii.md)
                Card(
                    onClick = {
                        if (isNightModeAvailable) {
                            val levels = NightMode.entries
                            onNightModeChange(levels[(levels.indexOf(nightMode) + 1) % levels.size])
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(nightModeFocusRequester)
                        .semantics {
                            if (!isNightModeAvailable) disabled()
                        }
                        .focusProperties {
                            canFocus = isNightModeAvailable
                            left = persistLeftFocusRequester
                            aboveNightModeFocusRequester?.let { up = it }
                            down = evenVolumeFocusRequester
                        }
                        .onFocusChanged { isNightFocused = it.isFocused }
                        .then(
                            if (liquidGlassEnabled) {
                                Modifier
                                    .appleLiquidGlassSurface(
                                        shape = nightShape,
                                        hazeState = null,
                                        blurEnabled = true,
                                        tintAlpha = if (nightModeOn || isNightFocused) 0.54f else 0.34f,
                                        isHighlighted = isNightFocused || nightModeOn
                                    )
                                    .appleTvFocusBorderOverlay(
                                        enabled = showBorder && isNightFocused,
                                        cornerRadius = 14.dp
                                    )
                            } else {
                                Modifier
                            }
                        ),
                    colors = if (liquidGlassEnabled) {
                        CardDefaults.colors(
                            containerColor = Color.Transparent,
                            focusedContainerColor = Color.White.copy(alpha = 0.14f)
                        )
                    } else {
                        CardDefaults.colors(
                            containerColor = when {
                                !isNightModeAvailable -> Color.White.copy(alpha = 0.06f)
                                nightModeOn -> NuvioTheme.colors.Secondary
                                else -> Color.Transparent
                            },
                            focusedContainerColor = when {
                                !isNightModeAvailable -> Color.White.copy(alpha = 0.06f)
                                nightModeOn -> NuvioTheme.colors.Secondary
                                else -> Color.Transparent
                            }
                        )
                    },
                    shape = CardDefaults.shape(nightShape),
                    border = if (liquidGlassEnabled) {
                        CardDefaults.border()
                    } else {
                        CardDefaults.border(
                            border = Border(
                                border = BorderStroke(NuvioTheme.spacing.xxs, Color.White.copy(alpha = 0.18f)),
                                shape = RoundedCornerShape(NuvioTheme.radii.md)
                            ),
                            focusedBorder = Border(
                                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                                shape = RoundedCornerShape(NuvioTheme.radii.md)
                            )
                        )
                    },
                    scale = CardDefaults.scale(focusedScale = if (liquidGlassEnabled) 1.03f else 1f, pressedScale = 1f)
                ) {
                    Text(
                        text = stringResource(R.string.audio_night_mode_value, nightModeLevelLabel(displayedNightMode)),
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            !isNightModeAvailable -> Color.White.copy(alpha = 0.38f)
                            nightModeOn && !liquidGlassEnabled -> NuvioTheme.colors.OnSecondary
                            else -> Color.White
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            // Works on the same sound as night mode, so it is there whenever night mode is.
            if (isNightModeAvailable) {
                val evenOn = evenVolume != EvenVolume.OFF
                Card(
                    onClick = { onEvenVolumeChange(EvenVolume.entries[(evenVolume.ordinal + 1) % EvenVolume.entries.size]) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(evenVolumeFocusRequester)
                        .focusProperties {
                            left = persistLeftFocusRequester
                            up = nightModeFocusRequester
                            (if (canPersistAmp) persistFocusRequester else firstPageRowFocusRequester)?.let { down = it }
                        },
                    colors = CardDefaults.colors(
                        containerColor = if (evenOn) NuvioTheme.colors.Secondary else Color.Transparent,
                        focusedContainerColor = if (evenOn) NuvioTheme.colors.Secondary else Color.Transparent
                    ),
                    shape = CardDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
                    border = CardDefaults.border(
                        border = Border(
                            border = BorderStroke(NuvioTheme.spacing.xxs, Color.White.copy(alpha = 0.18f)),
                            shape = RoundedCornerShape(NuvioTheme.radii.md)
                        ),
                        focusedBorder = Border(
                            border = NuvioTheme.focusRing.border(width = NuvioTheme.spacing.xxs, alpha = 1f),
                            shape = RoundedCornerShape(NuvioTheme.radii.md)
                        )
                    ),
                    scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
                ) {
                    Text(
                        text = stringResource(R.string.volume_even_value, evenVolumeLabel(evenVolume)),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (evenOn) NuvioTheme.colors.OnSecondary else Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            val persistOn = canPersistAmp && persistAmplification
            val liquidGlassPersist = LocalLiquidGlassButtonsEnabled.current
            val showBorderPersist = LocalAppleTvBorderEnabled.current
            var isPersistFocused by remember { mutableStateOf(false) }
            val persistShape = RoundedCornerShape(if (liquidGlassPersist) 14.dp else NuvioTheme.radii.md)
            Card(
                onClick = {
                    if (canPersistAmp) {
                        onPersistAmplificationChange(!persistAmplification)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(persistFocusRequester)
                    .semantics {
                        if (!canPersistAmp) disabled()
                        role = Role.Switch
                        toggleableState = if (persistOn) {
                            ToggleableState.On
                        } else {
                            ToggleableState.Off
                        }
                    }
                    .focusProperties {
                        canFocus = canPersistAmp
                        left = persistLeftFocusRequester
                        persistUpFocusRequester?.let { up = it }
                        firstPageRowFocusRequester?.let { down = it }
                    }
                    .onFocusChanged { isPersistFocused = it.isFocused }
                    .then(
                        if (liquidGlassPersist) {
                            Modifier
                                .appleLiquidGlassSurface(
                                    shape = persistShape,
                                    hazeState = null,
                                    blurEnabled = true,
                                    tintAlpha = if (persistOn || isPersistFocused) 0.54f else 0.34f,
                                    isHighlighted = isPersistFocused || persistOn
                                )
                                .appleTvFocusBorderOverlay(
                                    enabled = showBorderPersist && isPersistFocused,
                                    cornerRadius = 14.dp
                                )
                        } else {
                            Modifier
                        }
                    ),
                colors = if (liquidGlassPersist) {
                    CardDefaults.colors(
                        containerColor = Color.Transparent,
                        focusedContainerColor = Color.White.copy(alpha = 0.14f)
                    )
                } else {
                    CardDefaults.colors(
                        containerColor = when {
                            !canPersistAmp -> Color.White.copy(alpha = 0.06f)
                            persistOn -> NuvioTheme.colors.Secondary
                            else -> Color.Transparent
                        },
                        focusedContainerColor = when {
                            !canPersistAmp -> Color.White.copy(alpha = 0.06f)
                            persistOn -> NuvioTheme.colors.Secondary
                            else -> Color.Transparent
                        }
                    )
                },
                shape = CardDefaults.shape(persistShape),
                border = if (liquidGlassPersist) {
                    CardDefaults.border()
                } else {
                    CardDefaults.border(
                        border = Border(
                            border = BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent),
                            shape = RoundedCornerShape(NuvioTheme.radii.md)
                        ),
                        focusedBorder = Border(
                            border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                            shape = RoundedCornerShape(NuvioTheme.radii.md)
                        )
                    )
                },
                scale = CardDefaults.scale(focusedScale = if (liquidGlassPersist) 1.03f else 1f, pressedScale = 1f)
            ) {
                Text(
                    text = if (persistOn) {
                        stringResource(R.string.audio_mix_persist_on)
                    } else {
                        stringResource(R.string.audio_mix_persist_off)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        !canPersistAmp -> Color.White.copy(alpha = 0.38f)
                        persistOn && !liquidGlassPersist -> NuvioTheme.colors.OnSecondary
                        else -> Color.White
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }

            val aboveFirstPageRow = when {
                canPersistAmp -> persistFocusRequester
                isNightModeAvailable -> evenVolumeFocusRequester
                else -> aboveNightModeFocusRequester
            }
            if (soundOutputLabel != null) {
                PageRow(
                    text = stringResource(R.string.sound_output_value, soundOutputLabel),
                    onClick = onOpenSoundOutput,
                    modifier = Modifier
                        .focusRequester(soundOutputFocusRequester)
                        .focusProperties {
                            left = persistLeftFocusRequester
                            aboveFirstPageRow?.let { up = it }
                            if (onOpenEqualizer != null) down = equalizerFocusRequester
                        }
                )
            }
            if (onOpenEqualizer != null) {
                val equalizer by com.nuvio.tv.music.VideoEqualizerSettings.state.collectAsState()
                PageRow(
                    text = uiText("Equalizer: %1\$s", equalizer.summary),
                    onClick = onOpenEqualizer,
                    modifier = Modifier
                        .focusRequester(equalizerFocusRequester)
                        .focusProperties {
                            left = persistLeftFocusRequester
                            (if (soundOutputLabel != null) soundOutputFocusRequester else aboveFirstPageRow)?.let { up = it }
                        }
                )
            }
        }
    }
}

/** A row that opens a page or a list of its own. */
@Composable
private fun PageRow(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent
        ),
        shape = CardDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(NuvioTheme.spacing.xxs, Color.White.copy(alpha = 0.18f)),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            ),
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            )
        ),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun AdjustmentSection(
    title: String,
    valueText: String,
    helperText: String,
    enabled: Boolean = true,
    canDecrease: Boolean,
    canIncrease: Boolean,
    minusFocusRequester: FocusRequester,
    plusFocusRequester: FocusRequester,
    minusLeftFocusRequester: FocusRequester,
    plusLeftFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester?,
    downFocusRequester: FocusRequester?,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onDecreaseHold: ((Int) -> Unit)? = null,
    onIncreaseHold: ((Int) -> Unit)? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = if (enabled) 0.92f else 0.38f)
        )

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = if (enabled) 1f else 0.4f)
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StepCard(
                icon = Icons.Default.Remove,
                contentDescription = stringResource(R.string.cd_decrease),
                enabled = canDecrease,
                focusRequester = minusFocusRequester,
                leftFocusRequester = minusLeftFocusRequester,
                rightFocusRequester = if (canIncrease) plusFocusRequester else FocusRequester.Default,
                upFocusRequester = upFocusRequester,
                downFocusRequester = downFocusRequester,
                onClick = onDecrease,
                onHoldTick = onDecreaseHold
            )
            StepCard(
                icon = Icons.Default.Add,
                contentDescription = stringResource(R.string.cd_increase),
                enabled = canIncrease,
                focusRequester = plusFocusRequester,
                leftFocusRequester = plusLeftFocusRequester,
                upFocusRequester = upFocusRequester,
                downFocusRequester = downFocusRequester,
                onClick = onIncrease,
                onHoldTick = onIncreaseHold
            )
        }

        Text(
            text = helperText,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = if (enabled) 0.66f else 0.45f)
        )
    }
}

@Composable
private fun StepCard(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    focusRequester: FocusRequester,
    leftFocusRequester: FocusRequester,
    rightFocusRequester: FocusRequester = FocusRequester.Default,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onClick: () -> Unit,
    onHoldTick: ((Int) -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }

    if (onHoldTick != null) {
        val isPressed by interactionSource.collectIsPressedAsState()
        val latestOnHoldTick by rememberUpdatedState(onHoldTick)
        LaunchedEffect(isPressed, enabled) {
            if (!isPressed || !enabled) return@LaunchedEffect
            // Let the initial click apply its normal (small) step; only start
            // auto-repeating once the button has been held down continuously.
            // The repeat step itself ramps up the longer the hold continues:
            // AUDIO_DELAY_HOLD_STEP_MS after AUDIO_DELAY_HOLD_THRESHOLD_MS,
            // then AUDIO_DELAY_HOLD_FAST_STEP_MS after AUDIO_DELAY_HOLD_FAST_THRESHOLD_MS.
            delay(AUDIO_DELAY_HOLD_THRESHOLD_MS)
            var heldMs = AUDIO_DELAY_HOLD_THRESHOLD_MS
            while (isActive) {
                val step = if (heldMs >= AUDIO_DELAY_HOLD_FAST_THRESHOLD_MS) {
                    AUDIO_DELAY_HOLD_FAST_STEP_MS
                } else {
                    AUDIO_DELAY_HOLD_STEP_MS
                }
                latestOnHoldTick(step)
                delay(AUDIO_DELAY_HOLD_REPEAT_INTERVAL_MS)
                heldMs += AUDIO_DELAY_HOLD_REPEAT_INTERVAL_MS
            }
        }
    }

    val liquidGlassEnabled = LocalLiquidGlassButtonsEnabled.current
    val showBorder = LocalAppleTvBorderEnabled.current
    var isFocused by remember { mutableStateOf(false) }
    val stepShape = RoundedCornerShape(if (liquidGlassEnabled) 14.dp else NuvioTheme.radii.md)

    Card(
        onClick = {
            if (enabled) {
                onClick()
            }
        },
        interactionSource = interactionSource,
        modifier = Modifier
            .width(NuvioTheme.spacing.huge)
            .focusRequester(focusRequester)
            .focusProperties {
                canFocus = enabled
                left = leftFocusRequester
                right = rightFocusRequester
                upFocusRequester?.let { up = it }
                downFocusRequester?.let { down = it }
            }
            .onFocusChanged { isFocused = it.isFocused }
            .then(
                if (liquidGlassEnabled && enabled) {
                    Modifier
                        .appleLiquidGlassSurface(
                            shape = stepShape,
                            hazeState = null,
                            blurEnabled = true,
                            tintAlpha = if (isFocused) 0.54f else 0.34f,
                            isHighlighted = isFocused
                        )
                        .appleTvFocusBorderOverlay(
                            enabled = showBorder && isFocused,
                            cornerRadius = 14.dp
                        )
                } else {
                    Modifier
                }
            ),
        colors = if (liquidGlassEnabled) {
            CardDefaults.colors(
                containerColor = if (enabled) Color.Transparent else Color.White.copy(alpha = 0.06f),
                focusedContainerColor = if (enabled) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f)
            )
        } else {
            CardDefaults.colors(
                containerColor = if (enabled) Color.Transparent else Color.White.copy(alpha = 0.06f),
                focusedContainerColor = if (enabled) Color.Transparent else Color.White.copy(alpha = 0.06f)
            )
        },
        shape = CardDefaults.shape(stepShape),
        border = if (liquidGlassEnabled) {
            CardDefaults.border()
        } else {
            CardDefaults.border(
                border = Border(
                    border = BorderStroke(NuvioTheme.spacing.xxs, if (enabled) Color.White.copy(alpha = 0.18f) else Color.Transparent),
                    shape = RoundedCornerShape(NuvioTheme.radii.md)
                ),
                focusedBorder = Border(
                    border = NuvioTheme.focusRing.border(
                        width = NuvioTheme.spacing.xxs,
                        alpha = if (enabled) 1f else 0f
                    ),
                    shape = RoundedCornerShape(NuvioTheme.radii.md)
                )
            )
        },
        scale = CardDefaults.scale(focusedScale = if (liquidGlassEnabled && enabled) 1.04f else 1f, pressedScale = 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
            )
        }
    }
}

@Composable
internal fun evenVolumeLabel(mode: EvenVolume): String = when (mode) {
    EvenVolume.OFF -> stringResource(R.string.audio_night_mode_off)
    EvenVolume.LIVE -> stringResource(R.string.volume_even_live)
    EvenVolume.ALL -> stringResource(R.string.volume_even_all)
}

@Composable
private fun nightModeLevelLabel(mode: NightMode): String = when (mode) {
    NightMode.OFF -> stringResource(R.string.audio_night_mode_off)
    NightMode.LIGHT -> stringResource(R.string.audio_night_mode_light)
    NightMode.MEDIUM -> stringResource(R.string.audio_night_mode_medium)
    NightMode.STRONG -> stringResource(R.string.audio_night_mode_strong)
}

private enum class AudioControlFocusTarget {
    DelayMinus,
    DelayPlus,
    AmpMinus,
    AmpPlus,
    CenterMinus,
    CenterPlus,
    Persist
}

private fun formatAudioDelay(delayMs: Int): String {
    return if (delayMs == 0) {
        String.format(Locale.US, "%.3fs", 0f)
    } else {
        String.format(Locale.US, "%+.3fs", delayMs / 1000f)
    }
}
