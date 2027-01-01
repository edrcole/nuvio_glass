package com.nuvio.tv.livetv.sports

import org.json.JSONObject
import java.util.Locale

/** Team id -> rank (1..25) for each ranked college league. */
internal typealias TeamRankings = Map<String, Map<String, Int>>

/**
 * The six ESPN college leagues with a Top 25 poll, and the small pieces shared by the Sports
 * page, channel search, reminders, alerts and the Home sports rows that decide which games a
 * Top 25 only follow includes.
 */
internal object SportsRankings {
    const val COLLEGE_FOOTBALL = "football/college-football"
    const val MENS_COLLEGE_BASKETBALL = "basketball/mens-college-basketball"
    const val WOMENS_COLLEGE_BASKETBALL = "basketball/womens-college-basketball"
    const val WOMENS_COLLEGE_VOLLEYBALL = "volleyball/womens-college-volleyball"
    const val MENS_COLLEGE_VOLLEYBALL = "volleyball/mens-college-volleyball"
    const val COLLEGE_BASEBALL = "baseball/college-baseball"

    val LEAGUES: Set<String> = setOf(
        COLLEGE_FOOTBALL,
        MENS_COLLEGE_BASKETBALL,
        WOMENS_COLLEGE_BASKETBALL,
        WOMENS_COLLEGE_VOLLEYBALL,
        MENS_COLLEGE_VOLLEYBALL,
        COLLEGE_BASEBALL
    )

    fun isRankedLeague(leagueId: String): Boolean = leagueId in LEAGUES

    fun hasRankings(leagueId: String, rankings: TeamRankings): Boolean =
        !rankings[leagueId].isNullOrEmpty()

    fun rankOf(leagueId: String, teamId: String, rankings: TeamRankings): Int? =
        rankings[leagueId]?.get(teamId)

    fun anyTeamRanked(ev: SportsEvent, rankings: TeamRankings): Boolean {
        val ranks = rankings[ev.leagueId] ?: return false
        return ev.sides.any { it.team.id in ranks }
    }

    /** A followed league's game: Top 25 only keeps games where either team is ranked. */
    fun followedLeagueGame(
        ev: SportsEvent,
        follows: SportsFollows,
        rankings: TeamRankings,
        includePins: Boolean = true
    ): Boolean {
        val id = ev.leagueId
        val followed = id in follows.leagues || (includePins && id in follows.pins)
        if (!followed) return false
        if (!follows.isTop25Only(id)) return true
        return anyTeamRanked(ev, rankings)
    }

    /** Teams followed directly, reminders and single-game alerts stay on Top 25 only leagues. */
    fun directlyKept(ev: SportsEvent, follows: SportsFollows): Boolean =
        ev.sides.any { follows.followsTeam(ev.leagueId, it.team.id) } ||
            follows.reminders.any { it.eventId == ev.id } ||
            follows.alertGames.any { it.eventId == ev.id }

    /** The league row's rule: Top 25 only, plus the games that always stay. */
    fun followedLeagueGameWithKept(ev: SportsEvent, follows: SportsFollows, rankings: TeamRankings): Boolean =
        followedLeagueGame(ev, follows, rankings) || directlyKept(ev, follows)

    /** Home sports rows still show every game unless their league is followed Top 25 only. */
    fun visibleForFollows(ev: SportsEvent, follows: SportsFollows, rankings: TeamRankings): Boolean =
        !follows.isTop25Only(ev.leagueId) || anyTeamRanked(ev, rankings) || directlyKept(ev, follows)

    /**
     * Ranks beside team names come from the saved rankings list, matched by team id. A missing
     * rankings list leaves the feed's own rank (if any) alone until a poll is saved.
     */
    fun apply(ev: SportsEvent, rankings: TeamRankings): SportsEvent {
        if (!isRankedLeague(ev.leagueId) || (ev.away == null && ev.home == null)) return ev
        val ranks = rankings[ev.leagueId] ?: return ev
        fun side(s: Side?): Side? {
            if (s == null) return null
            val rank = ranks[s.team.id]
            return if (s.collegeRank == rank) s else s.copy(collegeRank = rank)
        }
        val away = side(ev.away)
        val home = side(ev.home)
        return if (away === ev.away && home === ev.home) ev else ev.copy(away = away, home = home)
    }

    fun applyAll(events: List<SportsEvent>, rankings: TeamRankings): List<SportsEvent> {
        if (rankings.isEmpty() || events.isEmpty()) return events
        var changed = false
        val out = ArrayList<SportsEvent>(events.size)
        for (ev in events) {
            val ranked = apply(ev, rankings)
            if (ranked !== ev) changed = true
            out += ranked
        }
        return if (changed) out else events
    }

    /** A fetched list replaces the old one; a failed or out-of-season answer keeps it. */
    fun updated(current: TeamRankings, leagueId: String, fetched: Map<String, Int>?): TeamRankings =
        if (fetched.isNullOrEmpty() || !isRankedLeague(leagueId)) current else current + (leagueId to fetched)

    /** Pick the league's poll by name and matching season, skipping tournament seedings lists. */
    fun parse(raw: String, leagueId: String): Map<String, Int>? {
        if (!isRankedLeague(leagueId)) return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val requestedYear = seasonYear(root.optJSONObject("requestedSeason"))
            ?: seasonYear(root.optJSONObject("season"))
        val polls = root.optJSONArray("rankings") ?: return null
        var bestRanks: Map<String, Int>? = null
        var bestPriority = Int.MAX_VALUE
        for (i in 0 until polls.length()) {
            val poll = polls.optJSONObject(i) ?: continue
            val name = listOf(poll.optString("name"), poll.optString("shortName")).joinToString(" ").trim()
            val type = poll.optString("type")
            if (type.equals("tournament", true) || name.contains("seeding", ignoreCase = true)) continue
            val year = seasonYear(poll.optJSONObject("season"))
            if (requestedYear != null && year != null && requestedYear != year) continue
            val priority = pollPriority(leagueId, type, name) ?: continue
            if (priority > bestPriority) continue
            val ranks = ranksOf(poll)
            if (ranks.isEmpty()) continue
            if (priority < bestPriority || bestRanks == null) {
                bestPriority = priority
                bestRanks = ranks
            }
        }
        return bestRanks
    }

    private fun seasonYear(o: JSONObject?): Int? =
        o?.optInt("year", 0)?.takeIf { it > 0 }

    private fun ranksOf(poll: JSONObject): Map<String, Int> {
        val ranks = poll.optJSONArray("ranks") ?: return emptyMap()
        val out = HashMap<String, Int>(ranks.length())
        for (i in 0 until ranks.length()) {
            val entry = ranks.optJSONObject(i) ?: continue
            val current = entry.optInt("current", 0)
            if (current !in 1..25) continue
            val id = entry.optJSONObject("team")?.optString("id")?.trim().orEmpty()
            if (id.isEmpty() || id == "null") continue
            out.putIfAbsent(id, current)
        }
        return out
    }

    private fun pollPriority(leagueId: String, type: String, name: String): Int? {
        val t = type.lowercase(Locale.ROOT)
        val n = name.lowercase(Locale.ROOT)
        fun hasAp() = t == "ap" || Regex("""\bap\b""").containsMatchIn(n)
        fun hasAvca() = t == "ap" || n.contains("avca")
        fun hasMen() = Regex("""\bmen'?s?\b""").containsMatchIn(n)
        return when (leagueId) {
            COLLEGE_FOOTBALL -> when {
                t == "cfp" || n.contains("playoff committee") || n.contains("cfp rankings") -> 0
                hasAp() -> 1
                else -> null
            }
            MENS_COLLEGE_BASKETBALL -> when {
                hasAp() -> 0
                t == "usa" || n.contains("coaches") -> 1
                else -> null
            }
            WOMENS_COLLEGE_BASKETBALL -> if (hasAp()) 0 else null
            WOMENS_COLLEGE_VOLLEYBALL -> if (hasAvca() && !hasMen()) 0 else null
            MENS_COLLEGE_VOLLEYBALL -> if (hasAvca() && hasMen()) 0 else null
            COLLEGE_BASEBALL -> if (t == "d1baseballpoll" || n.contains("d1baseball")) 0 else null
            else -> null
        }
    }
}

/** The saved last good poll (team id -> rank), independent of Android storage for tests. */
internal object SportsRankingsStore {
    fun fileName(leagueId: String): String =
        "rankings_${leagueId.replace(Regex("[^a-zA-Z0-9]+"), "_")}.json"

    fun encode(ranks: Map<String, Int>): String = JSONObject()
        .apply {
            ranks.forEach { (id, rank) -> if (id.isNotBlank() && rank in 1..25) put(id, rank) }
        }
        .toString()

    fun decode(raw: String?): Map<String, Int>? {
        if (raw.isNullOrBlank()) return null
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val out = HashMap<String, Int>()
        for (key in o.keys()) {
            if (key.isBlank()) continue
            val rank = o.optInt(key, 0)
            if (rank in 1..25) out[key] = rank
        }
        return out.takeIf { it.isNotEmpty() }
    }
}
