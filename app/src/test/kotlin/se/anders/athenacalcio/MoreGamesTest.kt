package se.anders.athenacalcio

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import se.anders.athenacalcio.data.football.EspnParser
import se.anders.athenacalcio.data.football.FootballRepository
import se.anders.athenacalcio.data.football.Loaded
import se.anders.athenacalcio.data.football.ResponseCache
import se.anders.athenacalcio.domain.Competition
import se.anders.athenacalcio.domain.Day
import se.anders.athenacalcio.domain.Match
import se.anders.athenacalcio.domain.MatchStatus
import se.anders.athenacalcio.domain.Team
import se.anders.athenacalcio.domain.moreGames
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class MoreGamesTest {
    private val rome = ZoneId.of("Europe/Rome")
    // 20 Nov 2026, 12:00 in Rome.
    private val now = Instant.parse("2026-11-20T11:00:00Z")
    private var nextId = 1

    private fun game(home: Int, away: Int, utc: String, status: MatchStatus = MatchStatus.Scheduled) =
        Match(nextId++, Instant.parse(utc), status, Team(home, "T$home"), Team(away, "T$away"), null, null)

    private val none: (Competition, Int) -> Boolean = { _, _ -> false }

    @Test fun onlyTodayAndTomorrowInTheLocalZone() {
        val sa = listOf(
            game(1, 2, "2026-11-19T19:00:00Z"),   // yesterday
            game(3, 4, "2026-11-20T19:45:00Z"),   // today
            game(5, 6, "2026-11-21T14:00:00Z"),   // tomorrow
            game(7, 8, "2026-11-22T14:00:00Z"),   // the day after
            game(9, 10, "2026-11-20T23:30:00Z"),  // 00:30 on the 21st in Rome: tomorrow
        )
        val r = moreGames(mapOf(Competition.SerieA to sa), none, now, rome)
        assertEquals(listOf(3), r.getValue(Day.Today).map { it.match.home.id })
        assertEquals(listOf(9, 5), r.getValue(Day.Tomorrow).map { it.match.home.id })
    }

    @Test fun gamesOfFavouritesAreLeftOutOnlyInTheirOwnLeague() {
        val sa = listOf(game(1, 2, "2026-11-20T19:00:00Z"), game(3, 4, "2026-11-20T20:00:00Z"))
        val sb = listOf(game(1, 9, "2026-11-20T18:00:00Z")) // the same id 1, but a different team in the other league
        val fav: (Competition, Int) -> Boolean = { c, id -> c == Competition.SerieA && id == 2 }
        val today = moreGames(mapOf(Competition.SerieA to sa, Competition.SerieB to sb), fav, now, rome).getValue(Day.Today)
        assertEquals(listOf(Competition.SerieB to 1, Competition.SerieA to 3), today.map { it.competition to it.match.home.id })
    }

    @Test fun orderedByKickOffThenHomeNameAndCancelledLeftOut() {
        val sa = listOf(
            game(5, 6, "2026-11-20T19:00:00Z"),
            game(3, 4, "2026-11-20T19:00:00Z"),
            game(7, 8, "2026-11-20T15:00:00Z", MatchStatus.Finished),
            game(9, 10, "2026-11-20T16:00:00Z", MatchStatus.Cancelled),
            game(11, 12, "2026-11-20T17:00:00Z", MatchStatus.Unknown),
            game(13, 14, "2026-11-20T18:00:00Z", MatchStatus.Postponed),
        )
        val ids = moreGames(mapOf(Competition.SerieA to sa), none, now, rome).getValue(Day.Today).map { it.match.home.id }
        assertEquals(listOf(7, 13, 3, 5), ids)
    }

    @Test fun emptyDaysAreAbsent() {
        assertTrue(moreGames(emptyMap(), none, now, rome).isEmpty())
        val r = moreGames(mapOf(Competition.SerieA to listOf(game(1, 2, "2026-11-21T14:00:00Z"))), none, now, rome)
        assertEquals(setOf(Day.Tomorrow), r.keys)
    }

    @Test fun espnBoardParsesBothDaysWithoutDuplicates() {
        val m = EspnParser.board(EspnFixtures.board)
        assertEquals(listOf(11, 12, 13), m.map { it.id }) // event 11 is listed on both days
        assertEquals(MatchStatus.Finished, m[0].status); assertEquals(2, m[0].homeGoals)
        assertEquals(MatchStatus.InPlay, m[1].status)
        assertEquals(MatchStatus.Scheduled, m[2].status)
    }

    @get:Rule val tmp = TemporaryFolder()

    @Test fun boardIsCachedPerStartDay() {
        var calls = 0
        val espn = object : se.anders.athenacalcio.data.football.EspnApi {
            override suspend fun standingsBody(slug: String) = EspnFixtures.standings
            override suspend fun scheduleBody(slug: String, teamId: Int) = EspnFixtures.schedule
            override suspend fun boardBody(slug: String, days: List<LocalDate>): String { calls++; assertEquals(2, days.size); assertEquals(days[0].plusDays(1), days[1]); return EspnFixtures.board }
        }
        val repo = FootballRepository(object : se.anders.athenacalcio.data.football.FootballApi {
            override suspend fun checkKey(key: String) {}
            override suspend fun standingsBody(competition: Competition) = Fixtures.standings
            override suspend fun matchesBody(competition: Competition) = Fixtures.matches
        }, espn, ResponseCache(tmp.newFolder("b")), clock = { 1_000L })
        val day = LocalDate.of(2026, 11, 20)
        val r = runBlocking { repo.board(Competition.SerieB, day).toList() }
        assertEquals(3, (r.last() as Loaded.Ready).value.size)
        runBlocking { repo.board(Competition.SerieB, day).toList() }
        assertEquals(1, calls)                                   // the second read is fresh
        runBlocking { repo.board(Competition.SerieB, day.plusDays(1)).toList() }
        assertEquals(2, calls)                                   // a new day is a new entry
    }
}
