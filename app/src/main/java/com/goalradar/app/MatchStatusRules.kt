package com.goalradar.app

/**
 * Keeps canceled or abandoned fixtures out of completed-match history.
 * A walkover is an officially decided result and remains a completed match.
 */
internal object MatchStatusRules {
    private fun normalize(value: String): String =
        value.trim().lowercase()
            .replace(Regex("[\\s-]+"), "_")
            .replace(Regex("_+"), "_")

    fun isFinished(value: String): Boolean =
        normalize(value) in setOf(
            "ft", "full_time", "finished", "ended", "aet",
            "after_extra_time", "pen", "after_penalties",
            "walkover", "wo"
        )

    fun nonFinishedTerminalLabel(value: String): String? =
        when (normalize(value)) {
            "cancelled", "canceled", "canc" -> "İPTAL EDİLDİ"
            "abandoned", "abd" -> "TERK EDİLDİ"
            else -> null
        }
}
