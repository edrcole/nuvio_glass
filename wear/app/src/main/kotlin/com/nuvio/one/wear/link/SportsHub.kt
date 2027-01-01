package com.nuvio.one.wear.link

import com.nuvio.one.link.Art
import com.nuvio.one.link.Game
import com.nuvio.one.link.GameDo
import com.nuvio.one.link.GameInfo
import com.nuvio.one.link.GameNews
import com.nuvio.one.link.GetGame
import com.nuvio.one.link.GetGames
import com.nuvio.one.link.Listen
import com.nuvio.one.link.Listening
import com.nuvio.one.link.Msg
import com.nuvio.one.link.Picture
import com.nuvio.one.link.Sports
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

const val SOON_MS = 15 * 60_000L

/** The game to put forward: one of your teams' that is on, then the next one, then one that just ended. */
fun List<Game>.first(now: Long): Game? {
    val own = filter { it.mine || it.remind || it.alert }
    return own.firstOrNull { it.state == "live" } ?: own.filter { it.state == "pre" && it.at > now - 3 * 3_600_000L }.minByOrNull { it.at }
        ?: own.filter { it.state == "post" }.maxByOrNull { it.at }
}
/** Your teams' games first, then the rest by what they are now. No game is in two of them. */
class Shelves(all: List<Game>, today: Long) {
    val mine = all.filter { it.mine && it.state != "post" && (it.state == "live" || it.at < today) }.sortedBy { if (it.state == "live") 0 else it.at }
    private val own = mine.mapTo(HashSet()) { it.id }
    private val rest = all.filter { it.id !in own }
    val live = rest.filter { it.state == "live" }
    val later = rest.filter { it.state == "pre" && it.at < today }.sortedBy { it.at }
    val done = rest.filter { it.state == "post" }.sortedWith(compareBy({ !it.mine }, { -it.at }))
}
fun List<Game>.with(part: List<Game>): List<Game> { val new = part.associateBy { it.id }; return map { new[it.id] ?: it } + part.filter { p -> none { it.id == p.id } } }

/** Games. They come from the phone, also with the TV off, and straight from the TV when the phone isn't near. */
class SportsHub(
    private val scope: CoroutineScope, private val store: Keeper,
    /** Sends to the phone app. False when it isn't near. */ private val phone: suspend (Msg) -> Boolean,
    private val tv: () -> TvLink, private val clock: () -> Long = System::currentTimeMillis, private val changed: () -> Unit = {}, private val buzz: (GameNews) -> Unit = {}
) {
    interface Keeper { var games: List<Game>; var muted: Set<String>; var gameAlerts: Boolean; var hideScores: Boolean; var noSpoilers: Boolean }

    private val _games = MutableStateFlow(store.games)
    val games: StateFlow<List<Game>> = _games
    private val _info = MutableStateFlow<Map<String, GameInfo>>(emptyMap())
    val info: StateFlow<Map<String, GameInfo>> = _info
    private val _ear = MutableStateFlow<Listening?>(null)
    val ear: StateFlow<Listening?> = _ear
    /** Whether anything answered: false after a while without. Null until then. */
    private val _here = MutableStateFlow<Boolean?>(null)
    val here: StateFlow<Boolean?> = _here
    private val _none = MutableStateFlow(false)
    /** It answered that there are no games. A [Sports.part] without any only says that it is still looking. */
    val none: StateFlow<Boolean> = _none
    /** Goes up with every answer, also one that changes nothing. */
    private val heard = MutableStateFlow(0)
    @Volatile private var byPhone = true

    private var users = 0
    private var job: Job? = null
    /** While games are on screen. Call on the main thread. */
    fun hold() { if (users++ == 0) { job?.cancel(); job = scope.launch { while (isActive) { ask(GetGames(store.gameAlerts)); delay(REFRESH_MS) } } } }
    fun release() { if (--users == 0) { job?.cancel(); job = null } }
    /** Once, for the tile, or when a setting the phone has to know changed. */
    fun refresh() { scope.launch { ask(GetGames(store.gameAlerts)) } }

    /** The phone first. The TV when it doesn't answer. */
    private suspend fun ask(m: Msg) {
        val before = heard.value
        if (phone(m) && withTimeoutOrNull(ANSWER_MS) { heard.first { it != before } } != null) { byPhone = true; _here.value = true; return }
        val asked = heard.value
        if (tv().send(m) && withTimeoutOrNull(ANSWER_MS) { heard.first { it != asked } } != null) { byPhone = false; _here.value = true }
        else if (heard.value == asked) _here.value = false
    }
    fun open(id: String) { scope.launch { ask(GetGame(id)) } }
    fun crest(id: String, px: Int): Boolean { scope.launch { if (!byPhone || !phone(Art(id, px))) tv().send(Art(id, px)) }; return true }

    fun take(m: Msg) {
        when (m) {
            is Sports -> { heard.update { it + 1 }; if (!m.part) _none.value = m.games.isEmpty(); keep(if (m.part) _games.value.with(m.games) else m.games) }
            is GameInfo -> { heard.update { it + 1 }; _info.update { (it + (m.id to m)).entries.toList().takeLast(6).associate { e -> e.toPair() } } }
            is GameNews -> { keep(_games.value.with(listOf(m.game.copy(channel = m.game.channel.ifEmpty { game(m.game.id)?.channel.orEmpty() })))); if (wanted(m)) buzz(m) }
            is Listening -> _ear.value = m
            is Picture -> tv().pictures.got(m)
            else -> Unit
        }
    }
    private fun keep(l: List<Game>) { if (l != _games.value) { _games.value = l; store.games = l; changed() } }
    fun game(id: String) = _games.value.firstOrNull { it.id == id }

    /** Nothing while scores are hidden, and nothing for the game on the TV: the picture there runs behind the score. */
    private fun wanted(n: GameNews): Boolean {
        if (!store.gameAlerts || store.hideScores || n.game.id in store.muted) return false
        val playing = tv().now.value.let { if (it.via != null) it.tv?.play?.game?.id else null }
        return !(store.noSpoilers && (n.tv || playing == n.game.id))
    }

    fun alertsOn(g: Game) = store.gameAlerts && g.id !in store.muted && (g.mine || g.alert)
    /** A team's own game can be made quiet on this watch alone. Any other one is chosen, on the phone and the TV too. */
    fun setAlerts(g: Game, on: Boolean) {
        store.muted = if (on) store.muted - g.id else store.muted + g.id
        if (on && !store.gameAlerts) { store.gameAlerts = true; refresh() }
        if (!g.mine || g.alert) act(g, if (on) "alert" else "unalert")
        changed()
    }

    /** Shows the change at once. The phone and the TV both hear it, and saying it twice changes nothing. */
    fun act(g: Game, act: String) {
        keep(_games.value.map { if (it.id != g.id) it else when (act) {
            "remind" -> it.copy(remind = true); "unremind" -> it.copy(remind = false, switch = false); "switch" -> it.copy(remind = true, switch = true); "unswitch" -> it.copy(switch = false)
            "alert" -> it.copy(alert = true); "unalert" -> it.copy(alert = false); else -> it } })
        scope.launch { phone(GameDo(g.id, act)) }
        tv().send(GameDo(g.id, act))
    }
    /** Something only the TV can do. False when it isn't there. */
    fun onTv(id: String, act: String): Boolean = tv().send(GameDo(id, act))
    /** From a notification: the connection may still have to be made. */
    suspend fun onTvOnce(id: String, act: String): Boolean = tv().once(GameDo(id, act))

    suspend fun listen(id: String, on: Boolean): Boolean { if (on && _ear.value?.id != id) _ear.value = null; return phone(Listen(id, on)) }
    fun earGone() { _ear.value = null }

    /** Games that a notification should come before: your teams' and the ones you asked about. */
    fun soon(now: Long = clock()) = _games.value.filter { it.state == "pre" && (it.mine || it.remind) && it.id !in store.muted && it.at > now && it.at < now + 48 * 3_600_000L }

    companion object { const val REFRESH_MS = 20_000L; const val ANSWER_MS = 5_000L }
}
