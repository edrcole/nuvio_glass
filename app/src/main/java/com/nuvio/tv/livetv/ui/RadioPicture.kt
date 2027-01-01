package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.transformations
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.player.RadioCovers
import com.nuvio.tv.livetv.player.RadioNow
import com.nuvio.tv.livetv.player.RadioSong
import com.nuvio.tv.livetv.player.RadioSound
import com.nuvio.tv.ui.util.BlurTransformation

/** In place of the black screen of a channel that has sound and no picture. Draws nothing for any other channel. */
@Composable
internal fun RadioPicture(player: Player?, channel: LiveChannel?, program: EpgProgram?, use24h: Boolean, modifier: Modifier) {
    if (player == null || channel == null) return
    val now by remember(player) { RadioSound.of(player) }.collectAsStateWithLifecycle()
    if (now.soundOnly) RadioCard(now, channel, program, use24h, modifier)
}

@Composable
internal fun RadioCard(now: RadioNow, channel: LiveChannel, program: EpgProgram?, use24h: Boolean, modifier: Modifier, find: suspend (RadioSong) -> String? = RadioCovers::find) {
    val song = now.song
    // The cover before stays until the next song's is known, so the picture doesn't blink.
    var cover by remember(channel.key) { mutableStateOf<String?>(null) }
    // Some stations send nothing, but their guide has the song as the show that is on.
    val wanted = song ?: program?.title?.let(RadioSound::parse)?.takeIf { it.artist.isNotEmpty() }
    LaunchedEffect(channel.key, wanted) { cover = wanted?.let { find(it) } }
    var broken by remember(cover) { mutableStateOf(false) }
    BoxWithConstraints(modifier.clipToBounds().background(Ground)) {
        val u = maxWidth / 1920
        val density = LocalDensity.current
        // Smaller text than this can't be read in the guide's preview.
        fun text(units: Int, least: Int) = with(density) { (u * units).toSp() }.let { if (it.value < least) androidx.compose.ui.unit.TextUnit(least.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp) else it }
        val small = u * 1920 < androidx.compose.ui.unit.Dp(480f)
        cover?.let { c ->
            val context = LocalContext.current
            AsyncImage(
                remember(c) { ImageRequest.Builder(context).data(c).size(160).transformations(BlurTransformation()).build() }, null,
                Modifier.fillMaxSize(), contentScale = ContentScale.Crop
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.58f)))
        }
        Row(Modifier.fillMaxSize().padding(start = u * (if (small) 90 else 190), end = u * (if (small) 60 else 150)), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(u * 520).clip(RoundedCornerShape(u * 28)).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                // Under the logo, for a channel that has none or whose logo doesn't load.
                if (cover == null || broken) Icon(Icons.Default.Radio, null, Modifier.size(u * 200), tint = Color.White.copy(alpha = if (channel.logo.isNullOrBlank() && channel.logoBackup.isNullOrBlank()) 0.7f else 0.12f))
                if (cover != null && !broken) AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { broken = true })
                else LogoPicture(channel.logo, channel.logoBackup, Modifier.fillMaxSize().padding(u * 50))
            }
            Spacer(Modifier.width(u * 90))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                if (song != null) {
                    if (!small) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 18)) {
                            if (cover != null) ChannelLogo(channel.logo, u * 64, backup = channel.logoBackup)
                            LiveText(channel.name, color = Color.White.copy(alpha = 0.78f), size = text(30, 11), weight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(u * 30))
                    }
                    LiveText(song.title, color = Color.White, size = text(84, 14), weight = FontWeight.Bold, maxLines = if (small) 2 else 3, lineHeight = text(92, 17))
                    if (song.artist.isNotEmpty()) LiveText(song.artist, Modifier.padding(top = u * 16), Color.White.copy(alpha = 0.8f), text(42, 11), maxLines = if (small) 1 else 2)
                } else {
                    LiveText(channel.name, color = Color.White, size = text(84, 14), weight = FontWeight.Bold, maxLines = 2, lineHeight = text(92, 17))
                    if (program != null) LiveText(program.title + ", " + formatRange(program.startMs, program.stopMs, use24h), Modifier.padding(top = u * 16), Color.White.copy(alpha = 0.8f), text(42, 11), maxLines = 2)
                }
            }
        }
    }
}

private val Ground = Color(0xFF14161C)
