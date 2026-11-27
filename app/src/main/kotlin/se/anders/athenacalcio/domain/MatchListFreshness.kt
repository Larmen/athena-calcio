package se.anders.athenacalcio.domain

/** Spec 001 FR-040: how long a list of matches stays fresh. */
object MatchListFreshness {
    const val BUSY_MS = 5 * 60 * 1000L
    const val MAX_IDLE_MS = 6 * 60 * 60 * 1000L
    private const val SOON_MS = 30 * 60 * 1000L
    private const val RECENT_MS = 4 * 60 * 60 * 1000L

    /**
     * The moment until which a list of [matches] fetched at [fetchedAtMs] needs no refresh. Busy (a game live, or due to have
     * started, or starting within 30 minutes): 5 minutes. Otherwise until 30 minutes before the next kick-off, at most 6 hours,
     * at least 5 minutes. Postponed, suspended and cancelled games are ignored.
     */
    fun freshUntilMs(matches: List<Match>, fetchedAtMs: Long): Long {
        val live = matches.filter { it.status == MatchStatus.Scheduled || it.status == MatchStatus.Timed || it.status.isLive }
        val busy = live.any { it.status.isLive || it.utc.toEpochMilli() in (fetchedAtMs - RECENT_MS)..(fetchedAtMs + SOON_MS) }
        if (busy) return fetchedAtMs + BUSY_MS
        val nextKickOff = live.map { it.utc.toEpochMilli() }.filter { it > fetchedAtMs }.minOrNull()
        val until = minOf(fetchedAtMs + MAX_IDLE_MS, (nextKickOff ?: Long.MAX_VALUE) - SOON_MS)
        return until.coerceAtLeast(fetchedAtMs + BUSY_MS)
    }
}
