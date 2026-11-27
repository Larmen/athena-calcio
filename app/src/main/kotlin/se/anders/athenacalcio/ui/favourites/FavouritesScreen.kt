package se.anders.athenacalcio.ui.favourites

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import se.anders.athenacalcio.R
import se.anders.athenacalcio.data.football.Loaded
import se.anders.athenacalcio.data.settings.Favourite
import se.anders.athenacalcio.data.settings.sortedForDisplay
import se.anders.athenacalcio.domain.Competition
import se.anders.athenacalcio.domain.Source
import se.anders.athenacalcio.domain.Day
import se.anders.athenacalcio.domain.LeagueGame
import se.anders.athenacalcio.domain.moreGames
import java.time.Instant
import java.time.ZoneId
import se.anders.athenacalcio.domain.Match
import se.anders.athenacalcio.domain.Standings
import se.anders.athenacalcio.domain.positionOf
import se.anders.athenacalcio.domain.MatchStatus
import se.anders.athenacalcio.domain.TeamFixtures
import se.anders.athenacalcio.domain.fixturesFor
import se.anders.athenacalcio.domain.outcomeFor
import se.anders.athenacalcio.domain.Team
import se.anders.athenacalcio.ui.Formatting
import se.anders.athenacalcio.ui.components.CrestImage
import se.anders.athenacalcio.ui.components.OutcomeBadge
import se.anders.athenacalcio.ui.FixtureKey
import se.anders.athenacalcio.ui.fixtureKey
import se.anders.athenacalcio.ui.standings.leagueLabel
import se.anders.athenacalcio.ui.components.SavedDataNote
import se.anders.athenacalcio.ui.components.errorText
import se.anders.athenacalcio.ui.components.muted

/** FR-020..025: every favourite with its last result and next fixture. */
@Composable
fun FavouritesScreen(
    favourites: List<Favourite>,
    matches: Map<FixtureKey, Loaded<List<Match>>>,
    standings: Map<Competition, Loaded<Standings>>,
    onRemove: (Favourite) -> Unit,
) {
    val sorted = remember(favourites) { favourites.sortedForDisplay() }
    // Spec 003: today's and tomorrow's games of both leagues, without the favourites' own games (FR-203).
    val leagueLists = Competition.entries.mapNotNull { c -> (matches[FixtureKey(c, null)] as? Loaded.Ready)?.let { c to it.value } }.toMap()
    val others = remember(leagueLists, favourites) {
        moreGames(leagueLists, { c, id -> favourites.any { it.teamId == id && it.competition == c.code } }, Instant.now(), ZoneId.systemDefault())
    }
    Column(Modifier.fillMaxSize()) {
        // One quiet line if any of the leagues is showing a saved copy (FR-032).
        matches.values.filterIsInstance<Loaded.Ready<*>>().firstOrNull { it.problem != null }?.let { SavedDataNote(it) }
        LazyColumn(Modifier.fillMaxWidth()) {
            if (favourites.isEmpty()) item { Text(stringResource(R.string.fav_empty), color = muted(), modifier = Modifier.padding(24.dp)) }
            items(sorted, key = { "${it.competition}-${it.teamId}" }) { fav ->
                FavouriteCard(fav, fixtureKey(fav)?.let { matches[it] }, fav.league?.let { standings[it] }, onRemove = { onRemove(fav) })
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
            moreGamesSection(matches, others)
        }
    }
}

/** Spec 003 FR-201..FR-209: the "More games" heading, the Today/Tomorrow groups, and a line per league that failed to load. */
private fun LazyListScope.moreGamesSection(matches: Map<FixtureKey, Loaded<List<Match>>>, others: Map<Day, List<LeagueGame>>) {
    item {
        Text(
            stringResource(R.string.more_games_title), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 4.dp).semantics { heading() },
        )
    }
    others.forEach { (day, games) ->
        item(key = "day-$day") {
            Text(stringResource(if (day == Day.Today) R.string.day_today else R.string.day_tomorrow), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp))
        }
        items(games, key = { "game-${it.competition.code}-${it.match.id}" }) { GameRow(it) }
    }
    // One muted line per league that is still loading or failed (FR-208); the other league's games still show.
    Competition.entries.forEach { c ->
        val load = matches[FixtureKey(c, null)]
        when {
            load == null || load is Loaded.Loading -> item(key = "state-${c.code}") { StateLine(stringResource(R.string.loading)) }
            load is Loaded.Failed -> item(key = "state-${c.code}") { StateLine(stringResource(R.string.more_games_failed, leagueLabelText(c), errorText(load.kind))) }
        }
    }
    val allLoaded = Competition.entries.all { matches[FixtureKey(it, null)] is Loaded.Ready }
    if (allLoaded && others.isEmpty()) item(key = "none") { StateLine(stringResource(R.string.more_games_none)) }
}

@Composable
private fun leagueLabelText(c: Competition): String = leagueLabel(c)

@Composable
private fun StateLine(text: String) {
    Text(text, color = muted(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
}

/** FR-204: kick-off time, Live or FT in the left column; the two teams on two lines, each with its emblem and, once started, its goals. */
@Composable
private fun GameRow(game: LeagueGame) {
    val m = game.match
    val left = when {
        m.status == MatchStatus.Postponed -> stringResource(R.string.fixture_postponed)
        m.status == MatchStatus.Suspended -> stringResource(R.string.fixture_suspended)
        m.status.isLive -> stringResource(R.string.game_live)
        m.status.isPlayed -> stringResource(R.string.game_ft)
        else -> Formatting.time(m.utc)
    }
    val started = m.status.isLive || m.status.isPlayed
    val source = game.competition.source
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(left, Modifier.widthIn(min = 72.dp), style = MaterialTheme.typography.bodyMedium, color = muted(), fontWeight = if (m.status.isLive) FontWeight.Bold else null)
        Column(Modifier.weight(1f)) {
            GameTeamLine(m.home, source, if (started) m.homeGoals else null, m.status.isLive)
            Spacer(Modifier.height(4.dp))
            GameTeamLine(m.away, source, if (started) m.awayGoals else null, m.status.isLive)
            Text(leagueLabel(game.competition), style = MaterialTheme.typography.bodySmall, color = muted(), modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** One team of a game: emblem, name, and (when the game has started) its goals at the right end. */
@Composable
private fun GameTeamLine(team: Team, source: Source, goals: Int?, live: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CrestImage(team, source, size = 24.dp)
        Spacer(Modifier.width(10.dp))
        Text(team.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
        if (goals != null) Text(goals.toString(), style = MaterialTheme.typography.bodyLarge, fontWeight = if (live) FontWeight.Bold else null)
    }
}

@Composable
private fun FavouriteCard(fav: Favourite, load: Loaded<List<Match>>?, table: Loaded<Standings>?, onRemove: () -> Unit) {
    val removeDescription = stringResource(R.string.fav_remove_a11y, fav.name)
    // FR-027: the emblem sits at the left, centred against the whole card.
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        CrestImage(Team(fav.teamId, fav.name), fav.league?.source, size = 48.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(fav.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                fav.league?.let { league ->
                    // FR-029: "Serie A · 3rd" once the table is known, the league alone before that.
                    val position = (table as? Loaded.Ready)?.let { positionOf(fav.teamId, it.value) }
                    val label = if (position == null) leagueLabel(league) else stringResource(R.string.league_with_position, leagueLabel(league), Formatting.ordinal(position))
                    Text(label, style = MaterialTheme.typography.bodySmall, color = muted())
                }
            }
            TextButton(onClick = onRemove, modifier = Modifier.semantics { contentDescription = removeDescription }) { Text(stringResource(R.string.fav_remove)) }
        }
        when (load) {
            null, Loaded.Loading -> Text(stringResource(R.string.fav_loading_data), color = muted(), modifier = Modifier.padding(top = 8.dp))
            is Loaded.Failed -> Text(errorText(load.kind), modifier = Modifier.padding(top = 8.dp))
            is Loaded.Ready -> {
                val fixtures = remember(load.value, fav.teamId) { fixturesFor(fav.teamId, load.value) }
                FixtureBlock(fav, fixtures)
            }
        }
        }
    }
}

@Composable
private fun FixtureBlock(fav: Favourite, fixtures: TeamFixtures) {
    Label(R.string.fav_last)
    val last = fixtures.last
    if (last == null) Text(stringResource(R.string.fav_no_result), color = muted()) else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            outcomeFor(fav.teamId, last)?.let { OutcomeBadge(it); Spacer(Modifier.width(10.dp)) }
            Text(resultLine(last), style = MaterialTheme.typography.bodyLarge)
        }
        Text(dateLine(fav.teamId, last, withTime = false), style = MaterialTheme.typography.bodySmall, color = muted())
    }
    Label(R.string.fav_next)
    val next = fixtures.next
    if (next == null) Text(stringResource(R.string.fav_no_fixture), color = muted()) else {
        if (next.status.isLive) {
            Text(
                stringResource(R.string.fixture_live_line, next.home.name, Formatting.score(next.homeGoals, next.awayGoals), next.away.name),
                style = MaterialTheme.typography.bodyLarge,
            )
        } else {
            Text(stringResource(R.string.fixture_vs, next.home.name, next.away.name), style = MaterialTheme.typography.bodyLarge)
        }
        Text(dateLine(fav.teamId, next, withTime = true), style = MaterialTheme.typography.bodySmall, color = muted())
    }
}

@Composable
private fun Label(textRes: Int) {
    Text(stringResource(textRes), style = MaterialTheme.typography.labelMedium, color = muted(), modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

@Composable
private fun resultLine(match: Match): String =
    stringResource(R.string.fixture_result_line, match.home.name, Formatting.score(match.homeGoals, match.awayGoals), match.away.name)

/** "Sat 15 Nov, 18:00 · away"; a postponed match says so instead of promising a time. */
@Composable
private fun dateLine(teamId: Int, match: Match, withTime: Boolean): String {
    val side = stringResource(if (match.home.id == teamId) R.string.fixture_home else R.string.fixture_away)
    val date = Formatting.date(match.utc)
    val when_ = when {
        match.status == MatchStatus.Postponed -> stringResource(R.string.fixture_postponed)
        match.status == MatchStatus.Suspended -> stringResource(R.string.fixture_suspended)
        match.status.isLive -> side.let { return it }
        withTime -> stringResource(R.string.fixture_date_time, date, Formatting.time(match.utc))
        else -> date
    }
    return stringResource(R.string.fixture_date_ha, when_, side)
}
