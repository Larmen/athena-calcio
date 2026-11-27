package se.anders.athenacalcio.data.football

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import se.anders.athenacalcio.domain.Competition
import se.anders.athenacalcio.domain.Match
import se.anders.athenacalcio.domain.MatchListFreshness
import se.anders.athenacalcio.domain.Source
import se.anders.athenacalcio.domain.Standings

/** What a screen shows for one piece of data (spec FR-031, FR-032). */
sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>

    /**
     * [problem] is set when the refresh just failed and [value] is the saved copy from [fetchedAtMs]. [freshUntilMs] is when the
     * copy stops being fresh: 5 minutes after the fetch, or later for match lists with no game about to start (spec 001 FR-040).
     */
    data class Ready<T>(val value: T, val fetchedAtMs: Long, val problem: FootballErrorKind? = null, val freshUntilMs: Long = fetchedAtMs + FootballRepository.FRESH_MS) : Loaded<T>

    /** Nothing saved and nothing could be fetched. */
    data class Failed(val kind: FootballErrorKind) : Loaded<Nothing>
}

/** FR-039, FR-040: loaded without a refresh problem and still inside its freshness window: nothing to read or fetch again. */
fun Loaded<*>.isFresh(nowMs: Long): Boolean = this is Loaded.Ready<*> && problem == null && nowMs < freshUntilMs

/**
 * Standings and matches with a saved copy on disk. Network calls run one at a time (spec FR-034), never in loops,
 * and a rate-limit answer is passed on, not retried.
 */
class FootballRepository(
    private val api: FootballApi,
    private val espn: EspnApi,
    private val cache: ResponseCache,
    private val clock: () -> Long = System::currentTimeMillis,
    private val freshMs: Long = FRESH_MS,
) {
    private val network = Mutex()

    fun standings(competition: Competition, force: Boolean = false): Flow<Loaded<Standings>> = when (competition.source) {
        Source.FootballData -> load("standings-${competition.code}", force, FootballParser::standings) { api.standingsBody(competition) }
        Source.Espn -> load("standings-${competition.code}", force, EspnParser::standings) { espn.standingsBody(competition.espnSlug!!) }
    }

    /** Spec 003 FR-206: an ESPN league's games on [start] and the day after, saved as one entry per start day. */
    fun board(competition: Competition, start: LocalDate, force: Boolean = false): Flow<Loaded<List<Match>>> =
        load("board-${competition.code}-$start", force, EspnParser::board, MatchListFreshness::freshUntilMs) { espn.boardBody(competition.espnSlug!!, listOf(start, start.plusDays(1))) }

    /** One ESPN team's played and upcoming matches (spec 002 FR-111): ESPN has no league-wide list that is usable. */
    fun teamMatches(competition: Competition, teamId: Int, force: Boolean = false): Flow<Loaded<List<Match>>> =
        load("schedule-${competition.code}-$teamId", force, EspnParser::schedule, MatchListFreshness::freshUntilMs) { espn.scheduleBody(competition.espnSlug!!, teamId) }

    fun matches(competition: Competition, force: Boolean = false): Flow<Loaded<List<Match>>> =
        load("matches-${competition.code}", force, FootballParser::matches, MatchListFreshness::freshUntilMs) { api.matchesBody(competition) }

    fun clear() = cache.clear()

    /**
     * Saved copy first (if any), then the fresh one unless the saved copy is still fresh; a failed refresh keeps the saved copy.
     * [freshUntil] says when a copy fetched at a given time stops being fresh (default: 5 minutes; match lists pass FR-040's rule).
     */
    private fun <T> load(
        key: String,
        force: Boolean,
        parse: (String) -> T,
        freshUntil: (T, Long) -> Long = { _, fetchedAt -> fetchedAt + freshMs },
        fetch: suspend () -> String,
    ): Flow<Loaded<T>> = flow {
        val saved = cache.read(key)?.let { e -> runCatching { parse(e.body).let { Loaded.Ready(it, e.fetchedAtMs, freshUntilMs = freshUntil(it, e.fetchedAtMs)) } }.getOrNull() }
        if (saved != null) {
            emit(saved)
            if (!force && clock() < saved.freshUntilMs) return@flow
        } else emit(Loaded.Loading)
        try {
            val body = network.withLock { fetch() }
            val value = parse(body)
            val now = clock()
            cache.write(key, body, now)
            emit(Loaded.Ready(value, now, freshUntilMs = freshUntil(value, now)))
        } catch (e: FootballException) {
            emit(if (saved != null && e.kind != FootballErrorKind.Auth) saved.copy(problem = e.kind) else Loaded.Failed(e.kind))
        }
    }.flowOn(Dispatchers.Default)

    companion object { const val FRESH_MS = 5 * 60 * 1000L }
}
