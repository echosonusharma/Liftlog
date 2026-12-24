package app.liftlog.core.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AxisTicksTest {
    @Test fun barsStartAtZero() {
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0), AxisTicks.fromZero(3.0))
        assertEquals(listOf(0.0, 5000.0, 10000.0, 15000.0), AxisTicks.fromZero(12400.0))
        assertEquals(listOf(0.0, 1.0), AxisTicks.fromZero(0.0))
    }

    @Test fun lineUsesRoundValuesAroundData() {
        assertEquals(listOf(80.0, 85.0, 90.0, 95.0), AxisTicks.around(81.0, 92.5, 0.5))
        assertEquals(listOf(80.0, 82.5, 85.0), AxisTicks.around(80.0, 85.0, 2.5))
    }

    @Test fun flatSeriesIsPaddedOnBothSides() {
        val ticks = AxisTicks.around(100.0, 100.0, 0.5)
        assertTrue(ticks.first() < 100 && ticks.last() > 100)
        assertTrue(AxisTicks.around(1.0, 1.0).first() >= 0)
    }

    @Test fun secondsStepLikeAClock() =
        assertEquals(listOf(30.0, 60.0, 90.0, 120.0), AxisTicks.aroundSeconds(45.0, 110.0))

    @Test fun alwaysFewTicksThatEnclose() {
        for (lo in listOf(0.0, 0.3, 7.0, 61.23, 999.0)) for (span in listOf(0.01, 0.5, 3.0, 47.0, 12345.0, 9e6)) {
            listOf(AxisTicks.around(lo, lo + span, 0.5), AxisTicks.aroundSeconds(lo, lo + span)).forEach {
                assertTrue("$lo+$span: $it", it.size in 2..5 && it.first() <= lo && it.last() >= lo + span - 1e-6)
            }
        }
    }
}
