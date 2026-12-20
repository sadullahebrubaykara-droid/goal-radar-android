package com.goalradar.app

// Keeps the Statistics channel to one verified binary result per completed match.
internal data class PredictionAccuracyRecord(
    val matchId: String,
    val predictionType: String,
    val probabilityPercent: Double,
    val outcome: Boolean?,
    val resolved: Boolean = outcome != null,
    val minute: Double,
    val addedMinute: Double,
    val createdAt: String
)

internal object PredictionAccuracyRules {
    private val supportedMarkets = setOf(
        "remaining_match",
        "first_half_total",
        "second_half_total"
    )

    fun onePerMatch(records: List<PredictionAccuracyRecord>): List<PredictionAccuracyRecord> {
        return records.asSequence()
            .filter {
                it.matchId.isNotBlank() &&
                    it.predictionType in supportedMarkets &&
                    it.probabilityPercent.isFinite() &&
                    it.probabilityPercent in 0.0..100.0
            }
            .groupBy { it.matchId }
            .values
            .mapNotNull { matchRecords ->
                val remaining = matchRecords.filter { it.predictionType == "remaining_match" }
                val candidates = if (remaining.isNotEmpty()) {
                    remaining
                } else {
                    matchRecords.filter {
                        it.predictionType == "first_half_total" ||
                            it.predictionType == "second_half_total"
                    }
                }
                candidates.maxWithOrNull(
                    compareBy<PredictionAccuracyRecord> { it.minute + it.addedMinute / 10.0 }
                        .thenBy { it.createdAt }
                )
            }
            .sortedBy { it.matchId }
    }

    fun isCorrect(record: PredictionAccuracyRecord): Boolean =
        record.resolved && record.outcome != null &&
            ((record.probabilityPercent >= 50.0) == record.outcome)
}
