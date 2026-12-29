package com.nuvio.tv.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.data.local.AnimeSharpenLevel
import kotlinx.coroutines.delay

/** What Anime4K is doing to the video on screen, as the GPU reported it. */
data class AnimeShaderStatus(
    val upscaled: Boolean,
    val sharpen: AnimeSharpenLevel?,
    /** Running lighter than chosen because the GPU couldn't keep up. */
    val lowered: Boolean = false
) {
    /** The shaders were dropped because they were too slow or failed. */
    val isOff: Boolean get() = !upscaled && sharpen == null

    companion object {
        val TURNED_OFF = AnimeShaderStatus(upscaled = false, sharpen = null, lowered = true)

        /** [upscaled] is null when the GPU refused the shaders. */
        internal fun of(config: AnimeShaderConfig, upscaled: Boolean?, lowered: Boolean): AnimeShaderStatus =
            if (upscaled == null) TURNED_OFF
            else AnimeShaderStatus(upscaled = upscaled, sharpen = config.sharpen, lowered = lowered)
    }
}

private const val START_NOTE_MS = 6_000L
private val ShaderGold = Color(0xFFF2C14E)

/** A small gold line naming the shaders: for a few seconds when they start or change, and with the controls. */
@Composable
internal fun AnimeShaderBadge(
    status: AnimeShaderStatus?,
    controlsVisible: Boolean,
    canShowNote: Boolean,
    modifier: Modifier = Modifier
) {
    var shown by remember { mutableStateOf<AnimeShaderStatus?>(null) }
    var noted by remember { mutableStateOf<AnimeShaderStatus?>(null) }
    if (status != null) shown = status
    LaunchedEffect(status, canShowNote) {
        if (status == null || !canShowNote || noted == status) return@LaunchedEffect
        delay(START_NOTE_MS)
        noted = status
    }
    AnimatedVisibility(
        visible = status != null && (controlsVisible || (canShowNote && noted != status)),
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(150)),
        modifier = modifier
    ) {
        shown?.let {
            Text(
                text = animeShaderText(it),
                color = ShaderGold,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun animeShaderText(status: AnimeShaderStatus): String {
    if (status.isOff) return stringResource(R.string.anime_shader_note_off)
    val level = status.sharpen?.let {
        stringResource(
            when (it) {
                AnimeSharpenLevel.PERFORMANCE -> R.string.audio_exo_anime_level_performance
                AnimeSharpenLevel.BALANCED -> R.string.audio_exo_anime_level_balanced
                AnimeSharpenLevel.QUALITY -> R.string.audio_exo_anime_level_quality
            }
        )
    }
    val text = when {
        level == null -> stringResource(R.string.anime_shader_note_upscale)
        status.upscaled -> stringResource(R.string.anime_shader_note_both, level)
        else -> stringResource(R.string.anime_shader_note_sharpen, level)
    }
    return if (status.lowered) stringResource(R.string.anime_shader_note_lowered, text) else text
}
