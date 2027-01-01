package com.nuvio.tv.livetv.community

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.franchise.RoadLanguage
import com.nuvio.tv.franchise.ShareStatus
import com.nuvio.tv.livetv.studio.StudioButton
import com.nuvio.tv.livetv.studio.StudioDialog
import com.nuvio.tv.livetv.studio.StudioFocus
import com.nuvio.tv.livetv.studio.StudioHint
import com.nuvio.tv.livetv.studio.StudioIcon
import com.nuvio.tv.livetv.studio.StudioList
import com.nuvio.tv.livetv.studio.StudioRow
import com.nuvio.tv.livetv.studio.StudioTick
import com.nuvio.tv.livetv.studio.entersOn
import com.nuvio.tv.livetv.studio.minuteText
import com.nuvio.tv.livetv.studio.slotColor
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.LocalLiveSolidHighlight
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.livetv.ui.guideSurface
import com.nuvio.tv.ui.theme.NuvioTheme

/** One shared channel: what it is and what can be done with it, beside a day of it and everything it plays. */
@Composable
internal fun ColumnScope.ChannelPage(vm: CommunityViewModel, actions: CommunityActions, use24h: Boolean) {
    val s = vm.s
    val c = vm.card?.let { remember(it, vm.names) { vm.names.of(it) } } ?: return
    val pack = vm.pack?.let { remember(it, vm.names) { vm.names.of(it) } }
    val copy = vm.copyOf(c.id)
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
        Column(Modifier.width(290.dp).fillMaxHeight()) {
            LiveText(c.name, size = 32.sp, weight = FontWeight.Bold, maxLines = 3, lineHeight = 34.sp)
            LiveText(stringResource(R.string.community_by, c.by), Modifier.padding(top = 5.dp), color = NuvioTheme.colors.TextSecondary, size = 13.sp)
            LiveText(countWords(c.likes, c.adds), Modifier.padding(top = 5.dp), size = 14.sp, weight = FontWeight.SemiBold)
            LiveText(
                stringResource(if (c.shuffle) R.string.community_make_shuffled else R.string.community_make_ordered, makeupWords(c.shows, c.movies), pluralStringResource(R.plurals.community_videos, c.videos, numberText(c.videos))),
                Modifier.padding(top = 5.dp), size = 14.sp, maxLines = 3
            )
            StudioHint(stringResource(R.string.community_own_addons), Modifier.padding(top = 5.dp))
            Spacer(Modifier.height(11.dp))
            if (copy == null) Act(s, "add", R.string.community_add, Icons.Default.Add) { vm.openWindow(CommunityWindow.Add) }
            else {
                Act(s, "watch", R.string.community_watch, Icons.Default.PlayArrow) { actions.watch(copy) }
                Act(s, "edit", R.string.community_change_copy, Icons.Default.Edit) { actions.edit(copy) }
            }
            if (vm.canShare) {
                LikeRow(vm, c)
                Act(s, "report", R.string.community_report, Icons.Default.Flag) { vm.openWindow(if (vm.signedIn.value) CommunityWindow.Report else CommunityWindow.SignIn) }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            if (pack == null) {
                LiveText(stringResource(if (vm.packFailed) R.string.community_failed_line else R.string.community_still_loading), color = NuvioTheme.colors.TextSecondary, size = 14.sp, maxLines = 2)
                if (vm.packFailed) StudioButton(s, "retry", stringResource(R.string.community_retry), Modifier.padding(top = 10.dp)) { vm.loadPack() }
                return@Column
            }
            if (pack.slots.isNotEmpty()) {
                val picked = remember { FocusRequester() }
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).entersOn(picked), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    (0..6).forEach { d ->
                        val on = vm.day == d
                        StudioButton(
                            s, "day-$d", dayName(d), Modifier.weight(1f).then(if (on) Modifier.focusRequester(picked) else Modifier), on = on, compact = true, onFocus = { vm.day = d }
                        ) { vm.day = d }
                    }
                }
                DayStrip(pack, vm.day, use24h)
            }
            StudioList(s, pack.titles.indices.map { "t-$it" }, Modifier.fillMaxSize()) {
                itemsIndexed(pack.titles) { i, t ->
                    val slots = pack.slots.filter { it.title == i }
                    val words = ArrayList<String>(slots.size)
                    for (slot in slots) words += stringResource(R.string.community_when, dayWords(slot.days), minuteText(slot.atMinute, use24h))
                    StudioRow(
                        s, "t-$i", t.title, if (slots.isEmpty()) titleWords(t) else titleWords(t) + ". " + words.joinToString("; "),
                        value = if (slots.isEmpty()) stringResource(R.string.community_any_time) else null, lead = { ChannelPicture(t.imdb, t.title, Modifier.size(28.dp, 42.dp), corner = 4.dp, named = false) }
                    ) { slots.firstOrNull()?.let { if (vm.day !in it.days) vm.day = it.days.min() } }
                }
            }
        }
    }
}

@Composable
private fun Act(s: StudioFocus, id: String, label: Int, icon: ImageVector, onClick: () -> Unit) =
    StudioRow(s, id, stringResource(label), lead = { StudioIcon(icon, focusedTextColor(it)) }, onClick = onClick)

@Composable
private fun LikeRow(vm: CommunityViewModel, c: ChannelCard) {
    val place = remember { HeartPlace() }
    val liked = vm.isLiked(c.id)
    Box(Modifier.fillMaxWidth().onGloballyPositioned { place.card = it }) {
        StudioRow(vm.s, "like", stringResource(if (liked) R.string.community_liked else R.string.community_like), lead = { focused ->
            Box(Modifier.onGloballyPositioned { place.icon = it }.graphicsLayer { alpha = if (place.out) 0f else 1f }) {
                StudioIcon(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (liked && !(focused && LocalLiveSolidHighlight.current)) HeartRed else focusedTextColor(focused))
            }
        }) { vm.like(c.id, false, "like") }
        HeartBeat(vm, "like", place, inRow = true)
    }
}

/** The day from start to finish, side by side. */
@Composable
private fun DayStrip(pack: ChannelPack, day: Int, use24h: Boolean) {
    val parts = remember(pack, day) { dayParts(pack, day) }
    Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        parts.forEach { p ->
            val set = p.title != null
            Column(
                Modifier.weight(p.weight()).fillMaxHeight().clip(RoundedCornerShape(7.dp)).background(if (set) slotColor() else guideSurface()).padding(horizontal = 8.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.Center
            ) {
                LiveText(if (parts.size == 1 && !set) stringResource(R.string.community_all_day) else minuteText(p.from, use24h), color = if (set) Color.White else NuvioTheme.colors.TextPrimary, size = 12.sp, weight = FontWeight.Bold)
                val what = when {
                    p.title == null -> stringResource(if (pack.shuffle) R.string.community_mix else R.string.community_order)
                    else -> pack.titles.getOrNull(p.title)?.title ?: stringResource(R.string.community_a_movie)
                }
                LiveText(what, color = if (set) Color.White else NuvioTheme.colors.TextSecondary, size = 12.sp)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
}

// ------------------------------------------------------------------ windows

/** Under its button: every language something is written in, your own first. */
@Composable
private fun LanguageMenu(vm: CommunityViewModel) = androidx.compose.ui.window.Dialog(
    vm::closeWindow, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
) {
    val s = vm.s
    val mine = RoadLanguage.current
    val counts = vm.languages
    val codes = listOf(mine) + (counts.keys - mine).sortedBy(RoadLanguage::ownName)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f))) {
        com.nuvio.tv.ui.scale.SectionScaleHost(com.nuvio.tv.domain.model.SectionScales.LIVE_TV) {
            Column(Modifier.align(Alignment.TopEnd).padding(end = 38.dp, top = 62.dp, bottom = 30.dp).width(270.dp).clip(RoundedCornerShape(13.dp)).background(Color(0xFF18181B)).padding(9.dp)) {
                StudioList(s, listOf("l-") + codes.map { "l-$it" }) {
                    item("l-") { StudioRow(s, "l-", stringResource(R.string.community_all_languages), lead = { StudioTick(vm.only == null, it, round = true) }) { vm.pickLanguage(null) } }
                    items(codes.size, key = { codes[it] }) { i ->
                        val l = codes[i]
                        val name = RoadLanguage.ownName(l)
                        StudioRow(s, "l-$l", if (l == mine) stringResource(R.string.community_lang_yours, name) else name, value = numberText(counts[l] ?: 0), lead = { StudioTick(vm.only == l, it, round = true) }) { vm.pickLanguage(l) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CommunityWindows(vm: CommunityViewModel, actions: CommunityActions, use24h: Boolean) {
    val s = vm.s
    /** What the page says at its bottom is behind a window. */
    @Composable fun Said() { s.notice?.let { StudioHint(it, Modifier.padding(start = 10.dp, top = 8.dp)) } }
    when (val w = vm.window) {
        null -> Unit
        CommunityWindow.Add -> AddWindow(vm) { Said() }
        CommunityWindow.Report -> StudioDialog(stringResource(R.string.community_report_title), "", vm::closeWindow) {
            listOf(R.string.community_report_name, R.string.community_report_shows, R.string.community_report_ad).forEachIndexed { i, label -> StudioRow(s, "report-$i", stringResource(label)) { vm.report(i) } }
            StudioRow(s, "close", stringResource(R.string.community_cancel)) { vm.closeWindow() }
        }
        CommunityWindow.Language -> LanguageMenu(vm)
        CommunityWindow.Filters -> FiltersPanel(vm)
        CommunityWindow.SignIn -> StudioDialog(stringResource(R.string.community_signin_like), stringResource(R.string.community_signin_like_line), vm::closeWindow) {
            StudioRow(s, "signin-yes", stringResource(R.string.community_signin)) { vm.closeWindow(); actions.signIn() }
            StudioRow(s, "close", stringResource(R.string.community_not_now)) { vm.closeWindow() }
        }
        is CommunityWindow.Own -> vm.own(w.key)?.let { OwnWindow(vm, it, actions) { Said() } }
        is CommunityWindow.Stop -> vm.own(w.key)?.let { o ->
            StudioDialog(stringResource(R.string.community_stop_ask), stringResource(R.string.community_stop_line), vm::closeWindow) {
                StudioRow(s, "stop-no", stringResource(R.string.community_keep)) { vm.closeWindow() }
                StudioRow(s, "stop-yes", stringResource(R.string.community_stop)) { vm.stopSharing(o) }
                Said()
            }
        }
        is CommunityWindow.Picked -> ShareFrame(vm::closeWindow, w.card, makeupWords(w.card.shows, w.card.movies), use24h) {
            LiveText(stringResource(R.string.community_picked), size = 20.sp, weight = FontWeight.SemiBold, maxLines = 2)
            StudioHint(stringResource(R.string.community_picked_line, w.card.name), Modifier.padding(top = 6.dp, bottom = 14.dp), maxLines = 4)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioButton(s, "pick-see", stringResource(R.string.community_see)) { vm.seePick(w.card) }
                StudioButton(s, "close", stringResource(R.string.community_close)) { vm.closeWindow() }
            }
        }
    }
}

@Composable
private fun AddWindow(vm: CommunityViewModel, said: @Composable () -> Unit) {
    val s = vm.s
    var naming by remember { mutableStateOf(false) }
    val adding = vm.adding
    StudioDialog(stringResource(R.string.community_add_title), stringResource(R.string.community_add_line), vm::closeWindow) {
        StudioRow(s, "add-name", stringResource(R.string.community_name), value = vm.addName, opens = true) { if (adding == null) naming = true }
        Row(Modifier.padding(start = 10.dp, top = 10.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(s, "add-ok", if (adding == null) stringResource(R.string.community_add_yes) else stringResource(R.string.community_adding, adding.first, adding.second)) { vm.add() }
            StudioButton(s, "close", stringResource(R.string.community_cancel)) { vm.closeWindow() }
        }
        said()
    }
    if (naming) TextInputDialog(
        title = stringResource(R.string.community_name), initial = vm.addName, hint = stringResource(R.string.community_name), confirmLabel = stringResource(R.string.community_done),
        onDismiss = { naming = false; s.focusOn("add-name") },
        onConfirm = { v -> v.trim().take(ChannelPack.MAX_NAME).takeIf { it.isNotEmpty() }?.let { vm.addName = it }; naming = false; s.focusOn("add-name") }
    )
}

@Composable
private fun OwnWindow(vm: CommunityViewModel, o: OwnChannel, actions: CommunityActions, said: @Composable () -> Unit) {
    val s = vm.s
    val own = o.own
    val signedIn by vm.signedIn.collectAsState()
    val line = when (own?.status) {
        ShareStatus.WAITING -> stringResource(if (own.live) R.string.community_waiting_live else R.string.community_waiting_line)
        ShareStatus.DENIED -> own.reason.orEmpty()
        ShareStatus.LIVE -> countWords(own.likes, own.adds)
        null -> ""
    }
    val canShare = vm.canShare && o.def != null && (own == null && !o.unknown || own?.status == ShareStatus.DENIED || o.unknown && !signedIn)
    val canStop = own != null && (own.status != ShareStatus.DENIED || own.live || o.def == null)
    val first = if (canShare) 0 else if (o.def != null) 1 else if (canStop) 2 else 3
    fun id(n: Int, usual: String) = if (n == first) "own-first" else usual
    StudioDialog(o.name, line, vm::closeWindow) {
        val def = o.def
        if (canShare && def != null) StudioRow(s, id(0, "own-share"), stringResource(if (own == null) R.string.community_share else R.string.community_share_again)) { vm.closeWindow(); actions.share(def) }
        if (def != null) StudioRow(s, id(1, "own-edit"), stringResource(R.string.community_change), if (own?.status == ShareStatus.LIVE) stringResource(R.string.community_change_line) else null) { vm.closeWindow(); actions.edit(def) }
        if (canStop) StudioRow(s, id(2, "own-stop"), stringResource(R.string.community_stop)) { vm.openWindow(CommunityWindow.Stop(o.key)) }
        StudioRow(s, id(3, "close"), stringResource(R.string.community_close)) { vm.closeWindow() }
        said()
    }
}
