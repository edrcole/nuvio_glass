package com.nuvio.tv.livetv.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.livetv.data.ChannelSlot
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.ui.GuideGlassEdge
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.focusedSecondaryTextColor
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.livetv.ui.guideSurface
import com.nuvio.tv.ui.theme.NuvioTheme

@Composable
private fun DayButtons(s: ChannelStudioState, enabled: Boolean) {
    val picked = remember { FocusRequester() }
    Row(
        Modifier.padding(bottom = 10.dp).entersOn(picked),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        DAY_SHORT.forEachIndexed { i, label ->
            val on = s.day == i
            StudioButton(
                s, "day-$i", label,
                Modifier.widthIn(min = 54.dp).then(if (on) Modifier.focusRequester(picked) else Modifier),
                idle = if (on) slotColor() else guideSurface(),
                idleText = if (on) Color.White else NuvioTheme.colors.TextSecondary,
                enabled = enabled, onFocus = { s.day = i }, onClick = { s.day = i }
            )
        }
    }
}

@Composable
internal fun SlotsTab(s: ChannelStudioState, vm: ChannelStudioViewModel, use24h: Boolean) {
    val def = s.working()
    val editing = s.slot != null
    val plan by produceState<StudioDay?>(null, def, s.day) { value = vm.day(def, s.day) }
    val selected = s.slot?.id ?: s.focused?.takeIf { it.startsWith("sl-") }?.removePrefix("sl-")
    Column(Modifier.fillMaxSize()) {
        DayButtons(s, enabled = !editing)
        DayBar(s, def, plan, selected, use24h)
        when {
            s.choosingTitle -> StudioPanel(Modifier.fillMaxWidth().weight(1f)) { TitleChooser(s) }
            editing -> StudioPanel(Modifier.fillMaxWidth().weight(1f)) { SlotEditor(s, def, use24h) }
            else -> Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                SlotList(s, use24h, Modifier.weight(1f))
                // With a video open, the day is told under it instead.
                if (!s.watch.on) StudioPanel(Modifier.width(270.dp).fillMaxHeight()) {
                    DaySummary(s, vm, plan, def.plan.slots.firstOrNull { it.id == selected }, use24h)
                }
            }
        }
    }
}

/** The whole day on one bar: set times in the theme color, the any time mix in between. */
@Composable
private fun DayBar(s: ChannelStudioState, def: CustomChannelDef, plan: StudioDay?, selected: String?, use24h: Boolean) {
    val fontScale = LocalDensity.current.fontScale
    val late = def.plan.slots.filter { s.day in it.days }.mapNotNull { def.clashOf(it)?.second?.id }.toSet()
    val resting = slotColor()
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(10.dp)).background(guideSurface())
    ) {
        val day = plan ?: return@BoxWithConstraints
        val length = (day.endMs - day.startMs).toFloat()
        day.blocks.forEach { block ->
            val width = maxWidth * ((block.endMs - block.startMs) / length)
            val slotted = block.slotId != null
            val on = slotted && block.slotId == selected
            val shape = RoundedCornerShape(10.dp)
            val fromBefore = block.shows.first().startMs < day.startMs
            Box(
                Modifier.offset(x = maxWidth * ((block.startMs - day.startMs) / length))
                    .width((width - 2.dp).coerceAtLeast(1.dp)).fillMaxHeight()
                    .alpha(if (slotted && fromBefore) 0.6f else 1f)
                    .clip(shape)
                    .background(if (on) NuvioTheme.colors.Secondary else if (slotted) resting else Color.Transparent)
                    .border(
                        if (block.slotId in late) 2.dp else 1.dp,
                        if (block.slotId in late) NuvioTheme.colors.Warning else GuideGlassEdge, shape
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                if (width >= 48.dp * fontScale) LiveText(
                    block.slotId?.let { id -> def.plan.slots.firstOrNull { it.id == id }?.let { s.nameOf(it.what) } } ?: "Any time",
                    Modifier.padding(horizontal = 6.dp),
                    color = if (on) onAccent() else if (slotted) Color.White else NuvioTheme.colors.TextSecondary,
                    size = 12.sp, lineHeight = 14.sp, maxLines = 2,
                    weight = if (slotted) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)) {
        (0 until 8).forEach { i ->
            LiveText(
                minuteText(i * 180, use24h).let { if (use24h) it else it.replace(":00", "") },
                Modifier.weight(1f), color = NuvioTheme.colors.TextSecondary, size = 11.sp
            )
        }
    }
}

@Composable
private fun TimeLead(text: String, focused: Boolean) =
    LiveText(text, Modifier.widthIn(min = 66.dp), color = focusedSecondaryTextColor(focused), size = 14.sp)

@Composable
private fun SlotList(s: ChannelStudioState, use24h: Boolean, modifier: Modifier) {
    val def = s.def
    val slots = def.plan.slots.sortedWith(compareBy({ s.day !in it.days }, { it.atMinute }))
    StudioList(s, slots.map { "sl-${it.id}" } + "newslot", modifier.fillMaxHeight()) {
        items(slots, key = { it.id }) { slot ->
            val movie = !slot.what.startsWith("series:")
            val clash = def.clashOf(slot)
            StudioRow(
                s, "sl-${slot.id}", s.nameOf(slot.what),
                sub = "${daysText(slot.days)}, " +
                    (if (movie) "one movie" else "${slot.episodes} episode${if (slot.episodes == 1) "" else "s"}") +
                    ", about ${lengthText(def.slotLengthMs(slot))}",
                value = when {
                    s.day !in slot.days -> "Not on ${DAY_LONG[s.day]}"
                    clash?.second?.id == slot.id -> "Starts late"
                    else -> null
                },
                lead = { TimeLead(minuteText(slot.atMinute, use24h), it) }
            ) { s.editSlot(slot) }
        }
        if (slots.isEmpty()) item("empty") {
            StudioHint(
                "No time slots yet, so your shows and movies play all day. Add one to put something on at a set time.",
                Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
        item("newslot") {
            StudioRow(s, "newslot", "Add a time slot", lead = {
                Box(Modifier.widthIn(min = 66.dp)) { StudioIcon(Icons.Default.Add, focusedTextColor(it), 20.dp) }
            }) { s.newSlot() }
        }
    }
}

/** Beside the list: what plays in the highlighted slot, or the day at a glance. */
@Composable
internal fun ColumnScope.DaySummary(s: ChannelStudioState, vm: ChannelStudioViewModel, plan: StudioDay?, slot: ChannelSlot?, use24h: Boolean) {
    val def = s.def
    val day = if (slot != null && s.day !in slot.days && slot.days.isNotEmpty()) slot.days.min() else s.day
    val other by produceState<StudioDay?>(null, def, day, s.day) { value = if (day == s.day) null else vm.day(def, day) }
    val shown = if (day == s.day) plan else other
    StudioHeading(if (slot != null) s.nameOf(slot.what) else DAY_LONG[day])
    StudioHint(
        if (slot != null) "What plays on ${DAY_LONG[day]}" else "The day at a glance",
        Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp), maxLines = 1
    )
    Column(Modifier.weight(1f).clip(RoundedCornerShape(0.dp))) {
        val current = shown ?: return@Column
        if (slot != null) {
            current.shows.filter { it.slotId == slot.id && it.startMs >= current.startMs }.take(6).forEach { show ->
                val entry = def.entries.getOrNull(show.index) ?: return@forEach
                SummaryLine(
                    formatClock(show.startMs, use24h),
                    if (entry.season != null) entry.title.ifBlank { "Episode ${entry.episode}" } else entry.parentTitle.ifBlank { entry.title },
                    if (entry.season != null) "S${entry.season} E${entry.episode}" else "Movie, ${lengthText(entry.durationMs)}"
                )
            }
        } else {
            current.blocks.filter { it.endMs - it.startMs > 15 * 60_000L }.take(6).forEach { block ->
                val planned = def.plan.slots.firstOrNull { it.id == block.slotId }
                SummaryLine(
                    formatClock(block.startMs, use24h),
                    planned?.let { s.nameOf(it.what) } ?: "Any time",
                    when {
                        planned == null -> "${if (def.shuffle) "Shuffled" else "In order"}, ${block.shows.size} video${if (block.shows.size == 1) "" else "s"}"
                        block.shows.first().startMs < current.startMs -> "Still on from the night before"
                        else -> "Until ${formatClock(block.endMs, use24h)}"
                    }
                )
            }
        }
    }
}

@Composable
private fun SummaryLine(time: String, title: String, sub: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LiveText(time, Modifier.widthIn(min = 62.dp), color = NuvioTheme.colors.TextSecondary, size = 13.sp)
        Column(Modifier.weight(1f)) {
            LiveText(title, size = 14.sp)
            StudioHint(sub, maxLines = 1)
        }
    }
}

@Composable
private fun ColumnScope.SlotEditor(s: ChannelStudioState, def: CustomChannelDef, use24h: Boolean) {
    val slot = s.slot ?: return
    val movies = slot.what == ChannelSlot.MOVIES
    val series = slot.what.startsWith("series:")
    val length = def.slotLengthMs(slot)
    val clash = def.clashOf(slot)
    StudioHeading(if (s.slotIsNew) "New time slot" else "Change time slot", Modifier.padding(bottom = 6.dp))
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).focusGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            StudioRow(s, "x-what", "Plays", value = if (slot.what.isBlank()) "Pick a title" else s.nameOf(slot.what), opens = true) {
                s.choosingTitle = true
                s.focusOn(if (slot.what.isBlank()) "w-find" else "w-${slot.what}")
            }
            StudioRow(s, "x-at", "Starts", value = minuteText(slot.atMinute, use24h), adjust = { step ->
                s.slot?.let { s.slot = it.copy(atMinute = Math.floorMod(it.atMinute + step * 15, DAY_MINUTES)) }
            })
            if (series) StudioRow(s, "x-eps", "Episodes", value = "${slot.episodes} (${lengthText(length)})", adjust = { step ->
                s.slot?.let { s.slot = it.copy(episodes = (it.episodes + step).coerceIn(1, ChannelSlot.MAX_EPISODES)) }
            })
            if (series || movies) {
                val flip = { s.slot?.let { s.slot = it.copy(shuffled = !it.shuffled) }; Unit }
                StudioRow(s, "x-order", "Order", value = if (slot.shuffled) "Shuffled" else "Next each time", onClick = flip)
            }
            val wait = { s.slot?.let { s.slot = it.copy(letFinish = !it.letFinish) }; Unit }
            StudioRow(
                s, "x-busy", "If a show is on", value = if (slot.letFinish) "Let it finish" else "Start on time",
                onClick = wait
            )
        }
        Column(Modifier.width(if (s.watch.on) 292.dp else 390.dp).verticalScroll(rememberScrollState())) {
            StudioHint("Days", Modifier.padding(bottom = 4.dp))
            Row(Modifier.fillMaxWidth().focusGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                DAY_SHORT.forEachIndexed { i, label ->
                    val on = i in slot.days
                    StudioItem(
                        s, "xd-$i", Modifier.weight(1f),
                        idle = if (on) slotColor() else guideSurface(),
                        idleText = if (on) Color.White else NuvioTheme.colors.TextSecondary, edge = true,
                        onClick = { s.toggleSlotDay(i) }
                    ) { _, text ->
                        LiveText(label, Modifier.padding(vertical = 8.dp), color = text, size = 12.sp, weight = FontWeight.SemiBold, align = TextAlign.Center)
                    }
                }
            }
            if (clash != null) Row(
                Modifier.padding(top = 8.dp).fillMaxWidth().clip(StudioButtonShape)
                    .background(NuvioTheme.colors.Warning.copy(alpha = 0.14f)).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioIcon(Icons.Default.Warning, NuvioTheme.colors.Warning)
                LiveText(
                    "${s.nameOf(clash.first.what)} runs past ${minuteText(clash.second.atMinute, use24h)}, so ${s.nameOf(clash.second.what)} will start late.",
                    color = NuvioTheme.colors.Warning, size = 12.sp, maxLines = 3
                )
            } else StudioHint(
                when {
                    slot.days.isEmpty() -> "Pick at least one day."
                    slot.what.isBlank() -> "Pick what plays."
                    else -> "Ends about ${minuteText(((slot.atMinute + length / 60_000L) % DAY_MINUTES).toInt(), use24h)}. Your any time titles carry on after that."
                },
                Modifier.padding(top = 8.dp)
            )
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).focusGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioButton(s, "x-save", if (s.slotIsNew) "Add" else "Done", Modifier.weight(1f), onClick = s::keepSlot)
                if (!s.slotIsNew) StudioButton(s, "x-del", "Remove", onClick = s::removeSlot)
                StudioButton(s, "x-no", "Cancel", onClick = { s.back() })
            }
        }
    }
}

@Composable
private fun ColumnScope.TitleChooser(s: ChannelStudioState) {
    val def = s.def
    val movies = def.entriesOf(ChannelSlot.MOVIES).size
    val options = listOfNotNull(ChannelSlot.MOVIES.takeIf { movies > 0 }) + def.titleKeys
    StudioHeading("What plays", Modifier.padding(bottom = 6.dp))
    StudioList(s, listOf("w-find") + options.map { "w-$it" }, Modifier.fillMaxWidth().weight(1f)) {
        item("find") {
            StudioRow(s, "w-find", "Search for a show or movie", opens = true, lead = {
                StudioIcon(Icons.Default.Search, focusedTextColor(it))
            }) { s.openSearch(forSlot = true) }
        }
        items(options, key = { it }) { what ->
            val entries = def.entriesOf(what)
            StudioRow(
                s, "w-$what", s.nameOf(what),
                when {
                    what == ChannelSlot.MOVIES -> if (movies == 1) "The one movie on this channel" else "Any of the $movies movies on this channel"
                    what.startsWith("movie:") -> "Movie, ${lengthText(entries.sumOf { it.durationMs })}"
                    else -> "${entries.size} episode${if (entries.size == 1) "" else "s"}"
                },
                lead = { StudioTick(s.slot?.what == what, it, round = true) }
            ) { s.slotPlays(what) }
        }
    }
}

/** Everything that plays on a day, hour by hour. OK on a slot's show opens that slot. */
@Composable
internal fun PreviewTab(s: ChannelStudioState, vm: ChannelStudioViewModel, use24h: Boolean) {
    val def = s.def
    val plan by produceState<StudioDay?>(null, def, s.day) { value = vm.day(def, s.day) }
    Column(Modifier.fillMaxSize()) {
        DayButtons(s, enabled = true)
        val day = plan ?: return@Column
        if (day.shows.isEmpty()) StudioHint("Nothing plays yet. Add a show or movie first.", Modifier.padding(10.dp))
        StudioList(s, day.shows.indices.map { "pv-$it" }, Modifier.fillMaxWidth().weight(1f)) {
            itemsIndexed(day.shows, key = { i, _ -> i }) { i, show ->
                val entry = def.entries.getOrNull(show.index) ?: return@itemsIndexed
                val sub = listOfNotNull(
                    if (entry.season != null) "S${entry.season} E${entry.episode}" else "Movie",
                    entry.title.takeIf { it.isNotBlank() && it != entry.parentTitle },
                    "cut short for the time slot".takeIf { show.cut }
                ).joinToString(", ")
                StudioRow(
                    s, "pv-$i", entry.parentTitle.ifBlank { def.name }, sub,
                    value = if (show.slotId != null) "Time slot" else lengthText(show.durationMs),
                    lead = { focused ->
                        TimeLead(formatClock(show.startMs, use24h), focused)
                        Box(
                            Modifier.size(7.dp).clip(CircleShape).background(
                                if (show.slotId == null) Color.Transparent
                                else if (focused) focusedTextColor(true) else NuvioTheme.colors.Secondary
                            )
                        )
                    }
                ) {
                    if (show.slotId != null) { s.tab = StudioTab.SLOTS; s.focusOn("sl-${show.slotId}") }
                }
            }
        }
    }
}
