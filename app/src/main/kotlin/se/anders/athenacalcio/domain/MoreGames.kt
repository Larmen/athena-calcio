package se.anders.athenacalcio.domain

import java.time.Instant
import java.time.ZoneId

enum class Day { Today, Tomorrow }

/** A game of one of the covered leagues, with the league it belongs to (spec 003 FR-204). */
data class LeagueGame(val competition: Competition, val match: Match)

/**
 * Spec 003 FR-202, FR-203: the games on today's and tomorrow's calendar day (in [zone]) in every league, except those where
 * either team is a favourite of that league ([isFavourite]); cancelled and unknown-status games are left out. Each day is
 * ordered by kick-off, then home team name. Days without games are absent from the result.
 */
fun moreGames(
    matches: Map<Competition, List<Match>>,
    isFavourite: (Competition, Int) -> Boolean,
    now: Instant,
    zone: ZoneId,
): Map<Day, List<LeagueGame>> {
    val today = now.atZone(zone).toLocalDate()
    val games = matches.flatMap { (competition, list) ->
        list.filter { (it.status.isUpcoming || it.status.isPlayed) && !isFavourite(competition, it.home.id) && !isFavourite(competition, it.away.id) }
            .map { LeagueGame(competition, it) }
    }
    return Day.entries.mapNotNull { day ->
        val date = if (day == Day.Today) today else today.plusDays(1)
        val onDay = games.filter { it.match.utc.atZone(zone).toLocalDate() == date }.sortedWith(compareBy({ it.match.utc }, { it.match.home.name }))
        if (onDay.isEmpty()) null else day to onDay
    }.toMap()
}
