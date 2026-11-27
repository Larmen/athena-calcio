package se.anders.athenacalcio

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import se.anders.athenacalcio.data.football.FootballApi
import se.anders.athenacalcio.data.football.FootballRepository
import se.anders.athenacalcio.data.football.Loaded
import se.anders.athenacalcio.data.football.ResponseCache
import se.anders.athenacalcio.domain.Competition
import se.anders.athenacalcio.domain.Match
import se.anders.athenacalcio.domain.MatchListFreshness
import se.anders.athenacalcio.domain.MatchStatus
import se.anders.athenacalcio.domain.Team

class MatchListFreshnessTest {
    private val fetched = 1_000_000_000_000L
    private val min = 60_000L
    private val hour = 60 * min
    private var id = 1

    private fun game(offsetMs: Long, status: MatchStatus = MatchStatus.Scheduled) =
        Match(id++, java.time.Instant.ofEpochMilli(fetched + offsetMs), status, Team(1, "A"), Team(2, "B"), null, null)

    private fun until(vararg games: Match) = MatchListFreshness.freshUntilMs(games.toList(), fetched)

    @Test fun liveGameMeansFiveMinutes() = assertEquals(fetched + 5 * min, until(game(-30 * min, MatchStatus.InPlay), game(5 * hour)))

    @Test fun aGameDueToHaveStartedOrStartingSoonMeansFiveMinutes() {
        assertEquals(fetched + 5 * min, until(game(-10 * min)))      // should have started, the copy is behind
        assertEquals(fetched + 5 * min, until(game(20 * min)))       // kicks off within 30 minutes
    }

    @Test fun idleListStaysFreshUntilShortlyBeforeTheNextKickOff() {
        assertEquals(fetched + 90 * min, until(game(2 * hour), game(26 * hour)))  // 2 h away: fresh until 1.5 h from now
    }

    @Test fun idleListIsCappedAtSixHours() {
        assertEquals(fetched + 6 * hour, until(game(3 * 24 * hour)))
        assertEquals(fetched + 6 * hour, MatchListFreshness.freshUntilMs(emptyList(), fetched))
    }

    @Test fun neverLessThanFiveMinutes() = assertEquals(fetched + 5 * min, until(game(31 * min)))

    @Test fun postponedCancelledAndAncientGamesDoNotMakeItBusy() {
        assertEquals(fetched + 6 * hour, until(game(-2 * hour, MatchStatus.Postponed), game(-1 * hour, MatchStatus.Cancelled), game(-3 * 24 * hour), game(5 * 24 * hour)))
    }

    @get:Rule val tmp = TemporaryFolder()

    @Test fun repositoryKeepsAnIdleMatchListForHoursButARefreshingOneForMinutes() {
        var calls = 0
        var body = Fixtures.matches // all games are in the far future relative to "now" below: idle
        val api = object : FootballApi {
            override suspend fun checkKey(key: String) {}
            override suspend fun standingsBody(competition: Competition) = Fixtures.standings
            override suspend fun matchesBody(competition: Competition): String { calls++; return body }
        }
        val espn = object : se.anders.athenacalcio.data.football.EspnApi {
            override suspend fun standingsBody(slug: String) = EspnFixtures.standings
            override suspend fun scheduleBody(slug: String, teamId: Int) = EspnFixtures.schedule
            override suspend fun boardBody(slug: String, days: List<java.time.LocalDate>) = EspnFixtures.board
        }
        var now = 1_000_000L
        val repo = FootballRepository(api, espn, ResponseCache(tmp.newFolder("m")), clock = { now })
        runBlocking { repo.matches(Competition.SerieA).toList() }
        now += 2 * hour
        val r = runBlocking { repo.matches(Competition.SerieA).toList() }
        assertEquals(1, r.size); assertEquals(1, calls)              // 2 hours later: still fresh, no request
        now += 5 * hour
        runBlocking { repo.matches(Competition.SerieA).toList() }
        assertEquals(2, calls)                                       // past the 6 hour cap: refreshed
        assertEquals(true, (runBlocking { repo.matches(Competition.SerieA, force = true).toList() }.last() as Loaded.Ready).problem == null)
        assertEquals(3, calls)                                       // forced refresh always reloads
    }
}
