package com.nuvio.tv.livetv.sports

import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.home.homeRowFallbackEvents
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SportsRankingsTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val men = SportsRankings.MENS_COLLEGE_BASKETBALL
    private val baseball = SportsRankings.COLLEGE_BASEBALL

    private fun team(league: String, id: String) = TeamInfo(league, id, id, id, id, null, null, null, null)

    private fun event(
        id: String,
        league: String = men,
        start: Long = now + hour,
        away: String? = "1",
        home: String? = "2",
        state: GameState = GameState.PRE
    ): SportsEvent = SportsEvent(
        id = id,
        leagueId = league,
        startMs = start,
        hasTime = true,
        state = state,
        title = id,
        subtitle = null,
        status = null,
        away = away?.let { Side(team(league, it), null, null, false, false) },
        home = home?.let { Side(team(league, it), null, null, false, true) }
    )

    private fun ranks(vararg pairs: Pair<String, Int>): Map<String, Int> =
        pairs.toMap()

    private fun poll(
        name: String,
        type: String,
        year: Int,
        ranks: List<Pair<String, Int>>
    ): JSONObject = JSONObject()
        .put("name", name)
        .put("shortName", name)
        .put("type", type)
        .put("season", JSONObject().put("year", year))
        .put("ranks", JSONArray().apply {
            ranks.forEach { (id, rank) ->
                put(JSONObject().put("current", rank).put("team", JSONObject().put("id", id)))
            }
        })

    private fun raw(requestedYear: Int?, vararg polls: JSONObject): String = JSONObject().apply {
        if (requestedYear != null) put("requestedSeason", JSONObject().put("year", requestedYear))
        put("rankings", JSONArray().apply { polls.forEach { put(it) } })
    }.toString()

    @Test fun footballUsesCurrentPlayoffCommitteeThenApAndSkipsSeedings() {
        val seedings = poll("College Football Playoff Seedings", "tournament", 2026, listOf("9" to 1))
        val ap = poll("AP Top 25", "ap", 2026, listOf("1" to 4))
        val cfp = poll("Playoff Committee Rankings", "cfp", 2026, listOf("2" to 1))
        assertEquals(mapOf("1" to 4), SportsRankings.parse(raw(2026, seedings, ap), SportsRankings.COLLEGE_FOOTBALL))
        assertEquals(mapOf("2" to 1), SportsRankings.parse(raw(2026, seedings, ap, cfp), SportsRankings.COLLEGE_FOOTBALL))
    }

    @Test fun mensBasketballPrefersApAndFallsBackToCoaches() {
        val coaches = poll("Coaches Poll", "usa", 2027, listOf("1" to 2))
        val ap = poll("AP Top 25", "ap", 2027, listOf("2" to 1))
        assertEquals(mapOf("2" to 1), SportsRankings.parse(raw(2027, coaches, ap), men))
        assertEquals(mapOf("1" to 2), SportsRankings.parse(raw(2027, coaches), men))
    }

    @Test fun womensBasketballVolleyballAndBaseballUseTheirPolls() {
        val ap = poll("AP Top 25", "ap", 2027, listOf("3" to 5))
        assertEquals(mapOf("3" to 5), SportsRankings.parse(raw(2027, ap), SportsRankings.WOMENS_COLLEGE_BASKETBALL))

        val womensVb = poll("AVCA Division I Women's Top 25 Poll", "ap", 2026, listOf("4" to 2))
        val womensSeed = poll("NCAA Women's Volleyball Tournament Seedings", "tournament", 2026, listOf("9" to 1))
        assertEquals(mapOf("4" to 2), SportsRankings.parse(raw(2026, womensSeed, womensVb), SportsRankings.WOMENS_COLLEGE_VOLLEYBALL))

        val mensVb = poll("AVCA Division I Men's Top 15 Coaches' Poll", "ap", 2026, listOf("5" to 7))
        assertEquals(mapOf("5" to 7), SportsRankings.parse(raw(2026, mensVb), SportsRankings.MENS_COLLEGE_VOLLEYBALL))

        val d1 = poll("D1Baseball.com Top 25", "D1BaseballPoll", 2026, listOf("6" to 3))
        val baseballSeed = poll("NCAA Baseball Tournament Seedings", "tournament", 2026, listOf("7" to 1))
        assertEquals(mapOf("6" to 3), SportsRankings.parse(raw(2026, baseballSeed, d1), baseball))
    }

    @Test fun seedingsOnlyOutOfSeasonAndWrongSeasonAreUnavailable() {
        val seedings = poll("NCAA Baseball Tournament Seedings", "tournament", 2026, listOf("1" to 1))
        assertNull(SportsRankings.parse(raw(2026, seedings), baseball))
        assertNull(SportsRankings.parse(raw(2027, poll("AP Top 25", "ap", 2026, listOf("1" to 2))), men))
        assertNull(SportsRankings.parse(raw(2027, poll("AP Top 25", "ap", 2027, emptyList())), men))
        assertNull(SportsRankings.parse("not json", men))
    }

    @Test fun failedLoadKeepsTheSavedListAndTheStoreRoundTripsIt() {
        val saved = mapOf(men to mapOf("1" to 2))
        assertSame(saved, SportsRankings.updated(saved, men, null))
        assertEquals(saved, SportsRankings.updated(saved, men, SportsRankings.parse("not json", men)))
        val encoded = SportsRankingsStore.encode(mapOf("1" to 2, "9" to 25, "bad" to 99))
        assertEquals(mapOf("1" to 2, "9" to 25), SportsRankingsStore.decode(encoded))
        assertNull(SportsRankingsStore.decode("not json"))
    }

    @Test fun oldSavedFollowsStayAllGamesAndChoiceIsClearedWhenUnfollowed() {
        val old = SportsFollows.fromJson(JSONObject()
            .put("pins", JSONArray(listOf(men)))
            .toString())
        assertFalse(old.isTop25Only(men))
        assertFalse(JSONObject(old.toJson()).has("top25"))

        val chosen = old.followed(men, top25Only = true)
        assertTrue(chosen.isTop25Only(men))
        assertTrue(JSONObject(chosen.toJson()).getJSONArray("top25").let { it.length() == 1 && it.getString(0) == men })
        assertTrue(SportsFollows.fromJson(chosen.toJson()).isTop25Only(men))

        val all = chosen.followed(men, top25Only = false)
        assertFalse(all.isTop25Only(men))
        assertFalse(JSONObject(all.toJson()).has("top25"))

        val unfollowed = chosen.unfollowed(men)
        assertTrue(unfollowed.pins.isEmpty())
        assertFalse(unfollowed.isTop25Only(men))
        assertFalse(JSONObject(unfollowed.toJson()).has("top25"))
    }

    @Test fun eitherRankedTeamIncludesGameAndDirectFollowsRemindersAndAlertsStay() {
        val ev = event("g1", away = "1", home = "2")
        val follows = SportsFollows(pins = listOf(men), top25Leagues = setOf(men))
        val rankedAway = mapOf(men to ranks("1" to 17))
        val rankedNeither = mapOf(men to ranks("3" to 4))

        assertTrue(SportsRankings.followedLeagueGame(ev, follows, rankedAway))
        assertFalse(SportsRankings.followedLeagueGame(ev, follows, rankedNeither))

        val direct = follows.copy(pins = listOf(men), top25Leagues = setOf(men), teams = listOf(FollowedTeam(men, "1", "One", "ONE", null, null)))
        assertTrue(isMine(ev, direct, rankings = rankedNeither))

        val reminded = follows.copy(reminders = listOf(SportsReminder(ev.id, ev.title, ev.startMs)))
        assertTrue(isMine(ev, reminded, rankings = rankedNeither))

        val alert = follows.copy(alertGames = listOf(GameAlertPick(ev.id, men, ev.startMs)))
        assertTrue(isMine(ev, alert, rankings = rankedNeither))
        assertTrue(SportsRankings.visibleForFollows(ev, alert, rankedNeither))
    }

    @Test fun mySportsRowsAndChannelSearchUseTheSharedTop25Rule() {
        val ranked = event("ranked", away = "1", home = "2", state = GameState.LIVE)
        val unranked = event("unranked", away = "3", home = "4", state = GameState.LIVE)
        val direct = event("direct", away = "5", home = "6", state = GameState.LIVE)
        val follows = SportsFollows(pins = listOf(men), top25Leagues = setOf(men),
            teams = listOf(FollowedTeam(men, "5", "Five", "FIVE", null, null)))
        val rankings = mapOf(men to ranks("1" to 3))
        val events = listOf(ranked, unranked, direct)

        val page = SportsRows.build(events, follows, now, rankings = rankings) { ev ->
            isMine(ev, follows, rankings = rankings)
        }
        val leagueRow = page.rows.single { it.key == "l:$men" }
        assertEquals(listOf("ranked", "direct"), leagueRow.events.map { it.id })
        val upcoming = page.rows.single { it.key == "up" }
        assertEquals(listOf("ranked", "direct"), upcoming.events.map { it.id })

        val settings = SportsSettings(showInSidebar = true)
        val needed = SportsMatchScope.neededGames(events, settings, follows, emptyList(), emptyList(), now, rankings)
        assertEquals(setOf("ranked", "direct"), needed)
    }

    @Test fun missingRankingsDoesNotShowEmptyLeagueRowOrAllGames() {
        val unranked = event("unranked", state = GameState.PRE)
        val follows = SportsFollows(pins = listOf(men), top25Leagues = setOf(men))
        val page = SportsRows.build(listOf(unranked), follows, now, rankings = emptyMap()) { ev ->
            isMine(ev, follows, rankings = emptyMap())
        }
        assertTrue(page.rows.none { it.key == "l:$men" })
        assertTrue(page.rows.none { it.key == "up" })
        assertFalse(SportsRankings.visibleForFollows(unranked, follows, emptyMap()))
    }

    @Test fun homeSportsRowsRespectTop25Follows() {
        val ranked = event("ranked", away = "1", home = "2")
        val unranked = event("unranked", away = "3", home = "4")
        val follows = SportsFollows(pins = listOf(men), top25Leagues = setOf(men))
        val rankings = mapOf(men to ranks("1" to 1))
        val row = HomeLiveRow("sports", HomeLiveRow.KIND_SPORTS, "")
        val games = homeRowFallbackEvents(
            listOf(ranked, unranked), SportsSettings(showInSidebar = true), row, now, follows, rankings
        )
        assertEquals(listOf("ranked"), games.map { it.id })
    }

    @Test fun feedReadsRanksForAllRankedCollegeLeagues() {
        fun competitor(id: String, home: Boolean, rank: Int? = null) = JSONObject()
            .put("team", JSONObject().put("id", id).put("displayName", id))
            .put("homeAway", if (home) "home" else "away")
            .apply { if (rank != null) put("curatedRank", JSONObject().put("current", rank)) }
        for (leagueId in listOf(
            SportsRankings.COLLEGE_FOOTBALL,
            SportsRankings.MENS_COLLEGE_BASKETBALL,
            SportsRankings.WOMENS_COLLEGE_BASKETBALL,
            SportsRankings.WOMENS_COLLEGE_VOLLEYBALL,
            SportsRankings.MENS_COLLEGE_VOLLEYBALL,
            SportsRankings.COLLEGE_BASEBALL
        )) {
            val league = SportsCatalog.league(leagueId)!!
            val status = JSONObject().put("type", JSONObject().put("name", "STATUS_SCHEDULED")
                .put("state", "pre").put("description", "Scheduled").put("shortDetail", "7:00 PM"))
            val game = JSONObject().put("id", "87").put("date", "2026-11-26T15:00Z")
                .put("competitions", JSONArray().put(JSONObject().put("status", status)
                    .put("competitors", JSONArray().put(competitor("2", true, 99)).put(competitor("1", false, 4)))))
            val parsed = SportsFeeds.parseScoreboard(
                league, JSONObject().put("events", JSONArray().put(game)).toString()
            ).single()
            assertEquals(4, parsed.away!!.collegeRank)
            assertNull(parsed.home!!.collegeRank)
        }
    }

    @Test fun ranksShowInAllSixSportsAndSurviveTheSavedEventCodec() {
        val leagues = listOf(
            SportsRankings.COLLEGE_FOOTBALL,
            SportsRankings.MENS_COLLEGE_BASKETBALL,
            SportsRankings.WOMENS_COLLEGE_BASKETBALL,
            SportsRankings.WOMENS_COLLEGE_VOLLEYBALL,
            SportsRankings.MENS_COLLEGE_VOLLEYBALL,
            SportsRankings.COLLEGE_BASEBALL
        )
        for (league in leagues) {
            val ev = event("g", league, away = "10", home = "11", state = GameState.LIVE)
            val ranked = SportsRankings.apply(ev, mapOf(league to ranks("10" to 6)))
            assertEquals("#6 10", ranked.away!!.rankedName())
            assertEquals("11", ranked.home!!.rankedName())
            val decoded = SportsEventCodec.decode(SportsEventCodec.encode(listOf(ranked)))!!.single()
            assertEquals(6, decoded.away!!.collegeRank)
            assertNull(decoded.home!!.collegeRank)
        }
        // Baseball has no scoreboard rank, so matching the poll's team id supplies it.
        val baseballGame = event("b", baseball, away = "112", home = "113")
        val ranked = SportsRankings.apply(baseballGame, mapOf(baseball to ranks("112" to 1)))
        assertEquals("#1 112", ranked.away!!.rankedName())
    }
}
