package com.nuvio.tv.livetv.community

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.franchise.RoadLanguage
import com.nuvio.tv.livetv.studio.StudioButton
import com.nuvio.tv.livetv.studio.StudioFocus
import com.nuvio.tv.livetv.studio.StudioIcon
import com.nuvio.tv.livetv.studio.studioFocus
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.ui.theme.NuvioTheme

// ------------------------------------------------------------------ words

internal fun RoadSort.label(): Int = when (this) {
    RoadSort.POPULAR -> R.string.community_popular
    RoadSort.NEWEST -> R.string.community_newest
    RoadSort.LIKED -> R.string.community_liked_most
    RoadSort.NAME -> R.string.community_a_to_z
}

internal fun RoadGenre.label(): Int = when (this) {
    RoadGenre.ACTION -> R.string.community_genre_action
    RoadGenre.ADVENTURE -> R.string.community_genre_adventure
    RoadGenre.ANIMATION -> R.string.community_genre_animation
    RoadGenre.COMEDY -> R.string.community_genre_comedy
    RoadGenre.CRIME -> R.string.community_genre_crime
    RoadGenre.DOCUMENTARY -> R.string.community_genre_documentary
    RoadGenre.DRAMA -> R.string.community_genre_drama
    RoadGenre.FAMILY -> R.string.community_genre_family
    RoadGenre.FANTASY -> R.string.community_genre_fantasy
    RoadGenre.HISTORY -> R.string.community_genre_history
    RoadGenre.HORROR -> R.string.community_genre_horror
    RoadGenre.MUSIC -> R.string.community_genre_music
    RoadGenre.MYSTERY -> R.string.community_genre_mystery
    RoadGenre.ROMANCE -> R.string.community_genre_romance
    RoadGenre.SCIFI -> R.string.community_genre_scifi
    RoadGenre.SPORTS -> R.string.community_genre_sports
    RoadGenre.SUPERHERO -> R.string.community_genre_superhero
    RoadGenre.THRILLER -> R.string.community_genre_thriller
    RoadGenre.WAR -> R.string.community_genre_war
    RoadGenre.WESTERN -> R.string.community_genre_western
}

@Composable
internal fun choiceWords(choice: Any): String = when (choice) {
    is RoadGenre -> stringResource(choice.label())
    RoadKind.MOVIES -> stringResource(R.string.community_kind_movies)
    RoadKind.SHOWS -> stringResource(R.string.community_kind_shows)
    RoadKind.BOTH -> stringResource(R.string.community_kind_both)
    RoadSize.SHORT -> stringResource(R.string.community_size_short, RoadSize.SHORT.to)
    RoadSize.MEDIUM -> stringResource(R.string.community_size_medium, RoadSize.MEDIUM.from, RoadSize.MEDIUM.to)
    RoadSize.LONG -> stringResource(R.string.community_size_long, RoadSize.LONG.from)
    is String -> RoadLanguage.ownName(choice)
    else -> stringResource(R.string.community_not_added)
}

@Composable
internal fun mapsWords(n: Int): String = pluralStringResource(R.plurals.community_n_maps, n, n)

/** The item a choice under Filters is. */
internal fun choiceId(choice: Any): String = "p-" + when (choice) { is Enum<*> -> choice.name; is String -> choice; else -> "added" }

// ------------------------------------------------------------------ the search field

/** In the header's place while searching. Right leaves it at the end of the text, Down goes to what was found. */
@Composable
internal fun SearchField(s: StudioFocus, query: String, onQuery: (String) -> Unit, modifier: Modifier, down: () -> String, right: String) {
    var focused by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    // Emptied from elsewhere.
    val value = if (typed.text == query) typed else TextFieldValue(query, TextRange(query.length))
    val hint = stringResource(R.string.community_search_hint)
    Row(
        modifier.studioFocus(s, "field").onPreviewKeyEvent { e ->
            val to = when {
                e.key == Key.DirectionDown -> down()
                e.key == Key.DirectionRight && value.selection.collapsed && value.selection.end == value.text.length -> right
                else -> return@onPreviewKeyEvent false
            }
            if (e.type == KeyEventType.KeyDown) s.focusOn(to)
            true
        }.height(32.dp).pillRing(focused, ringColor()).background(PillFill, CircleShape).border(1.dp, Color.White.copy(alpha = .17f), CircleShape)
            .onFocusChanged { focused = it.hasFocus }.padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioIcon(Icons.Default.Search, Color(0xFFE4E6E9), 15.dp)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) LiveText(hint, color = NuvioTheme.colors.TextSecondary, size = 13.sp)
            BasicTextField(
                value, { typed = it; if (it.text != query) onQuery(it.text.take(MAX_QUERY)) }, Modifier.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium), cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { s.focusOn(down()) })
            )
        }
    }
}

private const val MAX_QUERY = 80

// ------------------------------------------------------------------ what is found

/** How many were found, and every filter that is on as something to take off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoundHeading(vm: CommunityViewModel, search: RoadSearch) = FlowRow(
    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically
) {
    val s = vm.s
    val picked = search.filters.picked
    LiveText(mapsWords(search.found.size), Modifier.padding(end = 4.dp), size = 15.sp, weight = FontWeight.SemiBold)
    picked.forEachIndexed { i, c -> Chip(s, "x-$i", choiceWords(c), off = true) { vm.filter(vm.filters.flip(c)); s.focusOn("filters") } }
    if (picked.size > 1) Chip(s, "x-${picked.size}", stringResource(R.string.community_clear_all)) { vm.filter(RoadFilters()); s.focusOn("filters") }
}

@Composable
internal fun NoneFound(vm: CommunityViewModel, search: RoadSearch) = Column(Modifier.fillMaxWidth().padding(top = 70.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val filtered = search.filters.picked.isNotEmpty()
    LiveText(stringResource(R.string.community_found_none), size = 18.sp, weight = FontWeight.SemiBold)
    val line = stringResource(if (vm.query.isBlank()) R.string.community_found_none_filters else R.string.community_found_none_search)
    LiveText(
        if (vm.query.isNotBlank() && filtered) line + " " + stringResource(R.string.community_found_still_on) else line,
        Modifier.padding(top = 5.dp, bottom = 14.dp), color = NuvioTheme.colors.TextSecondary, size = 14.sp, maxLines = 3
    )
    if (filtered) StudioButton(vm.s, "none-clear", stringResource(R.string.community_clear_filters)) { vm.filter(RoadFilters()); vm.s.focusOn("filters") }
}

/** Under a road map that was found by something other than its name. */
@Composable
internal fun WhyFound(hit: RoadHit?) {
    if (hit == null || hit.rank == 0) return
    Column(Modifier.padding(top = 7.dp)) {
        LiveText(if (hit.title != null) stringResource(R.string.community_has, hit.title) else stringResource(R.string.community_made_by, hit.by.orEmpty()), color = Color(0xFFDFE1E4), size = 11.sp, maxLines = 2)
        if (hit.more > 0) LiveText(stringResource(R.string.community_has_more, hit.more), color = NuvioTheme.colors.TextSecondary, size = 10.sp)
    }
}

/** A choice. [count] is how many it would show; one that shows none is faint. [off] has a cross, for taking it off. */
@Composable
private fun Chip(s: StudioFocus, id: String, label: String, on: Boolean = false, count: Int? = null, off: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val color = if (on) Color(0xFF0A0A0A) else Color(0xFFE4E6E9)
    Row(
        Modifier.studioFocus(s, id).height(28.dp).pillRing(focused, ringColor()).background(if (on) Color.White else PillFill, CircleShape)
            .then(if (on) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = .17f), CircleShape))
            .onFocusChanged { focused = it.isFocused }.semantics { if (count != null) selected = on }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp).alpha(if (count == 0 && !on) .4f else 1f),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LiveText(label, color = color, size = 12.5.sp, weight = FontWeight.SemiBold)
        if (count != null) LiveText(numberText(count), color = color.copy(alpha = .65f), size = 11.sp, weight = FontWeight.Medium)
        if (off) StudioIcon(Icons.Default.Close, color, 12.dp)
    }
}

// ------------------------------------------------------------------ the filters

/** Down the right side, with the page still there behind it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FiltersPanel(vm: CommunityViewModel) = androidx.compose.ui.window.Dialog(
    vm::closeWindow, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
) {
    val s = vm.s
    val search = vm.search ?: return@Dialog
    val finder = vm.finder ?: return@Dialog
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f))) {
        com.nuvio.tv.ui.scale.SectionScaleHost(com.nuvio.tv.domain.model.SectionScales.LIVE_TV) {
            Column(Modifier.align(Alignment.CenterEnd).width(400.dp).fillMaxHeight().background(Color(0xFF111113)).padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp)) {
                LiveText(stringResource(R.string.community_filters), size = 21.sp, weight = FontWeight.SemiBold)
                Column(Modifier.weight(1f).padding(vertical = 6.dp).verticalScroll(rememberScrollState()).padding(horizontal = 5.dp, vertical = 6.dp)) {
                    listOf(
                        R.string.community_filter_genre to finder.genres, R.string.community_filter_kind to finder.kinds,
                        R.string.community_filter_length to finder.sizes, R.string.community_filter_language to finder.languages
                    ).forEach { (name, choices) ->
                        if (choices.isEmpty()) return@forEach
                        LiveText(stringResource(name), Modifier.padding(top = 10.dp, bottom = 8.dp), color = NuvioTheme.colors.TextSecondary, size = 12.sp, weight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            choices.forEach { c ->
                                val on = c in search.filters.picked
                                val n = remember(search, c) { search.count(c) }
                                Chip(s, choiceId(c), choiceWords(c), on, n) { if (on || n > 0) vm.filter(vm.filters.flip(c)) }
                            }
                        }
                    }
                    HideAdded(s, search.filters.hideAdded) { vm.filter(vm.filters.flip(RoadFilters.NotAdded)) }
                }
                Row(Modifier.padding(start = 5.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val n = search.found.size
                    StudioButton(s, "p-go", if (n == 0) stringResource(R.string.community_found_none) else pluralStringResource(R.plurals.community_show_maps, n, n), on = true) { vm.closeWindow() }
                    if (search.filters.picked.isNotEmpty()) StudioButton(s, "p-clear", stringResource(R.string.community_clear_all)) { vm.filter(RoadFilters()); s.focusOn("p-go") }
                }
            }
        }
    }
}

@Composable
private fun HideAdded(s: StudioFocus, on: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.padding(top = 16.dp).fillMaxWidth()
            .onPreviewKeyEvent { e ->
                if (e.key != Key.DirectionDown) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) s.focusOn("p-go")
                true
            }
            .studioFocus(s, "p-added").pillRing(focused, ringColor(), 9.dp).background(PillFill, RoundedCornerShape(9.dp))
            .onFocusChanged { focused = it.isFocused }.semantics { selected = on }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LiveText(stringResource(R.string.community_hide_added), Modifier.weight(1f), size = 13.sp, weight = FontWeight.Medium, maxLines = 2)
        Box(Modifier.size(34.dp, 20.dp).background(if (on) Color.White else Color.White.copy(alpha = .22f), CircleShape).padding(3.dp)) {
            Box(Modifier.align(if (on) Alignment.CenterEnd else Alignment.CenterStart).size(14.dp).background(if (on) Color.Black else Color.White, CircleShape))
        }
    }
}
