package com.bido.basecamp

import org.junit.Assert.assertEquals
import org.junit.Test

class ChartsFormatTest {
    @Test fun fractionalGridlinesKeepTheirDecimals() {
        assertEquals(listOf("0", "0.25", "0.5", "0.75", "1"), (0..4).map { compact(1.0 * it / 4) })
        assertEquals(listOf("0", "1.25", "2.5", "3.75", "5"), (0..4).map { compact(5.0 * it / 4) })
    }

    @Test fun wholeAndLargeValuesStayShort() {
        assertEquals("340", compact(340.0))
        assertEquals("1.5k", compact(1500.0))
        assertEquals("2k", compact(2000.0))
        assertEquals("6.25", plainNumber(6.25))
        assertEquals("12", plainNumber(12.0))
    }
}
