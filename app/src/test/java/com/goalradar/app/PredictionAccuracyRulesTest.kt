package com.goalradar.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictionAccuracyRulesTest {
    private fun row(
        matchId: String,
        type: String,
        minute: Double,
        probability: Double = 70.0,
        outcome: Boolean? = true,
        resolved: Boolean = outcome != null,
        createdAt: String = "2026-12-20T10:00:00Z"
    ) = PredictionAccuracyRecord(
        matchId = matchId,
        predictionType = type,
        probabilityPercent = probability,
        outcome = outcome,
        resolved = resolved,
        minute = minute,
        addedMinute = 0.0,
        createdAt = createdAt
    )

    @Test
    fun countsOnlyOneMainPredictionPerMatch() {
        val selected = PredictionAccuracyRules.onePerMatch(
            listOf(
                row("match-1", "remaining_match", 30.0),
                row("match-1", "remaining_match", 55.0, outcome = false),
                row("match-1", "first_half_total", 40.0),
                row("match-2", "remaining_match", 75.0)
            )
        )

        assertEquals(2, selected.size)
        assertEquals(55.0, selected.first { it.matchId == "match-1" }.minute, 0.0)
        assertEquals(75.0, selected.first { it.matchId == "match-2" }.minute, 0.0)
    }

    @Test
    fun fallsBackToLatestHalfTotalOnlyWhenRemainingMatchMarketIsMissing() {
        val selected = PredictionAccuracyRules.onePerMatch(
            listOf(
                row("match-1", "first_half_total", 42.0),
                row("match-1", "second_half_total", 72.0),
                row("match-2", "first_half_total", 39.0)
            )
        )

        assertEquals(2, selected.size)
        assertEquals("second_half_total", selected.first { it.matchId == "match-1" }.predictionType)
        assertEquals("first_half_total", selected.first { it.matchId == "match-2" }.predictionType)
    }

    @Test
    fun ignoresTeamMarketsInvalidProbabilitiesAndBlankMatchIds() {
        val selected = PredictionAccuracyRules.onePerMatch(
            listOf(
                row("match-1", "remaining_match", 50.0, probability = 101.0),
                row("match-2", "first_half_home", 25.0),
                row("", "remaining_match", 40.0)
            )
        )
        assertTrue(selected.isEmpty())
    }

    @Test
    fun evaluatesOnePredictionAsExactlyCorrectOrIncorrect() {
        assertTrue(PredictionAccuracyRules.isCorrect(row("m1", "remaining_match", 60.0, 70.0, true)))
        assertFalse(PredictionAccuracyRules.isCorrect(row("m2", "remaining_match", 60.0, 70.0, false)))
        assertTrue(PredictionAccuracyRules.isCorrect(row("m3", "remaining_match", 60.0, 30.0, false)))
        assertFalse(PredictionAccuracyRules.isCorrect(row("m4", "remaining_match", 60.0, 30.0, true)))
    }

    @Test
    fun unresolvedOutcomeIsNeverScored() {
        val pending = row(
            "pending-match",
            "remaining_match",
            80.0,
            outcome = true,
            resolved = false
        )
        assertFalse(PredictionAccuracyRules.isCorrect(pending))
    }

}
