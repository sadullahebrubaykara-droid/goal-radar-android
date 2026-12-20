package com.goalradar.app

import org.json.JSONObject

/**
 * Provider-tolerant parsing for match event flags.
 * Providers may encode boolean flags as booleans, 1/0, or strings.
 */
internal object MatchEventRules {
    private fun isEnabled(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is Number -> value.toInt() != 0
        is String -> value.trim().lowercase() in setOf("true", "1", "yes", "y")
        else -> false
    }

    private fun hasAnyFlag(item: JSONObject, keys: List<String>): Boolean =
        keys.any { key -> isEnabled(item.opt(key)) }

    fun isOwnGoal(item: JSONObject): Boolean =
        hasAnyFlag(item, listOf("is_own_goal", "isOwnGoal", "own_goal", "ownGoal"))

    fun isPenalty(item: JSONObject): Boolean =
        hasAnyFlag(item, listOf("is_penalty", "isPenalty", "penalty"))
}
