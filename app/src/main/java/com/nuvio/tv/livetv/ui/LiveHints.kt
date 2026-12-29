package com.nuvio.tv.livetv.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/** One button on the remote and what it does right now. */
internal data class LiveHint(@StringRes val key: Int, @StringRes val does: Int)

/** What the buttons do in each place (the new layout). Only what is true at that moment is listed. */
internal object LiveHints {
    /** The guide, on a show. [playing]: a channel is in the preview. [okFull]: OK opens it full screen. */
    fun guide(
        past: Boolean, future: Boolean, canReplay: Boolean, okFull: Boolean, playing: Boolean,
        hasCatchup: Boolean, leftOpensGroups: Boolean, searching: Boolean
    ): List<LiveHint> = buildList {
        val away = past || future
        add(LiveHint(R.string.iptv_hint_key_ok, when {
            future || past && !canReplay -> R.string.iptv_hint_details
            past -> R.string.iptv_hint_watch
            okFull -> R.string.iptv_hint_full_screen
            else -> R.string.iptv_hint_watch
        }))
        if (away) {
            add(LiveHint(R.string.iptv_hint_key_back, R.string.iptv_hint_now))
            if (playing) add(LiveHint(R.string.iptv_hint_key_hold_back, R.string.iptv_hint_full_screen))
            add(LiveHint(R.string.iptv_hint_key_left_right, R.string.iptv_hint_other_shows))
            return@buildList
        }
        add(LiveHint(R.string.iptv_hint_key_hold_ok, R.string.iptv_hint_options))
        if (leftOpensGroups) add(LiveHint(R.string.iptv_hint_key_left, R.string.iptv_hint_groups))
        // Otherwise Back opens the groups, the same as Left.
        if (searching || !leftOpensGroups) add(LiveHint(R.string.iptv_hint_key_back,
            if (searching) R.string.iptv_hint_leave_search else R.string.iptv_hint_groups))
        if (playing) add(LiveHint(R.string.iptv_hint_key_hold_back, R.string.iptv_hint_full_screen))
        add(LiveHint(R.string.iptv_hint_key_hold_left, if (hasCatchup) R.string.iptv_hint_earlier else R.string.iptv_hint_side_buttons))
    }

    /** The group list, or the side buttons beside it. */
    fun groups(onStrip: Boolean): List<LiveHint> = if (onStrip) listOf(
        LiveHint(R.string.iptv_hint_key_ok, R.string.iptv_hint_open),
        LiveHint(R.string.iptv_hint_key_right, R.string.iptv_hint_groups),
        LiveHint(R.string.iptv_hint_key_back, R.string.iptv_hint_main_menu)
    ) else listOf(
        LiveHint(R.string.iptv_hint_key_left, R.string.iptv_hint_top),
        LiveHint(R.string.iptv_hint_key_hold_left, R.string.iptv_hint_side_buttons),
        LiveHint(R.string.iptv_hint_key_right, R.string.iptv_hint_close)
    )

    /** Full screen with just the info bar up. */
    fun info(recording: Boolean, archive: Boolean, canGoBack: Boolean, behind: Boolean, channelList: Boolean): List<LiveHint> = buildList {
        add(LiveHint(R.string.iptv_hint_key_ok, R.string.iptv_hint_controls))
        if (recording) add(LiveHint(R.string.iptv_hint_key_up, R.string.iptv_hint_seek_bar))
        else add(LiveHint(R.string.iptv_hint_key_up_down, R.string.iptv_hint_change_channel))
        if (archive || canGoBack && behind) {
            add(LiveHint(R.string.iptv_hint_key_left_right, R.string.iptv_hint_seek))
            return@buildList
        }
        add(LiveHint(R.string.iptv_hint_key_left, when {
            canGoBack -> R.string.iptv_hint_go_back
            channelList -> R.string.iptv_hint_channel_list
            else -> R.string.iptv_hint_guide
        }))
        add(LiveHint(R.string.iptv_hint_key_right, R.string.iptv_hint_backups))
        add(LiveHint(R.string.iptv_hint_key_hold_right, R.string.iptv_hint_previous))
    }

    /** Looking through channels while another one plays. */
    val browsing = listOf(
        LiveHint(R.string.iptv_hint_key_ok, R.string.iptv_hint_watch),
        LiveHint(R.string.iptv_hint_key_up_down, R.string.iptv_hint_other_channels),
        LiveHint(R.string.iptv_hint_key_back, R.string.iptv_hint_cancel)
    )

    /** Full screen with the buttons up. */
    fun controls(onSeekBar: Boolean, hasSeekBar: Boolean, paused: Boolean, hasRow: Boolean): List<LiveHint> = if (onSeekBar) listOf(
        LiveHint(R.string.iptv_hint_key_left_right, R.string.iptv_hint_seek),
        LiveHint(R.string.iptv_hint_key_ok, if (paused) R.string.iptv_hint_play else R.string.iptv_hint_pause),
        LiveHint(R.string.iptv_hint_key_down, R.string.iptv_hint_buttons)
    ) else listOfNotNull(
        LiveHint(R.string.iptv_hint_key_up, R.string.iptv_hint_seek_bar).takeIf { hasSeekBar },
        LiveHint(R.string.iptv_hint_key_down, R.string.iptv_hint_recent).takeIf { hasRow },
        LiveHint(R.string.iptv_hint_key_back, R.string.iptv_hint_close)
    )
}

/** The hints on one line. Any that don't fit are left out, never cut in half. */
@Composable
internal fun StageHints(hints: List<LiveHint>, modifier: Modifier = Modifier, small: Boolean = false) {
    if (hints.isEmpty()) return
    val color = NuvioTheme.colors.TextSecondary
    Layout(
        modifier = modifier,
        content = {
            hints.forEach { h ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiveText(
                        stringResource(h.key), size = if (small) 9.sp else 10.sp, weight = FontWeight.Bold, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.16f))
                            .padding(horizontal = if (small) 4.dp else 5.dp, vertical = 1.dp)
                    )
                    LiveText(stringResource(h.does), Modifier.padding(start = 4.dp), size = if (small) 10.sp else 11.sp, color = color)
                }
            }
        }
    ) { items, constraints ->
        val gap = (if (small) 8.dp else 12.dp).roundToPx()
        val placed = ArrayList<androidx.compose.ui.layout.Placeable>()
        var used = 0
        for (item in items) {
            val p = item.measure(Constraints())
            val next = used + (if (placed.isEmpty()) 0 else gap) + p.width
            if (next > constraints.maxWidth) break
            placed += p
            used = next
        }
        val height = placed.maxOfOrNull { it.height } ?: 0
        layout(used.coerceAtLeast(constraints.minWidth), height.coerceAtLeast(constraints.minHeight)) {
            var x = 0
            placed.forEach { it.placeRelative(x, (height - it.height) / 2); x += it.width + gap }
        }
    }
}

/** The show's poster at the left with everything else to its right; nothing changes without a poster. */
@Composable
internal fun PosterBeside(poster: (@Composable () -> Unit)?, content: @Composable () -> Unit) {
    Layout(content = {
        androidx.compose.foundation.layout.Box { content() }
        if (poster != null) androidx.compose.foundation.layout.Box(propagateMinConstraints = true) { poster() }
    }) { items, constraints ->
        val beside = items.size > 1
        val width = 84.dp.roundToPx()
        val height = width * 3 / 2
        val start = if (beside) width + 16.dp.roundToPx() else 0
        val body = items[0].measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (constraints.maxWidth - start).coerceAtLeast(0)))
        val art = if (beside) items[1].measure(Constraints.fixed(width, height)) else null
        val tall = maxOf(body.height, art?.height ?: 0)
        layout(constraints.maxWidth, tall) {
            art?.placeRelative(0, (tall - art.height) / 2)
            body.placeRelative(start, (tall - body.height) / 2)
        }
    }
}
