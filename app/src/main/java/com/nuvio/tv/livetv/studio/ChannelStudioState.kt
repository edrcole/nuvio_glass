package com.nuvio.tv.livetv.studio

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.livetv.data.ChannelSlot
import com.nuvio.tv.livetv.data.CustomChannelDef
import com.nuvio.tv.livetv.data.CustomChannelEntry
import java.time.LocalDate
import java.util.UUID

internal enum class StudioTab(val label: String) {
    SLOTS("Time slots"), TITLES("Shows & movies"), SOURCES("Sources"), PREVIEW("Preview")
}

internal enum class StudioScreen { MAIN, SEARCH, EPISODES }

/** Which release is being picked: for a whole title, or for one [episode] of it. */
internal data class StudioPick(val pinKey: String, val heading: String, val sample: CustomChannelEntry)

/** Where the highlight is on a page made of the builder's parts, and where it should go. */
@Stable
internal open class StudioFocus {
    /** The item to put the highlight on once it is on screen, and the one that has it now. */
    var want by mutableStateOf<String?>(null)
    /** The row whose value Left and Right are changing, opened with OK. */
    var changing by mutableStateOf<String?>(null)
    var focused by mutableStateOf<String?>(null)
    var notice by mutableStateOf<String?>(null)

    fun focusOn(id: String) { want = id }
}

/** Everything the advanced page holds while it is open. Nothing is saved until Save. */
@Stable
internal class ChannelStudioState(initial: CustomChannelDef, private val saved: CustomChannelDef?) : StudioFocus() {
    val isNew: Boolean get() = saved == null
    var def by mutableStateOf(initial)
    val changed: Boolean get() = def != saved

    /** The video beside the page. */
    val watch = StudioWatch()

    var tab by mutableStateOf(StudioTab.SLOTS)
    var screen by mutableStateOf(StudioScreen.MAIN)
    var day by mutableIntStateOf(LocalDate.now().dayOfWeek.value - 1)

    /** The time slot in the editor. */
    var slot by mutableStateOf<ChannelSlot?>(null)
    var slotIsNew by mutableStateOf(false)
    var choosingTitle by mutableStateOf(false)
    /** A title found for the slot in the editor; it joins the channel when the slot is added. */
    private var found by mutableStateOf<StudioTitle?>(null)
    private var slotOpenedFrom: String? = null

    var searchingForSlot by mutableStateOf(false)
    var query by mutableStateOf("")
    var kind by mutableStateOf("All")
    var results by mutableStateOf<List<MetaPreview>>(emptyList())
    var searched by mutableStateOf("")

    var menu by mutableStateOf<StudioTitle?>(null)
    var episodesOf by mutableStateOf<StudioTitle?>(null)
    private var episodesFrom = StudioScreen.MAIN to "find"
    var season by mutableIntStateOf(1)
    var pick by mutableStateOf<StudioPick?>(null)
    var sourceKey by mutableStateOf(WHOLE_CHANNEL)
    /** The title of the highlighted line in the preview. */
    var previewed by mutableStateOf<String?>(null)
    var audioLanguagePicker by mutableStateOf<String?>(null)
    var askToSave by mutableStateOf(false)
    var renaming by mutableStateOf(false)

    /** Gives the channel another name; an empty one leaves it as it was. */
    fun rename(name: String) {
        name.trim().takeIf { it.isNotEmpty() }?.let { def = def.copy(name = it) }
    }

    var saving by mutableStateOf(false)
    var loadingKey by mutableStateOf<String?>(null)

    /** The question about sharing that follows a save. */
    var sharing by mutableStateOf<CustomChannelDef?>(null)
    var community by mutableStateOf(false)

    val titles = mutableStateMapOf<String, StudioTitle>()
    val releases = mutableStateMapOf<String, List<StudioRelease>>()

    /** Where the highlight goes when the wanted item is not there. */
    fun fallback(): String = when {
        watch.card == WatchCard.CHANNELS -> "cg-${watch.group.orEmpty()}"
        watch.card == WatchCard.TITLES -> "wk-${watch.kind}"
        watch.card == WatchCard.CHOOSE -> "wt-mv"
        watch.card == WatchCard.EPISODES -> "ws-${watch.season}"
        watch.card == WatchCard.SOURCES -> "wr-none"
        screen == StudioScreen.SEARCH -> "kind-All"
        screen == StudioScreen.EPISODES -> "done"
        choosingTitle -> "w-find"
        slot != null -> "x-at"
        tab == StudioTab.SLOTS -> "newslot"
        tab == StudioTab.TITLES -> "find"
        tab == StudioTab.SOURCES -> "p-$WHOLE_CHANNEL"
        else -> "day-$day"
    }

    /** Where Down from the tabs goes. */
    fun firstOfTab(): String = when (tab) {
        StudioTab.TITLES -> "find"
        StudioTab.SOURCES -> "p-${sourceKey.takeIf { it in def.titleKeys } ?: WHOLE_CHANNEL}"
        StudioTab.SLOTS, StudioTab.PREVIEW -> "day-$day"
    }

    /** The channel with the editor's changes in it, for the day bar and the hints. */
    fun working(): CustomChannelDef {
        val slot = slot ?: return def
        return withFound(slot).withSlot(slot)
    }

    private fun withFound(slot: ChannelSlot): CustomChannelDef =
        found?.takeIf { it.key == slot.what }?.let { def.withTitle(it, slotOnly = true) } ?: def

    fun nameOf(what: String): String = when (what) {
        ChannelSlot.MOVIES -> "Movie night"
        else -> def.entries.firstOrNull { it.titleKey == what }?.parentTitle?.ifBlank { null }
            ?: found?.takeIf { it.key == what }?.name ?: titles[what]?.name ?: def.name
    }

    /** The title with all its videos when they are known, otherwise what the channel has of it. */
    fun titleOf(key: String): StudioTitle =
        titles[key] ?: StudioTitle(key, nameOf(key), null, def.entries.filter { it.titleKey == key })

    fun editSlot(existing: ChannelSlot) {
        slotOpenedFrom = "sl-${existing.id}"
        slot = existing
        slotIsNew = false
        if (existing.days.isNotEmpty() && day !in existing.days) day = existing.days.min()
        focusOn("x-at")
    }

    fun newSlot(title: StudioTitle? = null) {
        val used = def.plan.slots.map { it.what }.toSet()
        val what = title?.key
            ?: def.titleKeys.firstOrNull { it.startsWith("series:") && it !in used }
            ?: def.titleKeys.firstOrNull()
        slotOpenedFrom = "newslot"
        found = title
        menu = null
        screen = StudioScreen.MAIN
        tab = StudioTab.SLOTS
        slotIsNew = true
        slot = ChannelSlot(
            id = UUID.randomUUID().toString().take(8),
            what = what.orEmpty(),
            atMinute = def.freeStart(day),
            days = setOf(day),
            episodes = if (what?.startsWith("series:") == true) 2 else 1
        )
        when {
            what == null -> { choosingTitle = true; focusOn("w-find") }
            title != null -> focusOn("x-at")
            else -> focusOn("x-what")
        }
    }

    fun slotPlays(what: String, title: StudioTitle? = null) {
        if (title != null) found = title
        val movie = !what.startsWith("series:")
        slot = slot?.let { it.copy(what = what, episodes = if (movie) 1 else it.episodes, next = "") }
        choosingTitle = false
        screen = StudioScreen.MAIN
        focusOn("x-what")
    }

    fun toggleSlotDay(d: Int) {
        val current = slot ?: return
        val days = if (d in current.days) current.days - d else current.days + d
        slot = current.copy(days = days)
        if (days.isNotEmpty() && day !in days) day = days.min()
    }

    fun keepSlot() {
        val done = slot ?: return
        if (done.what.isBlank()) { choosingTitle = true; focusOn("w-find"); return }
        if (done.days.isEmpty()) { notice = "Pick at least one day"; return }
        def = withFound(done).withSlot(done)
        found?.let { titles[it.key] = it }
        closeSlot("sl-${done.id}")
    }

    fun removeSlot() {
        slot?.let { def = def.withoutSlot(it.id) }
        closeSlot("newslot")
    }

    private fun closeSlot(focus: String) {
        slot = null
        found = null
        choosingTitle = false
        focusOn(focus)
    }

    fun openSearch(forSlot: Boolean) {
        searchingForSlot = forSlot
        query = ""
        kind = "All"
        screen = StudioScreen.SEARCH
        focusOn("query")
    }

    fun openEpisodes(title: StudioTitle) {
        menu = null
        titles[title.key] = title
        episodesFrom = screen to (focused ?: "find")
        episodesOf = title
        season = title.entries.firstOrNull { e -> def.entries.any { sameVideo(it, e) } }?.season
            ?: title.entries.firstOrNull()?.season ?: 1
        screen = StudioScreen.EPISODES
        focusOn("s-$season")
    }

    fun removeTitle(key: String) {
        def = def.withoutTitle(key)
        menu = null
        screen = StudioScreen.MAIN
        tab = StudioTab.TITLES
        focusOn("find")
    }

    /** One step back. False when there is nowhere left to go back to: the page closes. */
    fun back(): Boolean {
        if (changing != null) { changing = null; return true }
        when {
            screen == StudioScreen.EPISODES -> {
                // A show with every episode turned off is no longer on the channel.
                def = def.tidied()
                screen = episodesFrom.first
                focusOn(episodesFrom.second)
            }
            screen == StudioScreen.SEARCH -> {
                screen = StudioScreen.MAIN
                focusOn(if (searchingForSlot) "w-find" else "find")
            }
            choosingTitle -> {
                choosingTitle = false
                if (slot?.what.isNullOrBlank()) closeSlot("newslot") else focusOn("x-what")
            }
            slot != null -> closeSlot(slotOpenedFrom ?: "newslot")
            changed -> askToSave = true
            else -> return false
        }
        return true
    }

    companion object {
        const val WHOLE_CHANNEL = "@"
    }
}
