package se.spotpris.widget

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class PriceLogicTest {
    private val start = Instant.parse("2026-12-16T08:00:00Z")
    private fun series(size: Int, value: (Int) -> Double) =
        (0 until size).associate { start.plusSeconds(it * 900L) to value(it) }

    @Test fun selectedPriceAveragesFullProgram() {
        val prices = series(12) { it.toDouble() }
        assertEquals(5.5, PriceLogic.averageAt(prices,start.plusSeconds(1800),120)!!,0.0001)
    }

    @Test fun missingQuarterIsNotTreatedAsZero() {
        val prices = series(8) { 20.0 } - start.plusSeconds(900)
        assertNull(PriceLogic.averageAt(prices,start,120))
        assertTrue(PriceLogic.topThree(prices,120,start).isEmpty())
    }

    @Test fun cheapestThreeAreRankedAndDoNotOverlap() {
        val prices = series(96) { i -> when(i/8) { 2 -> -5.0; 7 -> 3.0; 0 -> 9.0; else -> 80.0 } }
        val periods = PriceLogic.topThree(prices,120,start)
        assertEquals(listOf(16,56,0).map { start.plusSeconds(it * 900L) },periods.map { it.start })
        assertEquals(listOf(-5.0,3.0,9.0),periods.map { it.average })
    }

    @Test fun recommendationsCannotStartInPastOrFinishOutside24h() {
        val now = start.plusSeconds(600)
        val prices = series(104) { if (it == 0 || it > 94) -100.0 else 20.0 }
        val periods = PriceLogic.topThree(prices,120,now)
        assertTrue(periods.isNotEmpty())
        assertTrue(periods.all { it.start >= now && it.start.plusSeconds(7200) <= now.plusSeconds(86400) })
    }

    @Test fun chartStartsAtCurrentQuarter() {
        assertEquals(start,PriceLogic.quarterStart(start.plusSeconds(899)))
        assertEquals(start.plusSeconds(900),PriceLogic.quarterStart(start.plusSeconds(900)))
    }
}
