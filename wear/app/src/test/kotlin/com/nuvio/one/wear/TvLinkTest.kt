package com.nuvio.one.wear

import androidx.compose.ui.graphics.Color
import com.nuvio.one.link.*
import com.nuvio.one.wear.link.*
import com.nuvio.one.wear.ui.clock
import com.nuvio.one.wear.ui.contrast
import com.nuvio.one.wear.ui.look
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
class TvLinkTest {
    private class Memory(override var tv: PairedTv? = null, override var last: State? = null, override var phoneFirst: Boolean = true, override var letGo: Boolean = false) : TvLink.Keeper
    private class Line(override val via: Via, var answers: Boolean, var no: End) : Transport {
        val sent = mutableListOf<Msg>(); var tries = 0; var cut = CompletableDeferred<Unit>(); lateinit var take: (Msg) -> Unit
        override suspend fun run(open: () -> Unit, take: (Msg) -> Unit): End {
            tries++; if (!answers) return no
            this.take = take; cut = CompletableDeferred(); open(); take(STATE); cut.await(); return End.LOST
        }
        override fun send(m: Msg) { sent += m }
    }
    private val paired = PairedTv("t", "Living Room", "192.168.1.2:8230", "k")
    private fun TestScope.link(m: Memory, p: Line, w: Line) = TvLink(backgroundScope, m, p, w, { currentTime })

    @Test fun phoneComesFirst() = runTest {
        val p = Line(Via.PHONE, true, End.NO_PHONE); val w = Line(Via.WIFI, true, End.TV_OFF); val l = link(Memory(paired), p, w)
        l.hold(); runCurrent(); assertEquals(Via.PHONE, l.now.value.via); assertEquals(0, w.tries)
        l.key("up"); assertEquals(listOf<Msg>(Key("up")), p.sent)
    }
    @Test fun wifiWhenThereIsNoPhone() = runTest {
        val w = Line(Via.WIFI, true, End.TV_OFF); val l = link(Memory(paired), Line(Via.PHONE, false, End.NO_PHONE), w)
        l.hold(); runCurrent(); assertEquals(Status.ON, l.now.value.status); assertEquals(Via.WIFI, l.now.value.via)
    }
    @Test fun aTvPickedOnTheWatchComesBeforeThePhones() = runTest {
        val m = Memory(paired); val p = Line(Via.PHONE, true, End.NO_PHONE); val w = Line(Via.WIFI, true, End.TV_OFF); val l = link(m, p, w)
        l.hold(); runCurrent(); assertEquals(Via.PHONE, l.now.value.via)
        m.phoneFirst = false; l.restart(); runCurrent(); assertEquals(Via.WIFI, l.now.value.via); assertEquals(1, p.tries)
        l.news(Grant("other", "Den", "192.168.1.9:8230", "x")); assertEquals(paired, m.tv)
        w.answers = false; w.cut.complete(Unit); advanceTimeBy(400); runCurrent(); assertEquals(Via.PHONE, l.now.value.via)
    }
    @Test fun losingThePhoneMovesToWifi() = runTest {
        val p = Line(Via.PHONE, true, End.NO_PHONE); val l = link(Memory(paired), p, Line(Via.WIFI, true, End.TV_OFF))
        l.hold(); runCurrent(); p.answers = false; p.cut.complete(Unit); runCurrent(); assertEquals(Via.WIFI, l.now.value.via)
    }
    @Test fun aNewWatchIsAskedToConnect() = runTest {
        val w = Line(Via.WIFI, true, End.TV_OFF); val l = link(Memory(), Line(Via.PHONE, false, End.NO_PHONE), w)
        l.hold(); runCurrent(); assertEquals(Status.NO_TV, l.now.value.status); assertEquals(0, w.tries)
    }
    @Test fun itKeepsTryingAndTryAgainIsAtOnce() = runTest {
        val p = Line(Via.PHONE, false, End.NO_PHONE); val l = link(Memory(last = STATE), p, Line(Via.WIFI, false, End.TV_OFF))
        l.hold(); runCurrent(); assertEquals(Status.PHONE_AWAY, l.now.value.status); assertEquals(1, p.tries)
        advanceTimeBy(2_100); assertEquals(2, p.tries); p.answers = true; l.retry(); runCurrent(); assertEquals(Status.ON, l.now.value.status)
    }
    @Test fun disconnectStaysAwayAndKeepsTheTv() = runTest {
        val m = Memory(paired); val p = Line(Via.PHONE, true, End.NO_PHONE); val l = link(m, p, Line(Via.WIFI, true, End.TV_OFF))
        l.hold(); runCurrent(); l.letGo(); advanceTimeBy(60_000); runCurrent()
        assertEquals(Status.LET_GO, l.now.value.status); assertNull(l.now.value.via); assertEquals(1, p.tries); assertEquals(paired, m.tv); assertFalse(l.send(Stop))
        // Opening the app again, or news from the phone, doesn't connect it either.
        l.release(); l.hold(); l.news(STATE); advanceTimeBy(5_000); runCurrent(); assertEquals(Status.LET_GO, l.now.value.status); assertEquals(1, p.tries)
        l.connect(); runCurrent(); assertEquals(Status.ON, l.now.value.status); assertFalse(m.letGo)
    }
    @Test fun aRemovedTvDoesntComeBackByItself() = runTest {
        val m = Memory(paired, STATE); val l = link(m, Line(Via.PHONE, true, End.NO_PHONE), Line(Via.WIFI, true, End.TV_OFF))
        l.hold(); runCurrent(); l.remove(); runCurrent(); l.news(Grant("t", "Living Room", "192.168.1.2:8230", "k")); advanceTimeBy(60_000); runCurrent()
        assertNull(m.tv); assertNull(m.last); assertNull(l.now.value.tv); assertEquals(Status.LET_GO, l.now.value.status)
        l.retry(); runCurrent(); assertEquals(Via.PHONE, l.now.value.via)
    }
    @Test fun closingStopsEverything() = runTest {
        val p = Line(Via.PHONE, false, End.NO_PHONE); val l = link(Memory(), p, Line(Via.WIFI, false, End.TV_OFF))
        l.hold(); runCurrent(); l.release(); advanceTimeBy(60_000); assertEquals(1, p.tries); assertFalse(l.send(Stop))
    }
    @Test fun reasons() {
        assertEquals(Status.REFUSED, TvLink.reason(End.NO_PHONE, End.REFUSED, true, true)); assertEquals(Status.TV_OFF, TvLink.reason(End.NO_PHONE, End.TV_OFF, true, true))
        assertEquals(Status.TV_OFF, TvLink.reason(End.TV_OFF, End.TV_OFF, false, false)); assertEquals(Status.NO_TV, TvLink.reason(End.NOT_SET_UP, End.NOT_SET_UP, false, true))
        assertEquals(Status.PHONE_AWAY, TvLink.reason(End.NO_PHONE, End.NO_PHONE, false, true))
    }
    @Test fun aGrantFromThePhoneSetsUpWifi() = runTest {
        val m = Memory(); link(m, Line(Via.PHONE, false, End.NO_PHONE), Line(Via.WIFI, false, End.TV_OFF)).news(Grant("t", "Living Room", "192.168.1.2:8230", "k")); assertEquals(paired, m.tv)
    }
    @Test fun pressesShowAtOnce() = runTest {
        val l = link(Memory(), Line(Via.PHONE, true, End.NO_PHONE), Line(Via.WIFI, false, End.TV_OFF)); l.hold(); runCurrent()
        advanceTimeBy(5_000); l.key("pp"); val p = l.now.value.tv!!.play!!; assertTrue(p.paused); assertEquals(15_000, p.pos)
        advanceTimeBy(5_000); l.key("pp"); assertEquals(15_000, l.now.value.tv!!.play!!.pos)
        l.volume(1); assertEquals(15, l.now.value.tv!!.sound.level); l.mute(); assertTrue(l.now.value.tv!!.sound.muted); l.volume(-1); assertFalse(l.now.value.tv!!.sound.muted)
        l.track("subtitles", Choice("1", "English")); assertEquals("English", l.now.value.tv!!.play!!.subtitles.single { it.on }.name)
    }
    @Test fun positionStopsAtTheEndsAndWhilePaused() {
        val p = STATE.play!!
        assertEquals(12_000, p.positionAt(0, 2_000)); assertEquals(100_000, p.positionAt(0, 900_000)); assertEquals(10_000, p.copy(paused = true).positionAt(0, 5_000)); assertEquals(14_000, p.copy(speed = 2f).positionAt(0, 2_000))
    }
    @Test fun theTileIsNotWokenForThePositionAlone() = runTest {
        var woken = 0; val p = Line(Via.PHONE, true, End.NO_PHONE); val l = TvLink(backgroundScope, Memory(), p, Line(Via.WIFI, false, End.TV_OFF), { currentTime }, { woken++ })
        l.hold(); runCurrent(); assertEquals(1, woken); p.take(STATE.copy(play = STATE.play!!.copy(pos = 50_000))); assertEquals(1, woken); p.take(STATE.copy(play = null)); assertEquals(2, woken)
    }
    @Test fun tilePressConnectsSendsAndLeaves() = runTest {
        val p = Line(Via.PHONE, true, End.NO_PHONE); val l = link(Memory(), p, Line(Via.WIFI, false, End.TV_OFF))
        assertTrue(l.once(Key("pp"))); assertEquals(listOf<Msg>(Key("pp")), p.sent); assertFalse(l.send(Stop))
    }
    @Test fun anyThemeStaysReadableOnBlack() {
        for (a in listOf("#22d37c", "#1e88e5", "#0a0a30", "#000000", "#ffffff", "#e53935", "bad", "")) for (o in listOf("#ffffff", "#000000", "", "zz")) {
            val k = Theme(a, o).look(); assertTrue("$a on black", contrast(k.accent, Color.Black) >= 3f); assertTrue("$o on $a", contrast(k.onAccent, k.accent) >= 3f)
        }
    }
    @Test fun clocks() { assertEquals("0:05", clock(5_400)); assertEquals("1:02:03", clock(3_723_000)); assertEquals("0:00", clock(-5)) }

    private companion object {
        val STATE = State("Living Room", Playing("a", "movie", "Heat", pos = 10_000, length = 100_000, subtitles = listOf(Choice("0", "Off", true), Choice("1", "English"))), Sound("tv", 14, 30), Theme("#22d37c", "#06150d"))
    }
}
