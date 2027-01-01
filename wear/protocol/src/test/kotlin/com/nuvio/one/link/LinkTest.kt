package com.nuvio.one.link

import org.junit.Assert.*
import org.junit.Test

class LinkTest {
    private val saved = mutableMapOf<String, KnownRemote>()
    private val shown = mutableListOf<String?>()
    private fun door(code: String = "4826") = TvDoor("tv1", "Living Room", saved::get, { _, c -> shown += c }, { saved[it.id] = it }, { code })
    private fun roundTrip(m: Msg) = Wire.read(Wire.write(m))!!

    private fun pair(d: TvDoor, r: PairingRemote, vararg codes: String): Msg? {
        assertTrue(r.started(roundTrip(d.take(roundTrip(r.start()))!!) as PairStart))
        var last: Msg? = null; for (c in codes) last = d.take(r.code(c)!!); return last
    }

    @Test fun rightCodeGivesBothTheSameKey() {
        val d = door(); val r = PairingRemote("w1", "Pixel Watch", "watch")
        val key = r.done(pair(d, r, "4826") as PairOk)
        assertEquals(saved["w1"]!!.key, key); assertEquals("w1", d.remote!!.id); assertEquals(listOf("4826", null), shown)
    }
    @Test fun threeWrongCodesEndIt() {
        val d = door(); val r = PairingRemote("w1", "Pixel Watch", "watch")
        assertEquals(PairNo(0), pair(d, r, "0000", "1111", "2222"))
        assertTrue(d.finished); assertNull(d.take(r.code("4826")!!)); assertTrue(saved.isEmpty()); assertNull(shown.last())
    }
    @Test fun secondTryCanBeRight() { val d = door(); val r = PairingRemote("w1", "W", "watch"); assertTrue(pair(d, r, "0000", "4826") is PairOk) }
    @Test fun loginWithTheKey() {
        rightCodeGivesBothTheSameKey(); val d = door(); val l = LoginRemote("w1", saved["w1"]!!.key)
        assertNull(d.take(l.answer(d.take(l.start()) as Challenge)!!)); assertEquals("w1", d.remote!!.id)
    }
    @Test fun removedRemoteIsDenied() { val d = door(); assertEquals(Denied, d.take(LoginRemote("w9", "x").start())); assertTrue(d.finished) }
    @Test fun wrongKeyIsNoticedByBothSides() {
        rightCodeGivesBothTheSameKey(); val d = door(); val other = LoginRemote("w1", Keys.nonce())
        assertNull(other.answer(d.take(other.start()) as Challenge)); assertEquals(Denied, d.take(Proof("bad"))); assertNull(d.remote)
    }
    @Test fun nothingWorksBeforeConnecting() { val d = door(); assertEquals(Denied, d.take(Key("ok"))); assertNull(d.take(Key("ok"))) }
    @Test fun aNewPairingCannotRestartTheTries() {
        val d = door(); val r = PairingRemote("w1", "W", "watch"); pair(d, r, "0000"); assertEquals(Denied, d.take(r.start()))
    }
    @Test fun badPublicKeyIsRefused() { assertEquals(Denied, door().take(Pair(1, "w", "n", "watch", "nonsense"))) }
    @Test fun newerMessagesAndFieldsAreHarmless() {
        assertNull(Wire.read("""{"t":"hologram","x":1}""")); assertNull(Wire.read("not json"))
        assertEquals(Key("up"), Wire.read("""{"t":"key","k":"up","extra":{"a":1}}"""))
        assertNull(Wire.readHello("""{"app":"other","id":"1"}"""))
    }
    @Test fun everyMessageSurvivesTheTrip() {
        val s = State("Living Room", Playing("a", "live", "Evening Report", channel = "Harbor News", pos = 5, length = 9, audio = listOf(Choice("1", "English", true))), Sound("app", 6, 30), Theme("#22d37c", "#06150d"))
        for (m in listOf(s, Close, Ping, Stop, NextEpisode, Denied, Volume(step = -1), Picks(listOf(Item("1", "show", "The X-Files"))), Grant("t", "n", "1.2.3.4:8230", "k"))) assertEquals(m, roundTrip(m))
        assertTrue(s.sound.low); assertFalse(Sound("tv", 1, 30).low); assertTrue(Sound("app", 30, 30, muted = true).low)
    }
}
