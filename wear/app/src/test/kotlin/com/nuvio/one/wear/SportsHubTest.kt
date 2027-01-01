package com.nuvio.one.wear

import com.nuvio.one.link.*
import com.nuvio.one.wear.link.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SportsHubTest {
    private class Saved : SportsHub.Keeper {
        override var games = emptyList<Game>(); override var muted = emptySet<String>()
        override var gameAlerts = true; override var hideScores = false; override var noSpoilers = true
    }
    private class Memory(override var tv: PairedTv? = PairedTv("t", "Living Room", "192.168.1.2:8230", "k"), override var last: State? = null, override var phoneFirst: Boolean = true, override var letGo: Boolean = false) : TvLink.Keeper
    private class Line(override val via: Via, val answers: Boolean, val state: State) : Transport {
        val sent = mutableListOf<Msg>()
        override suspend fun run(open: () -> Unit, take: (Msg) -> Unit): End { if (!answers) return End.TV_OFF; open(); take(state); CompletableDeferred<Unit>().await(); return End.LOST }
        override fun send(m: Msg) { sent += m }
    }
    private class Set(val hub: SportsHub, val toPhone: MutableList<Msg>, val toTv: MutableList<Msg>, val buzzed: MutableList<GameNews>, val saved: Saved)
    private fun TestScope.set(phoneNear: Boolean = true, tvOn: Boolean = true, playing: Game? = null): Set {
        val line = Line(Via.WIFI, tvOn, State("Living Room", play = playing?.let { Playing("p", "live", "Game", game = it) }))
        val link = TvLink(backgroundScope, Memory(), Line(Via.PHONE, false, line.state), line, { currentTime })
        link.hold(); runCurrent(); line.sent.clear()
        val toPhone = mutableListOf<Msg>(); val buzzed = mutableListOf<GameNews>(); val saved = Saved()
        return Set(SportsHub(backgroundScope, saved, { toPhone += it; phoneNear }, { link }, { currentTime }, buzz = { buzzed += it }), toPhone, line.sent, buzzed, saved)
    }
    private fun game(id: String, state: String = "live", at: Long = 0, mine: Boolean = false, alert: Boolean = false, remind: Boolean = false) =
        Game(id, "League", "football", state, listOf(Side("Northgate", "1"), Side("Eastmoor", "0")), at = at, mine = mine, alert = alert, remind = remind)

    @Test fun thePhoneIsAskedAndTheTvLeftAlone() = runTest {
        val s = set(); s.hub.hold(); runCurrent(); s.hub.take(Sports(listOf(game("a")))); runCurrent()
        advanceTimeBy(6_000)
        assertEquals(true, s.hub.here.value); assertEquals(listOf<Msg>(GetGames(true)), s.toPhone); assertTrue(s.toTv.isEmpty())
        advanceTimeBy(SportsHub.REFRESH_MS); assertEquals(2, s.toPhone.size)
        s.hub.release(); advanceTimeBy(60_000); assertEquals(2, s.toPhone.size)
    }
    @Test fun theTvAnswersWhenThePhoneDoesNot() = runTest {
        val s = set(phoneNear = false); s.hub.hold(); runCurrent()
        assertEquals(listOf<Msg>(GetGames(true)), s.toTv); s.hub.take(Sports()); runCurrent()
        assertEquals(true, s.hub.here.value); assertTrue(s.hub.none.value)
        s.hub.crest("crest:x:1", 64); runCurrent(); assertEquals(Art("crest:x:1", 64), s.toTv.last())
    }
    @Test fun nobodyAnswers() = runTest {
        val s = set(phoneNear = false, tvOn = false); s.hub.hold(); advanceTimeBy(11_000); assertEquals(false, s.hub.here.value)
    }
    @Test fun aPartOnlyChangesItsOwn() = runTest {
        val s = set(); s.hub.take(Sports(part = true)); assertFalse(s.hub.none.value)
        s.hub.take(Sports(listOf(game("a"), game("b")))); s.hub.take(Sports(listOf(game("b", "post"), game("c")), part = true))
        assertEquals(listOf("a" to "live", "b" to "post", "c" to "live"), s.hub.games.value.map { it.id to it.state }); assertEquals(s.hub.games.value, s.saved.games)
    }
    @Test fun aGoalBuzzesUnlessTheTvIsShowingIt() = runTest {
        val s = set(playing = game("a")); val goal = GameNews("goal", game("a"), 0, "Hale, 12'")
        s.hub.take(goal); assertTrue(s.buzzed.isEmpty())
        s.hub.take(goal.copy(game = game("b"))); assertEquals(1, s.buzzed.size)
        s.hub.take(goal.copy(game = game("c"), tv = true)); assertEquals(1, s.buzzed.size)
        s.saved.noSpoilers = false; s.hub.take(goal); assertEquals(2, s.buzzed.size)
        s.saved.hideScores = true; s.hub.take(goal); assertEquals(2, s.buzzed.size)
    }
    @Test fun aTeamsGameIsMadeQuietOnTheWatchOnly() = runTest {
        val s = set(); val g = game("a", mine = true); s.hub.take(Sports(listOf(g)))
        s.hub.setAlerts(g, false); runCurrent(); assertFalse(s.hub.alertsOn(g)); assertTrue(s.toPhone.isEmpty())
        s.hub.take(GameNews("goal", g, 0)); assertTrue(s.buzzed.isEmpty())
        val other = game("b"); s.hub.setAlerts(other, true); runCurrent(); assertEquals(listOf<Msg>(GameDo("b", "alert")), s.toPhone); assertEquals(listOf<Msg>(GameDo("b", "alert")), s.toTv)
    }
    @Test fun aReminderShowsAtOnce() = runTest {
        val s = set(); s.hub.take(Sports(listOf(game("a", "pre", 9_000)))); s.hub.act(s.hub.game("a")!!, "switch")
        assertTrue(s.hub.game("a")!!.let { it.remind && it.switch }); s.hub.act(s.hub.game("a")!!, "unremind"); assertFalse(s.hub.game("a")!!.let { it.remind || it.switch })
    }
    @Test fun whatStartsSoon() = runTest {
        val s = set(); val h = 3_600_000L
        s.hub.take(Sports(listOf(game("mine", "pre", h, mine = true), game("asked", "pre", 2 * h, remind = true), game("other", "pre", h), game("far", "pre", 60 * h, mine = true), game("on", mine = true))))
        assertEquals(listOf("mine", "asked"), s.hub.soon(0).map { it.id })
    }
    @Test fun theGameToPutForward() {
        val h = 3_600_000L; val next = game("next", "pre", 5 * h, mine = true); val live = game("live", mine = true); val done = game("done", "post", mine = true)
        assertEquals("live", listOf(done, next, live).first(0)?.id); assertEquals("next", listOf(done, next, game("x")).first(0)?.id); assertEquals("done", listOf(done).first(0)?.id); assertNull(listOf(game("x")).first(0))
    }
    @Test fun noGameIsOnTwoShelves() {
        val all = listOf(game("a", mine = true), game("b"), game("c", "pre", 5), game("d", "pre", 50), game("e", "post", mine = true), game("f", "post")); val s = Shelves(all, 10)
        assertEquals(listOf("a"), s.mine.map { it.id }); assertEquals(listOf("b"), s.live.map { it.id }); assertEquals(listOf("c"), s.later.map { it.id }); assertEquals(listOf("e", "f"), s.done.map { it.id })
    }
}
