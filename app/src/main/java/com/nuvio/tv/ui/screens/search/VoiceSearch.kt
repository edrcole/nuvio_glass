package com.nuvio.tv.ui.screens.search

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/** Searching by voice. A TV without speech recognition (Fire TV) opens its own keyboard, where the remote's microphone writes. */
internal class VoiceSearch(private val context: Context, private val recognizer: SpeechRecognizer?) {
    var listening by mutableStateOf(false)
        private set
    /** How loud it is, 0 to 1. */
    var level by mutableStateOf(0f)
        private set
    var heard: (String) -> Unit = {}
    var keyboard: () -> Unit = {}
    var askForMicrophone: () -> Unit = {}

    init { recognizer?.setRecognitionListener(Listener()) }

    fun start() {
        if (recognizer == null) {
            keyboard()
            say(R.string.music_search_dictate_hint, Toast.LENGTH_LONG)
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) askForMicrophone()
        else listen()
    }

    fun microphone(allowed: Boolean) = if (allowed) listen() else say(R.string.search_voice_mic_permission)

    fun cancel() {
        runCatching { recognizer?.cancel() }
        stopped()
    }

    fun close() {
        recognizer?.setRecognitionListener(null)
        runCatching { recognizer?.destroy() }
    }

    private fun listen() {
        listening = true
        runCatching {
            recognizer?.cancel()
            recognizer?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            })
        }.onFailure { stopped(); say(R.string.search_voice_unavailable) }
    }

    private fun stopped() { listening = false; level = 0f }
    private fun say(text: Int, length: Int = Toast.LENGTH_SHORT) = Toast.makeText(context, context.getString(text), length).show()

    private inner class Listener : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        // From -2 (silence) to 10 (loud), as a rule.
        override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onError(error: Int) {
            stopped()
            Log.w("VoiceSearch", "Voice recognition error: $error")
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> say(R.string.search_voice_no_speech)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> Unit
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> say(R.string.search_voice_mic_permission)
                else -> say(R.string.search_voice_failed)
            }
        }
        override fun onResults(results: Bundle?) {
            stopped()
            val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().replace("\u200E", "").replace("\u200F", "").trim()
            if (words.isEmpty()) say(R.string.search_voice_no_speech) else heard(words)
        }
    }
}

@Composable
internal fun rememberVoiceSearch(onKeyboard: () -> Unit, onHeard: (String) -> Unit): VoiceSearch {
    val context = LocalContext.current
    val voice = remember(context) {
        VoiceSearch(context, if (SpeechRecognizer.isRecognitionAvailable(context)) runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull() else null)
    }
    val heard by rememberUpdatedState(onHeard)
    val keyboard by rememberUpdatedState(onKeyboard)
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { voice.microphone(it) }
    DisposableEffect(voice) {
        voice.heard = { heard(it) }
        voice.keyboard = { keyboard() }
        voice.askForMicrophone = { microphone.launch(Manifest.permission.RECORD_AUDIO) }
        onDispose { voice.close() }
    }
    return voice
}

/** Covers the page while it listens. */
@Composable
internal fun BoxScope.Listening(level: () -> Float) {
    val loud by animateFloatAsState(level(), tween(100), label = "voice")
    val ink = NuvioTheme.colors.TextPrimary
    Column(
        Modifier.matchParentSize().background(NuvioTheme.colors.Background.copy(alpha = 0.92f)),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically)
    ) {
        Box(
            Modifier.size(74.dp).drawBehind { drawCircle(ink.copy(alpha = 0.16f), size.minDimension / 2 * (1.12f + loud * 0.5f)) }.background(ink, CircleShape),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Default.Mic, null, Modifier.size(32.dp), tint = NuvioTheme.colors.Background) }
        Text(stringResource(R.string.search_listening), color = ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}
