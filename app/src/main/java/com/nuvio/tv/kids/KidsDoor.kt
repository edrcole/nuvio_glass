package com.nuvio.tv.kids

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.youtube.YouTubeProgress
import kotlinx.coroutines.delay

/** What a kids profile may do with a page. */
internal enum class KidsPage {
    OPEN,
    /** Shows one title: its rating decides. */
    TITLE,
    /** Shows one road map: only an approved one. */
    ROAD,
    /** Behind the PIN. */
    PARENT,
    OFF
}

private val OPEN_PAGES = setOf("home", "search", "library", "catalog_see_all", "folder_detail", "experience_mode_selection", "layout_selection", "detail_child_idle")
private val PARENT_PAGES = setOf(
    "settings", "addon_manager", "catalog_order", "plugins", "layout_settings", "account", "manage_profiles", "auth_sign_in", "auth_qr_sign_in",
    "sync_code_generate", "sync_code_claim", "tmdb_settings", "theme_settings", "playback_settings", "about", "supporters_contributors",
    "licenses_attributions", "collections", "collection_editor", "live_tv_settings", "trakt", "franchise-manage", "profile_selection", "profile_stats"
)

private val PLAYER_PAGES = setOf("player", "live_tv", "live_tv_player", "live_tv_multiview")

/** A page that isn't named here is off, so a new one can't open by accident. */
internal fun kidsPage(route: String?, rules: KidsRules): KidsPage = when (val page = route.orEmpty().substringBefore('/').substringBefore('?')) {
    in OPEN_PAGES -> KidsPage.OPEN
    in PARENT_PAGES -> KidsPage.PARENT
    "detail", "stream", "player" -> KidsPage.TITLE
    "franchise" -> KidsPage.ROAD
    "live_tv", "live_tv_player", "live_tv_multiview" -> if (rules.live.isNotEmpty()) KidsPage.OPEN else KidsPage.OFF
    "youtube" -> if (rules.tube.isNotEmpty()) KidsPage.OPEN else KidsPage.OFF
    else -> if (page.isEmpty()) KidsPage.OPEN else KidsPage.OFF
}

/** Whether the menu shows [route] for the profile in use. */
internal fun kidsMenuShows(route: String, rules: KidsRules): Boolean = !rules.on || kidsPage(route, rules).let { it == KidsPage.OPEN || it == KidsPage.PARENT }

/** Every page of the app is registered through this, so none of them can be opened around the rules. */
internal fun NavGraphBuilder.kidsComposable(
    route: String, arguments: List<NamedNavArgument> = emptyList(), content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit
) = composable(route = route, arguments = arguments) { entry ->
    val rules by KidsProfiles.active.collectAsState()
    if (!rules.on) return@composable content(entry)
    // The time is up: whatever the page plays by itself ends with it. A player only waits.
    val over by KidsWatch.over.collectAsState()
    val kept = rememberSaveableStateHolder()
    if (over && route.substringBefore('/').substringBefore('?') !in PLAYER_PAGES && kidsPage(route, rules) != KidsPage.PARENT) Box(Modifier.fillMaxSize().background(Color.Black))
    else kept.SaveableStateProvider("page") { KidsDoor(route, entry, rules) { content(entry) } }
}

/** Back to the page before this one. */
internal val LocalKidsLeave = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

@Composable
private fun KidsDoor(route: String, entry: NavBackStackEntry, rules: KidsRules, content: @Composable () -> Unit) {
    val leave = LocalKidsLeave.current
    val page = kidsPage(route, rules)
    val parent by KidsProfiles.parentHere.collectAsState()
    if (page != KidsPage.PARENT) LaunchedEffect(Unit) { KidsProfiles.parent(false) }
    val arg = { name: String -> entry.arguments?.getString(name)?.takeIf { it.isNotBlank() && it != "null" } }
    when (page) {
        KidsPage.OPEN -> content()
        KidsPage.OFF -> KidsOff(leave)
        KidsPage.PARENT -> if (parent) content() else {
            Box(Modifier.fillMaxSize().background(Color.Black))
            KidsPinDialog(KidsProfiles.id, stringResource(R.string.kids_pin_settings), onDismiss = leave) { KidsProfiles.parent(true) }
        }
        KidsPage.ROAD -> if (arg("packId") in rules.roads) content() else KidsOff(leave)
        KidsPage.TITLE -> {
            val id = arg("contentId") ?: arg("itemId") ?: arg("videoId")
            // A OneTube video is checked by its channel when it is looked up.
            if (id != null && id.startsWith(YouTubeProgress.ID_PREFIX)) return content()
            KidsTitleDoor(
                id.orEmpty(), arg("contentType") ?: arg("itemType").orEmpty(), arg("contentName") ?: arg("title"), arg("poster"), rules, leave, content
            )
        }
    }
}

@Composable
private fun KidsTitleDoor(id: String, type: String, name: String?, poster: String?, rules: KidsRules, leave: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val once by KidsProfiles.once.collectAsState()
    val base = remember(id) { KidsRatings.baseOf(id) }
    var found by remember(id, type) { mutableStateOf<KidsRatings.Found?>(null) }
    val now = remember(rules, once) { KidsProfiles.picked(KidsRatings.aliases(id, type)) }
    LaunchedEffect(id, type) { if (!now) found = if (id.isEmpty()) KidsRatings.Found(null, false, emptySet()) else KidsRatings.of(context).find(id, type) }
    val f = found
    when {
        now -> content()
        f == null -> Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) { com.nuvio.tv.ui.components.LoadingIndicator() }
        remember(rules, once, f) { KidsProfiles.picked(f.ids) || (!f.failed && rules.allowsRating(f.rating)) } -> content()
        else -> KidsAsk(name, poster ?: base.takeIf { it.startsWith("tt") }?.let { "https://images.metahub.space/poster/medium/$it/img" }, f, base, leave)
    }
}

/** What a child sees when a title isn't among the chosen ratings. */
@Composable
private fun KidsAsk(name: String?, poster: String?, found: KidsRatings.Found, base: String, leave: () -> Unit) {
    val context = LocalContext.current
    val profile = KidsProfiles.id
    var pinFor by remember { mutableStateOf<(() -> Unit)?>(null) }
    val title = name ?: stringResource(R.string.kids_ask_this_title)
    val ids = (found.ids + base).filter { it.isNotEmpty() }.toSet()
    KidsAskBox(
        title = stringResource(R.string.kids_ask_title),
        text = when {
            found.failed -> stringResource(R.string.kids_ask_unknown, title)
            found.rating == null -> stringResource(R.string.kids_ask_unrated, title)
            else -> stringResource(R.string.kids_ask_rated, title, found.rating)
        },
        poster = poster, leave = leave,
        once = if (ids.isEmpty()) null else ({ pinFor = { KidsProfiles.allowOnce(ids) } }),
        always = if (ids.isEmpty()) null else ({ pinFor = { KidsProfiles.change(context, profile) { it.copy(titles = it.titles + (title to it.titles[title].orEmpty() + ids)) } } })
    )
    pinFor?.let { go -> KidsPinDialog(profile, title, onDismiss = { pinFor = null }) { pinFor = null; go() } }
}

@Composable
private fun KidsOff(leave: () -> Unit) = KidsAskBox(stringResource(R.string.kids_off_title), stringResource(R.string.kids_off_text), null, leave)

@Composable
internal fun KidsAskBox(title: String, text: String, poster: String?, leave: () -> Unit, once: (() -> Unit)? = null, always: (() -> Unit)? = null) {
    BackHandler(onBack = leave)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(2) { withFrameNanos { } }; runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xFF0D0D0F)), Alignment.Center) {
        Row(Modifier.width(450.dp).background(KidsLook.Card, RoundedCornerShape(20.dp)).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            if (poster != null) AsyncImage(
                poster, null, Modifier.size(112.dp, 168.dp).clip(RoundedCornerShape(10.dp)).background(KidsLook.Raised), contentScale = ContentScale.Crop
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(title, color = KidsLook.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(text, color = KidsLook.Soft, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(bottom = 6.dp))
                if (once != null) KidsRow(stringResource(R.string.kids_ask_once), stringResource(R.string.kids_ask_needs_pin), Modifier.focusRequester(first), raised = true, onClick = once)
                if (always != null) KidsRow(stringResource(R.string.kids_ask_always), stringResource(R.string.kids_ask_needs_pin), raised = true, onClick = always)
                KidsRow(stringResource(R.string.kids_ask_back), null, if (once == null) Modifier.focusRequester(first) else Modifier, raised = true, onClick = leave)
            }
        }
    }
}

internal object KidsLook {
    val Card = Color(0xFF18181B)
    val Raised = Color(0xFF26262B)
    val Text = Color(0xFFF3F3F3)
    val Soft = Color(0xFFBCBCC4)
    val On = Color(0xFF2F9E5B)
    val Badge = Color(0xFFFFCF4A)
    val BadgeText = Color(0xFF2B2000)
}

/** A line to press: white while it has the highlight. */
@Composable
internal fun KidsRow(
    text: String, note: String?, modifier: Modifier = Modifier, value: String? = null, raised: Boolean = false, marked: Boolean = false, onFocus: () -> Unit = {},
    start: (@Composable () -> Unit)? = null, end: (@Composable RowScope.(focused: Boolean) -> Unit)? = null, onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) Color(0xFF111111) else KidsLook.Text
    val soft = if (focused) Color(0xFF444444) else KidsLook.Soft
    Row(
        modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .background(if (focused) Color.White else if (raised || marked) KidsLook.Raised else Color.Transparent, RoundedCornerShape(11.dp))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .heightIn(min = 42.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        start?.invoke()
        Column(Modifier.weight(1f)) {
            Text(text, color = ink, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, color = soft, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (value != null) Text(value, color = soft, fontSize = 13.sp, maxLines = 1)
        end?.invoke(this, focused)
    }
}

@Composable
internal fun KidsButton(text: String, modifier: Modifier = Modifier, on: Boolean? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(99.dp)
    Row(
        modifier.onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color.White else if (on == true) Color(0xFF1F5C39) else Color(0xFF2A2A2F), shape)
            .border(1.5.dp, if (on == true) Color(0xFF4FBF7F) else Color.Transparent, shape)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick).padding(horizontal = 15.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { Text((if (on == true) "✓ " else "") + text, color = if (focused) Color(0xFF111111) else KidsLook.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

/** Asks for the PIN of kids profile [profile]; its recovery code works as well. */
@Composable
internal fun KidsPinDialog(profile: Int, title: String, onDismiss: () -> Unit, onRight: () -> Unit) {
    var note by remember { mutableStateOf<Int?>(null) }
    var wait by remember { mutableIntStateOf(KidsProfiles.waitSeconds(profile)) }
    var code by remember { mutableStateOf(false) }
    LaunchedEffect(wait) { if (wait > 0) { delay(1_000); wait = KidsProfiles.waitSeconds(profile) } }
    // Without a PIN there is nothing to ask for.
    if (KidsProfiles.rules(profile).pin.isEmpty()) {
        LaunchedEffect(Unit) { onRight() }
        return
    }
    fun check(entered: String): Boolean {
        if (KidsProfiles.check(profile, entered)) {
            onRight()
            return true
        }
        wait = KidsProfiles.waitSeconds(profile)
        note = R.string.kids_pin_wrong
        return false
    }
    if (code) {
        TextInputDialog(
            title = stringResource(note ?: R.string.kids_recovery_enter), initial = "", hint = "1234 5678 9012", confirmLabel = stringResource(R.string.iptv_settings_next), numeric = true,
            onDismiss = { code = false; note = null }, onConfirm = { check(it.filter(Char::isDigit)) }
        )
        return
    }
    KidsPinPad(
        title, if (wait > 0) pluralStringResource(R.plurals.kids_pin_wait, wait, wait) else stringResource(note ?: R.string.kids_pin_enter), enabled = wait == 0,
        other = stringResource(R.string.kids_recovery_use) to { note = null; code = true }, onDismiss = onDismiss
    ) { check(it) }
}

/** Chooses a new PIN: entered twice. */
@Composable
internal fun KidsNewPinDialog(onDismiss: () -> Unit, onChosen: (String) -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var differs by remember { mutableStateOf(false) }
    KidsPinPad(
        stringResource(if (first == null) R.string.kids_pin_new else R.string.kids_pin_again),
        stringResource(if (differs) R.string.kids_pin_differs else R.string.kids_pin_new_note), onDismiss = onDismiss
    ) { pin ->
        val f = first
        differs = false
        when {
            f == null -> first = pin
            f == pin -> onChosen(pin)
            else -> { first = null; differs = true }
        }
    }
}

@Composable
internal fun KidsPinPad(
    title: String, note: String, enabled: Boolean = true, other: Pair<String, () -> Unit>? = null, onDismiss: () -> Unit, onFull: (String) -> Unit
) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
    var pin by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    fun add(d: Char) {
        if (!enabled || pin.length >= 4) return
        pin += d
        if (pin.length == 4) { val full = pin; pin = ""; onFull(full) }
    }
    LaunchedEffect(Unit) { repeat(2) { withFrameNanos { } }; runCatching { first.requestFocus() } }
    Column(
        Modifier.width(320.dp).background(Color(0xFF1B1B1F), RoundedCornerShape(20.dp)).padding(22.dp).onPreviewKeyEvent { e ->
            // The number keys some remotes have.
            val key = e.nativeKeyEvent
            val digit = when (key.keyCode) {
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (key.keyCode - KeyEvent.KEYCODE_0)
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> '0' + (key.keyCode - KeyEvent.KEYCODE_NUMPAD_0)
                else -> return@onPreviewKeyEvent false
            }
            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) add(digit)
            true
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = KidsLook.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(note, color = KidsLook.Soft, fontSize = 13.5.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 5.dp))
        Row(Modifier.padding(vertical = 15.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(4) { i -> Box(Modifier.size(14.dp).background(if (i < pin.length) Color.White else Color.Transparent, CircleShape).border(2.dp, if (i < pin.length) Color.White else Color(0xFF888888), CircleShape)) }
        }
        listOf("123", "456", "789", "<0").forEach { line ->
            Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { k ->
                    KidsKey(k, if (k == '1') Modifier.focusRequester(first) else Modifier) { if (k == '<') pin = pin.dropLast(1) else add(k) }
                }
                if (line.length == 2) Spacer(Modifier.size(60.dp, 40.dp))
            }
        }
        if (other != null) KidsButton(other.first, Modifier.padding(top = 4.dp), onClick = other.second)
    }
}

@Composable
private fun KidsKey(key: Char, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val erase = stringResource(R.string.kids_pin_erase)
    Box(
        modifier.size(60.dp, 40.dp).onFocusChanged { focused = it.isFocused }.background(if (focused) Color.White else Color(0xFF2A2A2F), RoundedCornerShape(12.dp))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick).semantics { if (key == '<') contentDescription = erase },
        Alignment.Center
    ) {
        val ink = if (focused) Color(0xFF111111) else KidsLook.Text
        if (key == '<') Icon(rememberVectorPainter(Icons.AutoMirrored.Filled.Backspace), null, Modifier.size(18.dp), tint = ink)
        else Text("$key", color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The small KIDS mark on a profile's picture. */
@Composable
internal fun KidsBadge(modifier: Modifier = Modifier) = Box(modifier.background(KidsLook.Badge, RoundedCornerShape(99.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
    Text(stringResource(R.string.kids_badge), color = KidsLook.BadgeText, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
}
