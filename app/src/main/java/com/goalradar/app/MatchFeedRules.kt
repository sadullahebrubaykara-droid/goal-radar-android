package com.goalradar.app

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Date rules for the match feed. Completed fixtures are assigned to the
 * Türkiye calendar day on which they actually finished, not their kickoff day.
 */
internal object MatchFeedRules {
    fun isFinishedToday(
        status: String,
        finishedAt: String,
        kickoff: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!MatchStatusRules.isFinished(status)) return false

        val finished = parseTimestamp(finishedAt)
            ?: parseTimestamp(kickoff)
            ?: return false
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
            timeZone = TimeZone.getTimeZone("Europe/Istanbul")
        }
        return dateFormat.format(finished) == dateFormat.format(nowMillis)
    }

    private fun parseTimestamp(value: String): Long? {
        if (value.isBlank()) return null
        val normalized = value.replace(
            Regex("\\.\\d+(?=Z|[+-]\\d{2}:?\\d{2}$)"),
            ""
        )
        return try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
                .parse(normalized)?.time
        } catch (_: Exception) {
            null
        }
    }
}
