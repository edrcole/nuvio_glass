package com.nuvio.tv.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.ui.util.uiText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class EqSection(val label: String) {
    SETUP("Listening on"),
    ADJUST("Adjust"),
    EAR("Tune by ear"),
    MODEL("Find my model"),
    PRESETS("Presets"),
    PHONE("Use my phone")
}

/**
 * The links between a panel and the list beside it. Right on a section goes to the panel's [start],
 * Left on anything at the panel's edge comes back to that same section.
 */
private class EqPanel(val start: FocusRequester, private val side: FocusRequester, private val inside: MutableState<Boolean>) {
    fun edge(): Modifier = Modifier
        .onFocusChanged { if (it.hasFocus) inside.value = true }
        .onPreviewKeyEvent { event ->
            event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft &&
                leave()
        }

    fun entered() {
        inside.value = true
    }

    /** Says so before focus moves: a section that gets focus without this got it by accident. */
    fun leave(): Boolean {
        val before = inside.value
        inside.value = false
        return runCatching { side.requestFocus() }.isSuccess.also { if (!it) inside.value = before }
    }

    /** What had focus may be gone when the panel changes shape, from here or from the phone. */
    @Composable
    fun KeepFocus(shape: Any?) {
        LaunchedEffect(shape) {
            if (!inside.value) return@LaunchedEffect
            withFrameNanos { }
            runCatching { start.requestFocus() }
        }
    }
}

/** The words that differ between the two equalizers. */
private class EqWords(
    val title: String,
    val about: String,
    val what: String,
    val earIntro: String,
    val nothingTitle: String,
    val nothingDetail: String,
    val paused: String
)

private val MusicWords = EqWords(
    title = "Equalizer",
    about = "Shapes how music sounds. Movies and shows have their own, in the main settings.",
    what = "music",
    earIntro = "Play a song you know well.",
    nothingTitle = "Play a song first",
    nothingDetail = "Pick any song in Music, then come back here",
    paused = "The song will start playing again"
)

private val VideoWords = EqWords(
    title = "Movies and shows equalizer",
    about = "Shapes how movies and shows sound. Music has its own; OneTube and live TV are not changed.",
    what = "movies and shows",
    earIntro = "Play the sample clip, or use a movie or show you have open.",
    nothingTitle = "Play a movie or show first",
    nothingDetail = "Then open Equalizer at the bottom of the player's audio menu",
    paused = "It will start playing again"
)

/** The equalizer for movies and shows, over whatever opened it: the settings or a playing movie. */
@Composable
internal fun VideoEqualizerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    remember(context) { VideoEqualizer.prepare(context) }
    MusicOverlayDialog(onDismiss = onDismiss) {
        Box(Modifier.fillMaxSize().background(MusicPalette.background.copy(alpha = 0.94f)).padding(top = 48.mpx)) {
            MusicEqualizerScreen(VideoEqualizer, onClose = onDismiss)
        }
    }
}

/** An equalizer: what it plays on, ten sliders, tuning by ear, corrections and presets. */
@Composable
internal fun MusicEqualizerScreen(equalizer: EqualizerEngine = MusicEqualizer, onClose: () -> Unit) {
    val words = if (equalizer === VideoEqualizer) VideoWords else MusicWords
    val state by equalizer.settings.state.collectAsState()
    val listening by equalizer.listening.collectAsState()
    var section by remember { mutableStateOf(EqSection.SETUP) }
    val inside = remember { mutableStateOf(false) }
    val sides = remember { EqSection.entries.associateWith { FocusRequester() } }
    val panels = remember { EqSection.entries.associateWith { EqPanel(FocusRequester(), sides.getValue(it), inside) } }
    val windowInfo = LocalWindowInfo.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(windowInfo) {
        snapshotFlow { windowInfo.isWindowFocused }.collect { focused ->
            if (focused) {
                delay(120)
                val target = if (inside.value) panels.getValue(section).start else sides.getValue(section)
                runCatching { target.requestFocus() }
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            MusicEqualizerPhone.stop()
            equalizer.stopComparing()
        }
    }
    BackHandler(onBack = onClose)

    StageWashEffect("equalizer") { "equalizer" }
    Column(Modifier.fillMaxSize()) {
        StagePageHeader(
            title = uiText(words.title),
            subtitle = if (listening == MusicEqListening.ORIGINAL) uiText("Playing the original") else state.summary
        )
        Row(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = StageFrameX),
            horizontalArrangement = Arrangement.spacedBy(40.mpx)
        ) {
            Column(Modifier.width(380.mpx), verticalArrangement = Arrangement.spacedBy(6.mpx)) {
                EqSection.entries.forEach { entry ->
                    StageSideItem(
                        label = uiText(entry.label),
                        count = 0,
                        selected = section == entry,
                        modifier = Modifier
                            .focusRequester(sides.getValue(entry))
                            .onPreviewKeyEvent { event ->
                                event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight &&
                                    runCatching { panels.getValue(entry).start.requestFocus() }.isSuccess
                            },
                        onFocus = {
                            if (inside.value) {
                                // The row that had focus went away and the system picked the first thing it found.
                                // Switching sections here would close what was just started, so focus goes back.
                                scope.launch {
                                    withFrameNanos { }
                                    runCatching { panels.getValue(section).start.requestFocus() }
                                }
                            } else {
                                section = entry
                            }
                        },
                        onClick = {
                            section = entry
                            runCatching { panels.getValue(entry).start.requestFocus() }
                        }
                    )
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .stageFadeMask(top = 10.mpx)
                    .verticalScroll(remember(section) { ScrollState(0) })
                    .padding(top = 8.mpx, bottom = 80.mpx),
                verticalArrangement = Arrangement.spacedBy(8.mpx)
            ) {
                val panel = panels.getValue(section)
                when (section) {
                    EqSection.SETUP -> SetupPanel(equalizer, words, state, panel)
                    EqSection.ADJUST -> AdjustPanel(equalizer, words, state, listening, panel)
                    EqSection.EAR -> EarPanel(equalizer, words, listening, panel)
                    EqSection.MODEL -> ModelPanel(equalizer, state, panel)
                    EqSection.PRESETS -> PresetPanel(equalizer, state, panel)
                    EqSection.PHONE -> PhonePanel(equalizer, panel)
                }
            }
        }
    }
}

@Composable
private fun EqText(text: String, modifier: Modifier = Modifier, color: Color = StageInk2) {
    Text(
        text = text,
        color = color,
        fontSize = 25.msp,
        lineHeight = 35.msp,
        modifier = modifier.padding(horizontal = 8.mpx, vertical = 8.mpx)
    )
}

@Composable
private fun SetupPanel(equalizer: EqualizerEngine, words: EqWords, state: MusicEqState, panel: EqPanel) {
    StageSheetRow(
        title = uiText("Equalizer"),
        detail = uiText(words.about),
        switch = state.enabled,
        modifier = Modifier.focusRequester(panel.start).then(panel.edge()),
        onClick = { equalizer.settings.setEnabled(!state.enabled) }
    )
    EqText(uiText("What are you listening on? Each one keeps its own sound."))
    MusicEqSetup.choices.forEach { setup ->
        StageSheetRow(
            title = uiText(setup.label),
            detail = if (setup == state.setup) uiText("Chosen · %1\$s", state.sound.label) else uiText(setup.detail),
            icon = Icons.Default.Check.takeIf { setup == state.setup },
            modifier = panel.edge(),
            onClick = { equalizer.settings.chooseSetup(setup) }
        )
    }
}

@Composable
private fun AdjustPanel(equalizer: EqualizerEngine, words: EqWords, state: MusicEqState, listening: MusicEqListening, panel: EqPanel) {
    val sound = state.sound
    var band by remember { mutableIntStateOf(0) }
    val bands = remember { List(MusicEqBands.COUNT) { if (it == 0) panel.start else FocusRequester() } }
    EqSliders(equalizer, sound, state.enabled, panel, bands, onBand = { band = it })
    StageSheetRow(
        title = uiText("Hear the original"),
        detail = if (listening == MusicEqListening.ORIGINAL) uiText("Playing the original, just as loud. Press OK for your sound.")
        else uiText("Switches between your sound and the original, just as loud"),
        switch = listening == MusicEqListening.ORIGINAL,
        modifier = panel.edge().onPreviewKeyEvent { event ->
            // Up goes back to the slider that was left, not to whichever is closest.
            event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp &&
                runCatching { bands[band].requestFocus() }.isSuccess
        },
        onClick = { if (state.enabled) equalizer.compareWithOriginal(listening != MusicEqListening.ORIGINAL) }
    )
    StageSheetRow(
        title = uiText("Volume trim: %1\$s", trimLabel(sound.trimDb, sound.preampDb)),
        detail = uiText("Turns the sound down to make room for boosts, so it doesn't distort. Automatic is best for most people."),
        modifier = panel.edge(),
        onClick = { equalizer.settings.setTrim(MusicEqTrims[(MusicEqTrims.indexOf(sound.trimDb) + 1) % MusicEqTrims.size]) }
    )
    StageSheetRow(
        title = uiText("Start again"),
        detail = uiText("Back to the starting sound for %1\$s", if (state.setup == MusicEqSetup.NONE) uiText(words.what) else uiText(state.setup.label)),
        modifier = panel.edge(),
        onClick = equalizer.settings::startAgain
    )
}

/**
 * Ten sliders for a remote. Left and Right pick one, and Down leaves them, so they never hold on to
 * the focus. OK takes hold of a slider: then Up and Down move it, Left and Right carry on with the
 * next one, and OK or Back lets go. Holding OK puts it back to 0.
 */
@Composable
private fun EqSliders(
    equalizer: EqualizerEngine,
    sound: MusicEqSound,
    enabled: Boolean,
    panel: EqPanel,
    focus: List<FocusRequester>,
    onBand: (Int) -> Unit
) {
    var focused by remember { mutableStateOf<Int?>(null) }
    var adjusting by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    BackHandler(enabled = adjusting) { adjusting = false }

    fun onKey(index: Int, key: Key, down: Boolean, repeats: Int): Boolean {
        val ok = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
        if (ok) {
            if (down && repeats == 0) {
                pressed = true
                held = false
            } else if (down && pressed && !held) {
                held = true
                equalizer.settings.setBand(index, 0)
            } else if (!down) {
                if (pressed && !held) adjusting = !adjusting
                pressed = false
            }
            return true
        }
        if (!down) return false
        return when (key) {
            Key.DirectionUp, Key.DirectionDown -> if (adjusting) {
                val step = if (key == Key.DirectionUp) 1 else -1
                equalizer.settings.setBand(index, equalizer.settings.state.value.sound.bands[index] + step)
                true
            } else false
            Key.DirectionLeft -> {
                // While adjusting, the first slider is the end of the road rather than a way out.
                if (index > 0) runCatching { focus[index - 1].requestFocus() } else if (!adjusting) panel.leave()
                true
            }
            Key.DirectionRight -> {
                if (index < MusicEqBands.COUNT - 1) runCatching { focus[index + 1].requestFocus() }
                true
            }
            else -> false
        }
    }

    val line = remember(sound) { sound.response.line(121) }
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(360.mpx).onFocusChanged { if (!it.hasFocus) { adjusting = false; focused = null } }) {
            Canvas(Modifier.fillMaxSize().padding(top = 44.mpx, bottom = 44.mpx)) {
                fun y(db: Double) = (size.height * (0.5 - db.coerceIn(-12.0, 12.0) / 24.0)).toFloat()
                drawLine(
                    Color.White.copy(alpha = 0.22f), Offset(0f, y(0.0)), Offset(size.width, y(0.0)),
                    strokeWidth = 1.mpx.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                )
                val path = Path()
                line.forEachIndexed { index, db ->
                    val x = size.width * index / (line.size - 1)
                    if (index == 0) path.moveTo(x, y(db)) else path.lineTo(x, y(db))
                }
                drawPath(
                    path, MusicPalette.accentTeal.copy(alpha = if (enabled) 0.9f else 0.35f),
                    style = Stroke(width = 4.mpx.toPx(), cap = StrokeCap.Round)
                )
            }
            Row(Modifier.fillMaxSize()) {
                sound.bands.forEachIndexed { index, gain ->
                    val isFocused = focused == index
                    val bandDescription = uiText("%1\$d hertz, %2\$s, %3\$d decibels", MusicEqBands.frequenciesHz[index], uiText(MusicEqBands.meaning(index)), gain)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .focusRequester(focus[index])
                            .onFocusChanged {
                                if (it.isFocused) {
                                    panel.entered()
                                    focused = index
                                    onBand(index)
                                }
                            }
                            .onPreviewKeyEvent { event ->
                                onKey(index, event.key, event.type == KeyEventType.KeyDown, event.nativeKeyEvent.repeatCount)
                            }
                            .semantics {
                                contentDescription = bandDescription
                                progressBarRangeInfo = ProgressBarRangeInfo(gain.toFloat(), -12f..12f)
                            }
                            .focusable()
                            .padding(horizontal = 4.mpx)
                            .clip(RoundedCornerShape(16.mpx))
                            .background(
                                when {
                                    isFocused && adjusting -> MusicPalette.accent.copy(alpha = 0.34f)
                                    isFocused -> Color.White.copy(alpha = 0.16f)
                                    else -> Color.Transparent
                                }
                            )
                    ) {
                        Text(
                            text = if (gain > 0) "+$gain" else "$gain",
                            color = if (isFocused) StageInk else StageInk2,
                            fontSize = 24.msp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.mpx)
                        )
                        BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = 44.mpx)) {
                            Box(
                                Modifier.align(Alignment.Center).width(4.mpx).fillMaxHeight()
                                    .background(Color.White.copy(alpha = 0.16f))
                            )
                            val thumb = 26.mpx
                            Box(
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .offset(y = maxHeight * ((12 - gain) / 24f) - thumb / 2)
                                    .size(width = 46.mpx, height = thumb)
                                    .clip(RoundedCornerShape(10.mpx))
                                    .background(if (isFocused) Color.White else if (enabled) MusicPalette.accent else StageInk3)
                            )
                        }
                        Text(
                            text = MusicEqBands.label(index),
                            color = if (isFocused) StageInk else StageInk3,
                            fontSize = 23.msp,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.mpx)
                        )
                    }
                }
            }
        }
        val at = focused
        EqText(
            when {
                at == null -> uiText("Ten sliders, from deep bass on the left to sparkle on the right.")
                adjusting -> uiText("%1\$s: Up and Down change it, Left and Right pick another. OK when you're done.", uiText(MusicEqBands.meaning(at)))
                else -> uiText("%1\$s: press OK to change it, hold OK to set it to 0.", uiText(MusicEqBands.meaning(at)))
            },
            color = if (adjusting) StageInk else StageInk2
        )
    }
}

@Composable
private fun EarPanel(equalizer: EqualizerEngine, words: EqWords, listening: MusicEqListening, panel: EqPanel) {
    val tuning by equalizer.tuning.collectAsState()
    val playing by equalizer.playing.collectAsState(equalizer.playingNow())
    val now = tuning
    panel.KeepFocus(now?.let { it.seed to it.choices.size })
    BackHandler(enabled = now != null) { equalizer.finishTuning(keep = false) }

    // Movies and shows are tuned from the settings, where nothing plays, so they have a clip of their own.
    val hasSample = equalizer === VideoEqualizer
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sample = remember(equalizer) { EqualizerSample(context, equalizer, scope) }
    var sampleFailed by remember { mutableStateOf(false) }
    LaunchedEffect(now == null) { if (now == null) sample.stop() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(sample, lifecycle) {
        val watcher = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) sample.hold(true)
            if (event == Lifecycle.Event.ON_START) sample.hold(false)
        }
        lifecycle.addObserver(watcher)
        onDispose {
            lifecycle.removeObserver(watcher)
            // Rounds without a sound to judge make no sense: leaving the clip ends them.
            if (sample.isOn) equalizer.finishTuning(keep = false)
            sample.stop()
        }
    }

    if (now == null) {
        EqText(
            uiText("%1\$s You'll hear it two ways, A and B, eight times over, and pick what sounds better. It takes about a minute and works with any speaker or soundbar.", uiText(words.earIntro))
        )
        val heard = playing
        val ready = heard != null
        if (hasSample) StageSheetRow(
            title = uiText("Play the sample clip"),
            detail = when {
                sampleFailed -> uiText("The clip couldn't be played on this device")
                heard?.isPlaying == true -> uiText("20 seconds of a film, over and over until you finish. %1\$s will pause.", heard.title)
                else -> uiText("20 seconds of a film with talking, music and deep bass, over and over until you finish")
            },
            icon = Icons.Default.PlayArrow,
            modifier = Modifier.focusRequester(panel.start).then(panel.edge()),
            onClick = {
                sampleFailed = false
                equalizer.startTuning()
                sample.start {
                    sampleFailed = true
                    equalizer.finishTuning(keep = false)
                }
            }
        )
        if (!hasSample || ready) StageSheetRow(
            title = if (hasSample) uiText("Use what's playing") else if (ready) uiText("Start") else uiText(words.nothingTitle),
            detail = when {
                heard == null -> uiText(words.nothingDetail)
                heard.isPlaying -> uiText("Playing %1\$s", heard.title)
                else -> uiText(words.paused)
            },
            icon = Icons.Default.PlayArrow,
            modifier = (if (hasSample) Modifier else Modifier.focusRequester(panel.start)).then(panel.edge()),
            onClick = {
                if (heard != null) {
                    if (!heard.isPlaying) equalizer.resume()
                    equalizer.startTuning()
                }
            }
        )
        return
    }

    val round = now.round
    EqText(
        if (round != null) uiText("Round %1\$d of %2\$d. Move between A and B and listen to %3\$s. Press OK on the one that sounds better.", round.number, round.total, uiText(round.topic))
        else uiText("That's your sound. Move between the two to compare, then keep it if you like it."),
        color = StageInk
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
        if (round != null) {
            EarCard("A", listening == MusicEqListening.EAR_A, { equalizer.listenTo(MusicEqListening.EAR_A) },
                Modifier.weight(1f).focusRequester(panel.start).then(panel.edge())) { equalizer.choose(MusicEarChoice.A) }
            EarCard("B", listening == MusicEqListening.EAR_B, { equalizer.listenTo(MusicEqListening.EAR_B) },
                Modifier.weight(1f)) { equalizer.choose(MusicEarChoice.B) }
        } else {
            EarCard(uiText("New sound"), listening == MusicEqListening.EAR_RESULT, { equalizer.listenTo(MusicEqListening.EAR_RESULT) },
                Modifier.weight(1f).focusRequester(panel.start).then(panel.edge()), uiText("OK keeps it")) { equalizer.finishTuning(keep = true) }
            EarCard(uiText("Before"), listening == MusicEqListening.ORIGINAL, { equalizer.listenTo(MusicEqListening.ORIGINAL) },
                Modifier.weight(1f), uiText("OK goes back to it")) { equalizer.finishTuning(keep = false) }
        }
    }
    if (round != null) {
        StageSheetRow(
            title = uiText("They sound the same"),
            detail = null,
            modifier = panel.edge(),
            onClick = { equalizer.choose(MusicEarChoice.SAME) }
        )
    }
    if (now.choices.isNotEmpty()) {
        StageSheetRow(
            title = uiText("Go back one round"),
            detail = null,
            icon = Icons.Default.Refresh,
            modifier = panel.edge(),
            onClick = equalizer::previousRound
        )
    }
}

/** One of two sounds. It plays as soon as it has focus, so moving left and right is the comparison. */
@Composable
private fun EarCard(
    label: String,
    playing: Boolean,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "OK if this is better",
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .height(230.mpx)
            .stageRowSurface(focused, 26.mpx)
            .onFocusChanged {
                if (it.isFocused && !focused) onFocus()
                focused = it.isFocused
            }
            .clickable(onClick = onClick)
            .padding(20.mpx),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            color = if (focused) StageFocusInk else StageInk,
            fontSize = if (label.length == 1) 84.msp else 40.msp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Text(
            text = if (focused) uiText(hint) else if (playing) uiText("Playing now") else uiText("Move here to hear it"),
            color = if (focused) StageFocusInk.copy(alpha = 0.7f) else StageInk2,
            fontSize = 24.msp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ModelPanel(equalizer: EqualizerEngine, state: MusicEqState, panel: EqPanel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<MusicEqSearchResult?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var fetching by remember { mutableStateOf<String?>(null) }
    val applied = state.sound.correction
    panel.KeepFocus(applied?.name)

    LaunchedEffect(query) {
        found = null
        message = null
        if (query.trim().length < 2) return@LaunchedEffect
        delay(350)
        message = uiText(context, "Searching…")
        val result = MusicEqCatalog.search(context, query)
        found = result
        message = when {
            result.headphonesMissing -> uiText(context, "The headphone list couldn't be downloaded, so only speakers are shown.")
            result.models.isEmpty() -> uiText(context, "Nothing found. Try fewer words, or tune by ear instead.")
            else -> null
        }
    }

    MusicTextField(
        label = uiText("BRAND AND MODEL"),
        value = query,
        placeholder = uiText("For example Sennheiser HD 600"),
        onValueChange = { query = it.take(80) },
        modifier = Modifier.focusRequester(panel.start).then(panel.edge())
    )
    EqText(
        message ?: uiText("Ready-made corrections for thousands of headphones and about 1,100 speakers. Few soundbars have been measured, so tune by ear if yours isn't here. Typing is easier under Use my phone.")
    )
    if (applied != null) {
        StageSheetRow(
            title = applied.name,
            detail = uiText("In use · %1\$s · Press OK to remove it", applied.detail),
            icon = Icons.Default.Check,
            modifier = panel.edge(),
            onClick = { equalizer.settings.setCorrection(null) }
        )
    }
    found?.models?.forEach { model ->
        StageSheetRow(
            title = model.name,
            detail = if (fetching == model.key) uiText("Getting the correction…") else model.detail,
            modifier = panel.edge(),
            onClick = {
                if (fetching == null) {
                    fetching = model.key
                    scope.launch {
                        MusicEqCatalog.correction(model).fold(
                            onSuccess = {
                                equalizer.settings.setCorrection(it)
                                query = ""
                            },
                            onFailure = { message = uiText(context, "The correction for %1\$s couldn't be downloaded. Try again, or pick another result.", model.name) }
                        )
                        fetching = null
                    }
                }
            }
        )
    }
}

@Composable
private fun PresetPanel(equalizer: EqualizerEngine, state: MusicEqState, panel: EqPanel) {
    var sure by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(sure) {
        if (sure != null) {
            delay(4_000)
            sure = null
        }
    }
    panel.KeepFocus(state.saved.size)
    StageSheetRow(
        title = uiText("Save this sound"),
        detail = uiText("Give it a name of your own under Use my phone"),
        modifier = Modifier.focusRequester(panel.start).then(panel.edge()),
        onClick = { equalizer.settings.save() }
    )
    state.saved.forEach { saved ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalAlignment = Alignment.CenterVertically) {
            StageSheetRow(
                title = saved.name,
                detail = uiText("Saved sound"),
                icon = Icons.Default.Check.takeIf { saved.sound.sameSoundAs(state.sound) },
                modifier = Modifier.weight(1f).then(panel.edge()),
                onClick = { equalizer.settings.useSaved(saved.id) }
            )
            StagePill(
                icon = Icons.Default.Delete,
                label = if (sure == saved.id) uiText("Sure?") else uiText("Delete"),
                onClick = {
                    if (sure == saved.id) equalizer.settings.deleteSaved(saved.id) else sure = saved.id
                }
            )
        }
    }
    EqText(uiText("Presets change the sliders and leave your model's correction alone."))
    MusicEqPreset.of(equalizer.settings.owner).forEach { preset ->
        StageSheetRow(
            title = uiText(preset.label),
            detail = null,
            icon = Icons.Default.Check.takeIf { preset.bands == state.sound.bands },
            modifier = panel.edge(),
            onClick = { equalizer.settings.usePreset(preset) }
        )
    }
}

@Composable
private fun PhonePanel(equalizer: EqualizerEngine, panel: EqPanel) {
    val context = LocalContext.current
    val phone by MusicEqualizerPhone.state.collectAsState()
    StageSheetRow(
        title = if (phone.url == null) uiText("Show the code") else uiText("Close the phone page"),
        detail = phone.error ?: when {
            phone.connected -> uiText("Your phone is connected. Every change is heard here right away.")
            phone.url != null -> uiText("Point your phone's camera at the code. Phone and TV must be on the same network.")
            else -> uiText("Move the sliders, search for your model and name your sounds from your phone")
        },
        icon = Icons.Default.QrCode2,
        modifier = Modifier.focusRequester(panel.start).then(panel.edge()),
        onClick = { if (phone.url == null) MusicEqualizerPhone.start(context, equalizer) else MusicEqualizerPhone.stop() }
    )
    val url = phone.url ?: return
    val code = rememberPhoneQr(url)
    Row(
        Modifier.fillMaxWidth().padding(top = 20.mpx),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(36.mpx)
    ) {
        Box(
            Modifier.size(380.mpx).clip(RoundedCornerShape(24.mpx)).background(Color.White).padding(20.mpx),
            contentAlignment = Alignment.Center
        ) {
            if (code != null) Image(code.asImageBitmap(), contentDescription = uiText("Code for the phone page"), modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f)) {
            Text(text = uiText("Or type this address"), color = StageInk2, fontSize = 25.msp)
            Spacer(Modifier.height(8.mpx))
            Text(text = url, color = StageInk, fontSize = 27.msp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(18.mpx))
            Text(text = uiText("The page closes when you leave the equalizer on the TV."), color = StageInk2, fontSize = 25.msp, lineHeight = 35.msp)
        }
    }
}
