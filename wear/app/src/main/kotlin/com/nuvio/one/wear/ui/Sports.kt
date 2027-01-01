package com.nuvio.one.wear.ui

import android.graphics.BitmapFactory
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.nuvio.one.link.Game
import com.nuvio.one.link.GameNews
import com.nuvio.one.link.Moment
import com.nuvio.one.link.PanePick
import com.nuvio.one.link.Side
import com.nuvio.one.wear.EarService
import com.nuvio.one.wear.GameAlerts
import com.nuvio.one.wear.R
import com.nuvio.one.wear.link.Now
import com.nuvio.one.wear.link.Shelves
import com.nuvio.one.wear.link.Status
import com.nuvio.one.wear.sportsHub
import com.nuvio.one.wear.store
import com.nuvio.one.wear.tvLink
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Date

val LiveRed = Color(0xFFFF7A70)
private val Plain = Color(0xFF3A3D42)

/** "2 - 1", or "v" before it starts and while scores are hidden. */
fun Game.score(hide: Boolean) = if (hide || state == "pre" || sides.size != 2 || sides.any { it.score.isBlank() }) "v" else "${sides[0].score} - ${sides[1].score}"
fun Side.tint() = hex(color) ?: Plain
/** The end of today, and the first hours after midnight with it. */
fun tonight(): Long = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 4); set(Calendar.MINUTE, 0) }.timeInMillis
fun time(c: android.content.Context, at: Long): String = DateFormat.getTimeFormat(c).format(Date(at)).replace(" AM", "").replace(" PM", "")

/** A team's crest, with a light edge when it is dark. Its letter on its color until there is one. */
@Composable
fun Crest(s: Side, size: Dp, modifier: Modifier = Modifier, under: Color? = null) {
    val p = picture(s.art, CREST_PX, crest = true)
    val base = modifier.size(size).let { if (under != null) it.clip(CircleShape).background(under) else it }
    if (p == null) Box(base.clip(CircleShape).background(s.tint()).border(1.5.dp, Color.White.copy(alpha = .22f), CircleShape), Alignment.Center) {
        T(s.name.firstOrNull { it.isLetterOrDigit() }?.uppercase().orEmpty(), (size.value * .42f).sp, weight = FontWeight.Bold)
    } else Image(p, null, base.then(if (under != null) Modifier.padding(2.dp) else Modifier), contentScale = ContentScale.Fit)
}

/** Both teams' colors, one from each side. */
@Composable
fun Halves(g: Game, modifier: Modifier = Modifier) {
    val a = lerp(Color.Black, g.sides.getOrNull(0)?.tint() ?: Plain, .62f); val b = lerp(Color.Black, g.sides.getOrNull(1)?.tint() ?: Plain, .62f)
    Box(modifier.fillMaxSize().background(Brush.horizontalGradient(0f to a, .5f to Color(0xFF0A0A0B), 1f to b)))
}
/** How far the game is. */
@Composable
fun Track(done: Float) { val c = LocalLook.current.accent; Canvas(Modifier.fillMaxSize()) {
    val w = 4.5.dp.toPx(); val pad = w / 2 + 3.dp.toPx(); val box = Size(size.width - pad * 2, size.height - pad * 2); val st = Stroke(w, cap = StrokeCap.Round)
    drawArc(Color.White.copy(alpha = .2f), 130f, 280f, false, Offset(pad, pad), box, style = st)
    if (done > .004f) drawArc(c, 130f, 280f * done.coerceIn(0f, 1f), false, Offset(pad, pad), box, style = st)
} }

/** Crest, score or time, crest. An event without two teams shows its name. */
@Composable
fun Board(g: Game, hide: Boolean, modifier: Modifier = Modifier) {
    val k = LocalScale.current
    if (g.sides.size != 2) return T(g.title, (19 * k).sp, weight = FontWeight.Bold, lines = 3, modifier = modifier.width(170.s))
    Row(modifier.width(196.s), verticalAlignment = Alignment.CenterVertically) {
        @Composable fun team(s: Side) = Column(Modifier.width(56.s), horizontalAlignment = Alignment.CenterHorizontally) { Crest(s, 42.s); T(s.short.ifBlank { s.name }, (13 * k).sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 3.dp)) }
        team(g.sides[0])
        val t = if (g.state == "pre" && g.at > 0) time(LocalContext.current, g.at) else g.score(hide).let { if (it.length > 7) it.replace(" ", "") else it }
        T(t, ((if (t.length > 6 && g.state != "pre") 21 else if (t.length > 7) 20 else if (t.length > 5) 24 else 33) * k).sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
        team(g.sides[1])
    }
}
@Composable
private fun Small(g: Game, hide: Boolean) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (g.sides.size != 2) T(g.title, 16.sp, weight = FontWeight.Bold, lines = 2, modifier = Modifier.width(140.s))
    else { Crest(g.sides[0], 28.s); T(g.score(hide), (24 * LocalScale.current).sp, weight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp)); Crest(g.sides[1], 28.s) }
}

@Composable
fun starts(g: Game): String {
    val m = ((g.at - System.currentTimeMillis() + 59_999) / 60_000).toInt()
    return when { m <= 0 -> stringResource(R.string.starting_now); m < 60 -> stringResource(R.string.in_min, m); m < 12 * 60 -> stringResource(R.string.in_hours, m / 60, m % 60); else -> DateFormat.format("EEE d MMM", Date(g.at)).toString() }
}

@Composable
private fun BoxScope.Keys(bottom: Int = 31, content: @Composable () -> Unit) = Row(Modifier.align(Alignment.BottomCenter).padding(bottom = bottom.s), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { content() }
@Composable
private fun Wide(t: String, icon: ImageVector, bg: Color = LocalLook.current.accent, fg: Color = LocalLook.current.onAccent, tap: () -> Unit) =
    Row(Modifier.height(46.s).clip(RoundedCornerShape(23.s)).background(bg).clickable(role = Role.Button, onClick = tap).padding(horizontal = 14.s), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.s), tint = fg); T(t, (14 * LocalScale.current).sp, fg, FontWeight.SemiBold)
    }
@Composable
private fun Dot(label: String, icon: ImageVector, on: Boolean = false, tap: () -> Unit) =
    Box(Modifier.size(44.s).clip(CircleShape).background(if (on) Color.White else Button).clickable(role = Role.Button, onClick = tap).semantics { contentDescription = label }, Alignment.Center) { Icon(icon, null, Modifier.size(22.s), tint = if (on) Color(0xFF111111) else Color.White) }

@Composable
private fun GameLine(g: Game, on: Boolean, hide: Boolean, tap: () -> Unit) {
    val c = LocalContext.current; val bg = if (on) LocalLook.current.accent.copy(alpha = .3f) else Button
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xFF111111)).background(bg).clickable(role = Role.Button, onClick = tap).padding(start = 8.dp, end = 13.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val small = LocalScale.current < .92f; val d = if (small) 25.dp else 28.dp
        if (g.sides.size == 2) Row(horizontalArrangement = Arrangement.spacedBy(if (small) (-7).dp else 0.dp)) { Crest(g.sides[0], d); Crest(g.sides[1], d) }
        else Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = .12f)), Alignment.Center) { Icon(Ic.ball, null, Modifier.size(22.dp), tint = Color.White) }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            T(if (g.sides.size == 2) "${g.sides[0].short} ${g.score(hide).let { if (small && it.length > 1) it.replace(" ", "") else it }} ${g.sides[1].short}" else g.title, if (small && g.score(hide).length > 7) 12.5.sp else 14.sp, weight = FontWeight.SemiBold, align = TextAlign.Start)
            val live = stringResource(R.string.live); val tv = stringResource(R.string.on_your_tv); val clock = if (hide && g.state != "pre") if (g.state == "live") live else stringResource(R.string.finished) else g.clock.ifBlank { live }
            Text(buildAnnotatedString {
                if (on) { append(tv); if (!hide) append(", $clock") }
                else when (g.state) {
                    "live" -> { withStyle(SpanStyle(LiveRed)) { append(clock) }; if (g.channel.isNotBlank()) append(", " + g.channel) }
                    "pre" -> { append(time(c, g.at)); append(", " + g.channel.ifBlank { g.league }) }
                    else -> append("$clock, ${g.league}")
                }
            }, color = Muted, fontSize = 12.5.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

/** The page next to Continue Watching. */
@Composable
fun SportsScreen(now: Now, nav: Nav) {
    DisposableEffect(Unit) { sportsHub.hold(); onDispose { sportsHub.release() } }
    val games by sportsHub.games.collectAsState(); val here by sportsHub.here.collectAsState()
    var hide by remember { mutableStateOf(store.hideScores) }; var quiet by remember { mutableStateOf(store.noSpoilers) }
    val c = LocalContext.current; val may = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(games.any { it.mine }) { if (games.any { it.mine } && !store.askedNotify && !GameAlerts.canNotify(c) && android.os.Build.VERSION.SDK_INT >= 33) { store.askedNotify = true; may.launch(android.Manifest.permission.POST_NOTIFICATIONS) } }
    val none by sportsHub.none.collectAsState()
    if (games.isEmpty()) return if (here == false || none) Message(Ic.ball, stringResource(R.string.no_games), stringResource(R.string.no_games_about), stringResource(R.string.again) to { sportsHub.refresh() }) else Busy(stringResource(R.string.loading_games))
    val s = remember(games) { Shelves(games, tonight()) }; val tv = now.tv?.play?.game?.id
    LaunchedEffect(s) { Drawn.warm((s.mine + s.live + s.later + s.done).take(100).flatMap { g -> g.sides.map { it.art } }.distinct()) }
    val show: ScalingLazyListScope.(Int, List<Game>) -> Unit = { name, l -> if (l.isNotEmpty()) { item { Heading(stringResource(name)) }; items(l.size, { l[it].id }) { n -> GameLine(l[n], l[n].id == tv, hide) { nav.game(l[n].id) } } } }
    Lines {
        if (games.none { it.mine }) { item { Heading(stringResource(R.string.my_teams)) }; item { T(stringResource(R.string.no_teams), 13.sp, Muted, lines = 5, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) } }
        show(R.string.my_teams, s.mine); show(R.string.live_now, s.live); show(R.string.later_today, s.later); show(R.string.finished, s.done)
        item { Spacer(Modifier.height(4.dp)) }
        item { Line(stringResource(if (hide) R.string.show_scores else R.string.hide_scores), stringResource(R.string.on_this_watch), icon = Ic.eye) { hide = !hide; store.hideScores = hide } }
        item { Line(stringResource(R.string.no_spoilers), stringResource(if (quiet) R.string.no_spoilers_on else R.string.no_spoilers_off), icon = if (quiet) Ic.check else Ic.bell) { quiet = !quiet; store.noSpoilers = quiet } }
    }
}

@Composable
fun GameScreen(id: String, now: Now, nav: Nav) {
    DisposableEffect(Unit) { sportsHub.hold(); onDispose { sportsHub.release() } }
    val games by sportsHub.games.collectAsState(); val all by sportsHub.info.collectAsState()
    val g = games.firstOrNull { it.id == id } ?: return Message(Ic.ball, stringResource(R.string.game_gone), main = stringResource(R.string.ok) to nav.back)
    LaunchedEffect(id, g.sides.map { it.score }, g.state) { sportsHub.open(id) }
    val i = all[id]; val hide = store.hideScores; val on = now.tv?.play?.game?.id == id
    var alerts by remember(g) { mutableStateOf(sportsHub.alertsOn(g)) }
    val said = stringResource(R.string.tv_off); val lit = stringResource(R.string.alerts_on); val unlit = stringResource(R.string.alerts_off); val set = stringResource(R.string.reminder_set); val unset = stringResource(R.string.reminder_off)
    val tv = { act: String -> if (now.status == Status.ON && sportsHub.onTv(id, act)) true else { nav.say(said); false } }
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    ScreenScaffold(scrollState = state) {
        ScalingLazyColumn(Modifier.fillMaxSize(), state, contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 9.dp, end = 9.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(5.dp), autoCentering = null) {
            item {
                val screen = androidx.compose.ui.platform.LocalConfiguration.current
                Box(Modifier.requiredWidth(screen.screenWidthDp.dp).height(screen.screenHeightDp.dp)) {
                    Halves(g); Track(if (g.state == "live") g.done else 0f)
                    Column(Modifier.align(Alignment.Center).offset(y = (-15).s), horizontalAlignment = Alignment.CenterHorizontally) {
                        Board(g, hide)
                        val first = when (g.state) { "live" -> if (hide) stringResource(R.string.live) else g.clock.ifBlank { stringResource(R.string.live) }; "pre" -> starts(g); else -> if (hide) stringResource(R.string.finished) else g.clock.ifBlank { stringResource(R.string.finished) } }
                        T("$first, ${g.league}", (12.5f * LocalScale.current).sp, Color(0xFFD8DBDE), modifier = Modifier.width(172.s).padding(top = 4.dp))
                    }
                    Keys(26) {
                        when (g.state) {
                            "live" -> {
                                if (on) Wide(stringResource(R.string.on_tv_short), Ic.check) { nav.page(NOW) } else if (g.channel.isNotBlank()) Wide(stringResource(R.string.watch), Ic.tv) { if (tv("watch")) nav.page(NOW) }
                                Dot(stringResource(R.string.score_alerts), Ic.bell, alerts) { alerts = !alerts; sportsHub.setAlerts(g, alerts); nav.say(if (alerts) lit else unlit) }
                            }
                            "pre" -> Wide(stringResource(if (g.remind) R.string.reminder_set else R.string.remind_me), if (g.remind) Ic.check else Ic.bell, if (g.remind) Color.White else LocalLook.current.accent, if (g.remind) Color(0xFF111111) else LocalLook.current.onAccent) {
                                sportsHub.act(g, if (g.remind) "unremind" else "remind"); nav.say(if (g.remind) unset else set) }
                            else -> Wide(stringResource(R.string.highlights), Ic.tv) { tv("clips") }
                        }
                    }
                }
            }
            if (g.state == "pre") {
                item { Line(stringResource(R.string.switch_tv), stringResource(if (g.switch) R.string.on else R.string.when_starts), on = g.switch, icon = if (g.switch) Ic.check else Ic.swap) { sportsHub.act(g, if (g.switch) "unswitch" else "switch") } }
                if (i != null && i.form.isNotEmpty()) { item { Heading(stringResource(R.string.last_five)) }; items(i.form.size) { n -> Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 3.dp), Arrangement.SpaceBetween) { T(i.form[n].name, 13.5.sp, Muted, align = TextAlign.Start, modifier = Modifier.weight(1f)); T(i.form[n].value, 13.5.sp, weight = FontWeight.SemiBold) } } }
            } else if (hide) item { T(stringResource(R.string.hidden_about), 13.sp, Muted, lines = 4, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }
            else if (i != null) {
                if (i.events.isNotEmpty()) { item { Heading(stringResource(R.string.events)) }; items(i.events.size) { Happened(i.events[it], g) } }
                if (i.stats.isNotEmpty()) { item { Heading(stringResource(R.string.stats)) }; items(i.stats.size) { Numbers(i.stats[it], g) } }
                if (i.loading && i.events.isEmpty() && i.stats.isEmpty()) item { T(stringResource(R.string.loading), 13.sp, Muted, modifier = Modifier.padding(8.dp)) }
            }
            if (g.state == "live" && g.channel.isNotBlank()) {
                item { Line(stringResource(R.string.listen), stringResource(R.string.listen_about), icon = Ic.ear) { nav.open(Screen.LISTEN) } }
                if (!on) item { Line(stringResource(R.string.multi_add), stringResource(R.string.multi_about), icon = Ic.grid) { if (tv("multi")) nav.open(Screen.MULTI) } }
            }
            if (!hide && i != null && i.rows.isNotEmpty()) item { Line(stringResource(R.string.table), if (i.now) stringResource(R.string.with_score) else i.table, icon = Ic.table) { nav.open(Screen.TABLE) } }
        }
    }
}

@Composable
private fun Happened(m: Moment, g: Game) {
    val what = when (m.kind) { "goal" -> stringResource(R.string.goal_by, m.text); "yellow" -> stringResource(R.string.yellow_by, m.text); "red" -> stringResource(R.string.red_by, m.text); "sub" -> stringResource(R.string.on_by, m.text); else -> m.text }
    val sub = listOf(g.sides.getOrNull(m.side)?.name.orEmpty(), m.sub).filter { it.isNotBlank() }.joinToString(", ")
    if (m.kind == "break") return T(m.text, 12.5.sp, Muted, modifier = Modifier.fillMaxWidth().padding(5.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp)) {
        T(m.clock, 13.sp, Muted, FontWeight.SemiBold, align = TextAlign.End, modifier = Modifier.width(38.dp)); Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) { T(what, 13.5.sp, lines = 3, align = TextAlign.Start); if (sub.isNotBlank()) T(sub, 12.5.sp, Muted, lines = 2, align = TextAlign.Start) }
    }
}
@Composable
private fun Numbers(s: com.nuvio.one.link.Stat, g: Game) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { T(s.a, 13.sp, weight = FontWeight.SemiBold); T(s.name, 13.sp, Muted, modifier = Modifier.weight(1f)); T(s.b, 13.sp, weight = FontWeight.SemiBold) }
    if (s.share >= 0f) Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(6.dp), Arrangement.spacedBy(3.dp)) {
        for ((n, w) in listOf(0 to s.share, 1 to 1 - s.share)) Box(Modifier.weight(w.coerceIn(.02f, .98f)).fillMaxHeight().clip(CircleShape).background(g.sides.getOrNull(n)?.tint() ?: Plain).border(1.dp, Color.White.copy(alpha = .28f), CircleShape))
    }
}

@Composable
fun TableScreen(id: String, nav: Nav) {
    val all by sportsHub.info.collectAsState(); val i = all[id]
    if (i == null || i.rows.isEmpty()) return Busy(stringResource(R.string.loading))
    val none = Side("")
    Lines {
        item { Heading(i.table) }
        item { TableRow("#", none, stringResource(R.string.team), stringResource(R.string.played), i.points, false, true) }
        items(i.rows.size) { n -> val r = i.rows[n]; TableRow(r.pos, Side(r.name, art = r.art, color = r.color), r.name, r.played, r.points, r.mine, false) }
    }
}
@Composable
private fun TableRow(pos: String, s: Side, name: String, played: String, points: String, me: Boolean, head: Boolean) {
    val c = if (head) Muted else Color.White; val z = if (head) 12.sp else 13.sp; val w = if (me) FontWeight.SemiBold else FontWeight.Normal; val small = LocalScale.current < .92f
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp).clip(CircleShape).background(if (me) Color(0xFF2D3034) else Color.Transparent)
        .padding(horizontal = if (small) 7.dp else 11.dp, vertical = 3.dp), Arrangement.spacedBy(if (small) 4.dp else 5.dp), Alignment.CenterVertically) {
        T(pos, z, c, w, modifier = Modifier.width(18.dp)); if (head) Spacer(Modifier.width(20.dp)) else Crest(s, 20.dp)
        T(name, if (small && name.length > 12) 10.sp else if (small || name.length > 12) 12.sp else z, c, w, lines = 2, align = TextAlign.Start, modifier = Modifier.weight(1f)); T(played, z, c, w, align = TextAlign.End, modifier = Modifier.width(20.dp)); T(points, z, c, FontWeight.Bold, align = TextAlign.End, modifier = Modifier.width(27.dp))
    }
}

/** Over everything: a score, the end, or a game about to start. */
@Composable
fun NewsScreen(n: GameNews, now: Now, nav: Nav, close: () -> Unit) {
    val g = n.game; val c = LocalContext.current; val k = LocalScale.current; val haptic = LocalHapticFeedback.current
    val gone = stringResource(R.string.tv_off)
    LaunchedEffect(n) { GameAlerts.clear(c, g.id); repeat(3) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); delay(160) } }
    val watch = { if (now.status == Status.ON && sportsHub.onTv(g.id, "watch")) { close(); nav.page(NOW) } else nav.say(gone) }
    val x = @Composable { Dot(stringResource(R.string.close), Ic.x) { close() } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (n.kind == "soon") {
            Halves(g); Track(0f)
            Column(Modifier.align(Alignment.Center).offset(y = (-24).s), horizontalAlignment = Alignment.CenterHorizontally) {
                Board(g, false); val m = ((g.at - System.currentTimeMillis() + 59_999) / 60_000).toInt()
                T(if (m <= 0) stringResource(R.string.starting_now) else stringResource(R.string.starts_in, m), (12.5f * k).sp, Color(0xFFD8DBDE), modifier = Modifier.padding(top = 3.dp)); if (g.channel.isNotBlank()) T(g.channel, (12.5f * k).sp, Color(0xFFD8DBDE), modifier = Modifier.width(160.s))
            }
        } else {
            val s = g.sides.getOrNull(n.side) ?: g.sides.firstOrNull() ?: Side(g.title)
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(lerp(s.tint(), Color.Black, .08f), lerp(Color.Black, s.tint(), .45f)))))
            Canvas(Modifier.fillMaxSize()) { drawCircle(Color.White.copy(alpha = .85f), size.minDimension / 2 - 6.dp.toPx(), style = Stroke(4.dp.toPx())) }
            Column(Modifier.align(Alignment.Center).offset(y = (-22).s).width(176.s), horizontalAlignment = Alignment.CenterHorizontally) {
                Crest(s, 44.s); T(GameAlerts.title(c, n), (20 * k).sp, weight = FontWeight.Bold, lines = 2, modifier = Modifier.padding(top = 3.dp)); T(GameAlerts.line(g), (16 * k).sp, weight = FontWeight.SemiBold); if (n.text.isNotBlank()) T(n.text, (12.5f * k).sp)
            }
        }
        Keys(24) { if (n.kind != "final" && (g.channel.isNotBlank() || n.kind == "goal")) if (n.kind == "soon") Wide(stringResource(R.string.watch), Ic.tv, tap = watch) else Wide(stringResource(R.string.watch), Ic.tv, Color.White, Color(0xFF111111), watch); x() }
    }
}

/** Only the sound, on earbuds. */
@Composable
fun ListenScreen(id: String, nav: Nav) {
    val c = LocalContext.current; val games by sportsHub.games.collectAsState(); val ear by EarService.now.collectAsState()
    val g = games.firstOrNull { it.id == id } ?: return Message(Ic.ball, stringResource(R.string.game_gone), main = stringResource(R.string.ok) to nav.back)
    DisposableEffect(Unit) { sportsHub.hold(); onDispose { sportsHub.release() } }
    var buds by remember { mutableStateOf(EarService.hasEarbuds(c)) }
    LaunchedEffect(buds) { while (!buds) { delay(1_000); buds = EarService.hasEarbuds(c) }; if (ear?.game != id) EarService.start(c, id) }
    if (!buds) return Message(Ic.ear, stringResource(R.string.connect_earbuds), stringResource(R.string.connect_earbuds_about), stringResource(R.string.bluetooth) to {
        runCatching { c.startActivity(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }; Unit })
    val how = ear?.takeIf { it.game == id }?.how ?: "starting"; val playing = how == "on" || how == "starting"
    Box(Modifier.fillMaxSize()) {
        Halves(g)
        Column(Modifier.align(Alignment.TopCenter).padding(top = 42.s), horizontalAlignment = Alignment.CenterHorizontally) {
            Small(g, store.hideScores); T(listOf(if (store.hideScores || g.state != "live") stringResource(R.string.live) else g.clock.ifBlank { stringResource(R.string.live) }, g.channel).filter { it.isNotBlank() }.joinToString(", "), (12.5f * LocalScale.current).sp, Color(0xFFD8DBDE), modifier = Modifier.width(150.s).padding(top = 3.dp))
        }
        RoundKey(stringResource(if (playing) R.string.pause else R.string.play), 0, 26, 64, if (playing) Ic.pause else Ic.play, tone = Tone.ACCENT, iconSize = 28) { if (playing) EarService.end(c) else EarService.start(c, id) }
        T(stringResource(when (how) { "on" -> R.string.on_earbuds; "starting" -> R.string.starting_ear; "none" -> R.string.no_channel; "failed" -> R.string.ear_failed; else -> R.string.ear_paused }), (12.5f * LocalScale.current).sp, Color(0xFFD8DBDE), lines = 2,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 17.s).width(130.s))
    }
}

/** The games next to each other on the TV. The crown moves the sound. */
@Composable
fun MultiScreen(now: Now, nav: Nav) {
    val panes = now.tv?.panes.orEmpty(); var waited by remember { mutableStateOf(false) }
    LaunchedEffect(panes.isEmpty()) { if (panes.isEmpty()) { waited = false; delay(12_000); waited = true } }
    if (panes.isEmpty()) return if (waited) Message(Ic.grid, stringResource(R.string.multi_closed), main = stringResource(R.string.ok) to nav.back) else Busy(stringResource(R.string.multi_opening))
    var at by remember { mutableIntStateOf(panes.indexOfFirst { it.on }.coerceAtLeast(0)) }; var turned by remember { mutableLongStateOf(0L) }
    val real = panes.indexOfFirst { it.on }
    LaunchedEffect(real, turned) { if (turned > 0) delay(2_500); if (real >= 0) at = real }
    fun go(n: Int) { val t = n.coerceIn(0, panes.lastIndex); if (t != at) { at = t; turned = System.nanoTime(); tvLink.send(PanePick(t)) } }
    Box(Modifier.fillMaxSize().crown { go(at + it) }) {
        T(stringResource(R.string.on_your_tv), (14 * LocalScale.current).sp, weight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.TopCenter).padding(top = 31.s))
        Column(Modifier.align(Alignment.TopCenter).padding(top = 58.s).width(162.s), Arrangement.spacedBy(6.s)) {
            panes.withIndex().chunked(if (panes.size == 2) 1 else 2).forEach { row -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.s)) {
                row.forEach { (n, p) ->
                    val shape = RoundedCornerShape(11.dp)
                    Box(Modifier.weight(1f).height(47.s).clip(shape).background(Button).let { if (n == at) it.border(2.5.dp, Color.White, shape) else it }.clickable(role = Role.Button) { go(n) }.semantics { contentDescription = p.title }, Alignment.Center) {
                        val g = p.game
                        if (g != null && g.sides.size == 2) { Halves(g); Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { Crest(g.sides[0], 22.s); Crest(g.sides[1], 22.s) } }
                        else T(p.title, (12 * LocalScale.current).sp, weight = FontWeight.SemiBold, lines = 2, modifier = Modifier.padding(4.dp))
                    }
                }
            } }
        }
        Keys(18) { Wide(stringResource(R.string.full_screen), Ic.tv) { tvLink.send(PanePick(at, true)); nav.page(NOW) } }
    }
}

/** What Now Playing shows in place of the channel's picture while it is a game. */
@Composable
fun BoxScope.GameNow(g: Game, channel: String, nav: Nav) {
    Halves(g); Track(g.done)
    Column(Modifier.align(Alignment.TopCenter).padding(top = 30.s).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { nav.game(g.id) }.padding(horizontal = 6.dp, vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Small(g, store.hideScores)
        T(listOf(if (store.hideScores) stringResource(R.string.live) else g.clock.ifBlank { stringResource(R.string.live) }, channel).joinToString(", "), (12.5f * LocalScale.current).sp, Color(0xFFD8DBDE), modifier = Modifier.width(140.s).padding(top = 2.dp))
    }
}
