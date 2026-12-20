package com.goalradar.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class MatchStatusRulesTest {
    @Test
    fun recognizedFinishedResultsRemainCompleted() {
        listOf("FT", "full_time", "finished", "AET", "after_penalties", "walkover", "WO")
            .forEach { assertTrue("$it should be finished", MatchStatusRules.isFinished(it)) }
    }

    @Test
    fun canceledAndAbandonedFixturesAreNotCompleted() {
        listOf("cancelled", "canceled", "CANC", "abandoned", "ABD")
            .forEach { assertFalse("$it must not count as finished", MatchStatusRules.isFinished(it)) }
    }

    @Test
    fun nonFinishedTerminalStatusesHaveTurkishLabels() {
        assertEquals("İPTAL EDİLDİ", MatchStatusRules.nonFinishedTerminalLabel("canceled"))
        assertEquals("TERK EDİLDİ", MatchStatusRules.nonFinishedTerminalLabel("abandoned"))
        assertEquals(null, MatchStatusRules.nonFinishedTerminalLabel("postponed"))
    }
}
