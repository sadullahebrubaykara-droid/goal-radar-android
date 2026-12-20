package com.goalradar.app

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchEventRulesTest {
    @Test
    fun readsBooleanNumericAndStringOwnGoalFlags() {
        assertTrue(MatchEventRules.isOwnGoal(JSONObject("""{"is_own_goal":true}""")))
        assertTrue(MatchEventRules.isOwnGoal(JSONObject("""{"isOwnGoal":"true"}""")))
        assertTrue(MatchEventRules.isOwnGoal(JSONObject("""{"own_goal":1}""")))
        assertFalse(MatchEventRules.isOwnGoal(JSONObject("""{"is_own_goal":false,"ownGoal":0}""")))
    }

    @Test
    fun readsPenaltyAliasesWithoutTreatingFalseAsTrue() {
        assertTrue(MatchEventRules.isPenalty(JSONObject("""{"is_penalty":true}""")))
        assertTrue(MatchEventRules.isPenalty(JSONObject("""{"isPenalty":"yes"}""")))
        assertTrue(MatchEventRules.isPenalty(JSONObject("""{"penalty":1}""")))
        assertFalse(MatchEventRules.isPenalty(JSONObject("""{"is_penalty":false,"penalty":"0"}""")))
    }
}
