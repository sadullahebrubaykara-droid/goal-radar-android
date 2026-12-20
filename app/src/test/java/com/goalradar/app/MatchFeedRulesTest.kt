package com.goalradar.app

import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchFeedRulesTest {
    @Test
    fun assignsLateMatchToItsActualFinishDayInTurkiye() {
        val now = Instant.parse("2026-12-20T22:00:00Z").toEpochMilli()
        val kickoff = "2026-12-20T19:30:00Z"
        val finishedAt = "2026-12-20T21:10:00Z"

        assertTrue(
            MatchFeedRules.isFinishedToday(
                status = "FT",
                finishedAt = finishedAt,
                kickoff = kickoff,
                nowMillis = now
            )
        )
    }

    @Test
    fun completedMatchMovesOutOfTodayAfterTurkiyeMidnight() {
        val yesterdayInUtc = Instant.parse("2026-12-20T20:55:00Z").toEpochMilli()
        val afterMidnightInTurkiye = Instant.parse("2026-12-20T21:05:00Z").toEpochMilli()

        assertFalse(
            MatchFeedRules.isFinishedToday(
                status = "FT",
                finishedAt = "2026-12-20T20:50:00Z",
                kickoff = "2026-12-20T18:00:00Z",
                nowMillis = afterMidnightInTurkiye
            )
        )
        assertTrue(
            MatchFeedRules.isFinishedToday(
                status = "FT",
                finishedAt = "2026-12-20T21:02:00Z",
                kickoff = "2026-12-20T18:00:00Z",
                nowMillis = afterMidnightInTurkiye
            )
        )
        assertFalse(
            MatchFeedRules.isFinishedToday(
                status = "FT",
                finishedAt = "2026-12-20T20:50:00Z",
                kickoff = "2026-12-20T18:00:00Z",
                nowMillis = yesterdayInUtc
            )
        )
    }

    @Test
    fun fallsBackToKickoffWhenFinishTimestampIsMissing() {
        val now = Instant.parse("2026-12-20T20:00:00Z").toEpochMilli()

        assertTrue(
            MatchFeedRules.isFinishedToday(
                status = "finished",
                finishedAt = "",
                kickoff = "2026-12-20T18:00:00Z",
                nowMillis = now
            )
        )
    }

    @Test
    fun canceledAndAbandonedFixturesNeverEnterCompletedFeed() {
        val now = Instant.parse("2026-12-20T20:00:00Z").toEpochMilli()

        listOf("canceled", "cancelled", "abandoned", "abd").forEach { status ->
            assertFalse(
                MatchFeedRules.isFinishedToday(
                    status = status,
                    finishedAt = "2026-12-20T19:00:00Z",
                    kickoff = "2026-12-20T18:00:00Z",
                    nowMillis = now
                )
            )
        }
    }
}
