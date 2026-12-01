package com.bido.basecamp

import java.time.YearMonth
import org.junit.Test
import org.junit.Assert.assertEquals

class BudgetUiStateTest {
    private val nov = YearMonth.of(2026, 11)
    private val dec = YearMonth.of(2026, 12)

    @Test
    fun historyMonthSurvivesUntilThePhoneMovesToANewMonth() {
        val ui = BudgetUiState()
        assertEquals(nov, ui.historyMonth(nov))
        ui.selectHistoryMonth(nov, YearMonth.of(2026, 9))
        assertEquals(YearMonth.of(2026, 9), ui.historyMonth(nov))
        assertEquals(dec, ui.historyMonth(dec))
    }
}
