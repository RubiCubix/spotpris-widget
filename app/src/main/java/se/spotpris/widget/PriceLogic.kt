package se.spotpris.widget

import java.time.Instant

internal object PriceLogic {
    const val SLOT_SECONDS = 900L
    const val CHART_SLOTS = 96
    data class Period(val start: Instant, val average: Double)

    fun quarterStart(time: Instant): Instant =
        Instant.ofEpochSecond(Math.floorDiv(time.epochSecond, SLOT_SECONDS) * SLOT_SECONDS)

    fun averageAt(prices: Map<Instant, Double>, start: Instant, minutes: Int): Double? {
        if (minutes !in 15..360 || minutes % 15 != 0) return null
        var total = 0.0
        for (i in 0 until minutes/15) {
            val value = prices[start.plusSeconds(i * SLOT_SECONDS)] ?: return null
            if (!value.isFinite()) return null
            total += value
        }
        return total / (minutes/15)
    }

    fun topThree(prices: Map<Instant, Double>, minutes: Int, now: Instant): List<Period> {
        val horizon = now.plusSeconds(CHART_SLOTS * SLOT_SECONDS)
        val duration = minutes * 60L
        val candidates = prices.keys.asSequence()
            .filter { it >= now && it.plusSeconds(duration) <= horizon }
            .mapNotNull { start -> averageAt(prices, start, minutes)?.let { Period(start, it) } }
            .sortedWith(compareBy<Period> { it.average }.thenBy { it.start })
        val selected = mutableListOf<Period>()
        for (candidate in candidates) {
            if (selected.none {
                candidate.start < it.start.plusSeconds(duration) &&
                    it.start < candidate.start.plusSeconds(duration)
            }) selected.add(candidate)
            if (selected.size == 3) break
        }
        return selected
    }
}
