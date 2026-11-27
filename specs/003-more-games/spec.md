# Spec 003 – More games (today and tomorrow)

Status: Draft · Owner: Anders · Date: 2026-11-20 · Builds on specs 001 and 002

## 1. Summary
Below the favourites, the Favourites view gets a **"More games"** section: today's and tomorrow's games for **all teams in the leagues the app covers** (Serie A and Serie B), **excluding games a favourite plays in** (those are already shown on the favourite's card).

## 2. Goals / Non-goals
**Goals**
- See at a glance what else is on today and tomorrow, with the least extra data and no new screens.
**Non-goals**
- Other days, a full fixtures screen, notifications, lineups, cups, leagues the app does not cover.
- Live updating while the screen is open (the normal refresh rules apply).

## 3. User stories
### US1 – What else is on (P1)
I open Favourites, scroll past my teams and see "More games": **Today** and **Tomorrow**, each with the games in time order, in both leagues, labelled with their league.
### US2 – No clutter (P2)
My own teams' games are not repeated here; days with no other games are not shown; if there is nothing at all, a plain line says so.

## 4. Functional requirements
- FR-201 **Section.** The Favourites view ends with a "More games" heading and, under it, a **Today** group and a **Tomorrow** group (group headings only for days that have games). Shown also when there are no favourites (the empty-favourites text stays above it).
- FR-202 **Days.** "Today" and "Tomorrow" are calendar days in the phone's time zone (like FR-035); a game belongs to the day of its kick-off converted to that zone.
- FR-203 **Which games.** Every game of every covered league on those days, except games where either team is a favourite *in that league* (a favourite of the same team id in the other source's league does not exclude). Cancelled and unknown-status games are left out. Games are ordered by kick-off, then home team name.
- FR-204 **Row.** Left, the kick-off time (local), or **Live** (in play / half time) or **FT** (finished) or **Postponed**/**Suspended**; next to it the two teams on two lines, each with its **emblem** (24 dp, same source, caching and empty-box fallback as 001 FR-017/FR-037: an emblem already saved is reused, a new one is downloaded once) and name; live and finished games show each team's goals at the right end of its line; games not started show **no** score (ESPN reports a placeholder `0` for them). A muted line under the teams gives the league ("Serie A").
- FR-205 **Serie A data.** From the league-wide match list the app already loads for Serie A (`/v4/competitions/SA/matches`, spec 001 FR-030): no extra request beyond loading that list when Favourites is shown (even with no Serie A favourite).
- FR-206 **Serie B data.** ESPN scoreboard for the day: `GET https://site.api.espn.com/apis/site/v2/sports/soccer/ita.2/scoreboard?dates=YYYYMMDD` for today and for tomorrow (two small requests, saved together as one cache entry per start day). Ranged `dates` values return HTTP 400, so one request per day is used.
- FR-207 **Freshness and offline.** Same rules as FR-031..034 and 002 FR-114 (saved copy first, offline note, Refresh button, in-memory reuse FR-039), with the match-list freshness of 001 FR-040: 5 minutes while a game is live or about to start, otherwise until shortly before the next kick-off (at most 6 hours).
- FR-208 **Isolation and failures.** A league whose data failed with nothing saved shows one muted line ("Could not load games for Serie B." with the reason); the other league's games still show. A league the user's plan does not include shows the FR-014 message. The "key refused" rule (FR-003) applies to football-data.org only.
- FR-209 **Nothing to show.** If both leagues have loaded and there are no other games on either day: "No other games today or tomorrow."

## 5. Non-functional requirements
- NFR-201 No new permission, host or dependency. At most 2 extra requests per Favourites visit (Serie B) plus the Serie A list already loaded; none when the data is fresh.
- NFR-202 Accessibility and robustness as in 001 (usable at 140 % text; null scores, empty lists, odd statuses do not crash).

## 6. Data
Saved responses: `board-SB-<yyyymmdd>` (wrapper JSON `{"days":[<today>,<tomorrow>]}`) in the existing cache. Serie A uses the existing `matches-SA`.

## 7. Open questions
- ESPN's scoreboard day boundaries are not documented; games are placed by their own kick-off instant, so a day boundary quirk can only hide a game kicking off around local midnight (none expected in Italian football).
- Tapping a game for details is a possible later spec.
