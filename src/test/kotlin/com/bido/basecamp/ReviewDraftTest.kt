package com.bido.basecamp

import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewDraftTest {
    private val saved = WeeklyReview("2026-11-28", 4, 12.5, 5, "ok", "none", "Kotlin", "", "rest", "2026-12-01 10:00")

    @Test fun anEmptyFormStartsFromTheDoneHours() {
        val d = ReviewDraft.initial(null, 150)
        assertEquals(3, d.energy)
        assertEquals("", d.wentWell)
        assertEquals(2.5, d.hours.replace(',', '.').toDouble(), 0.0)
    }

    @Test fun aSavedReviewFillsTheForm() {
        val d = ReviewDraft.initial(saved, 0)
        assertEquals(5, d.energy)
        assertEquals("Kotlin", d.learned)
        assertEquals(12.5, d.hours.replace(',', '.').toDouble(), 0.0)
    }
}

class ReviewHoursTest {
    @Test fun commaAndDotBothParse() {
        assertEquals(2.5, ReviewDraft.parseHours("2,5")!!, 0.0)
        assertEquals(2.5, ReviewDraft.parseHours(" 2.5 ")!!, 0.0)
    }

    @Test fun nonNumbersAreRejectedNotSavedAsZero() {
        assertEquals(null, ReviewDraft.parseHours("1.2.3"))
        assertEquals(null, ReviewDraft.parseHours(""))
        assertEquals(null, ReviewDraft.parseHours("."))
    }

    @Test fun formFormatIgnoresTheDefaultLocale() {
        val old = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY)
            assertEquals("2.5", ReviewDraft.initial(null, 150).hours)
        } finally { java.util.Locale.setDefault(old) }
    }
}
