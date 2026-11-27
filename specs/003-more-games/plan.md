# Plan 003 – More games

Implements `spec.md`. No new dependencies.

## 1. Design
- `domain/MoreGames.kt`: pure `moreGames(matchesByLeague, favourites, now, zone)` returning `Today`/`Tomorrow` lists of `LeagueGame(competition, match)` (FR-202, 203). Unit-tested with a fixed clock and zone.
- `EspnClient.boardBody(slug, days: List<String>)` makes one request per `yyyymmdd` and returns a wrapper `{"days":[…]}`; `EspnParser.board(body)` reuses the event parsing of `schedule` (competitors, status, date). Scores of not-started games are dropped in the UI (FR-204), not in the parser.
- `FootballRepository.board(competition, start: LocalDate, force)` → one cache entry `board-<code>-<start>`; `matches(competition)` is reused for football-data.org.
- `FixtureKey(competition, null)` becomes "the league-wide list" for both sources (football-data.org: season matches; ESPN: today+tomorrow board). Favourites of football-data.org leagues already used that key, so Serie A is shared with the favourite cards. ESPN favourites keep `(competition, teamId)` for their schedules.
- `BrowseViewModel.show` loads the league-wide key of every covered league when Favourites is shown. Day boundaries come from the clock and zone passed to the view model.
- `FavouritesScreen` appends the section; `MoreGamesSection` composes the rows from the domain function.

## 2. Probes (2026-11-20)
`…/ita.2/scoreboard?dates=20261121` → 200, 7 events, 6.5 KB; `20261122` → 2 events; `20261120` → 1 event. `dates=20261121-20261122` → 400. Not-started events carry `score: "0"`.
