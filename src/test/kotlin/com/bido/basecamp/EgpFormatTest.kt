package com.bido.basecamp

import org.junit.Assert.assertEquals
import org.junit.Test

class EgpFormatTest {
    @Test fun neverPrintsNegativeZero() {
        assertEquals("0", egp(-0.3))
        assertEquals("0", egp(-0.0))
        assertEquals("0", egpPrecise(-0.0))
        assertEquals("0.00", egpPrecise(-0.004))
    }

    @Test fun keepsRealNegativesAndFigures() {
        assertEquals("-1", egp(-0.6))
        assertEquals("-12.50", egpPrecise(-12.5))
        assertEquals("1,250", egpPrecise(1250.0))
        assertEquals("1,250.75", egpPrecise(1250.75))
    }
}
