package app.basecamp

import java.time.YearMonth
import org.junit.Test
import org.junit.Assert.assertEquals

class BudgetUiStateTest {
    private val nov = YearMonth.of(2026, 11)
    private val dec = YearMonth.of(2026, 12)

    @Test
    fun entriesGoBackToTheTopOnlyWhenTheFiltersChange() {
        val ui = BudgetUiState()
        ui.entriesFiltered(listOf("", nov))
        ui.entriesList.requestScrollToItem(50)
        ui.entriesFiltered(listOf("", nov))   // back from a category page
        assertEquals(50, ui.entriesList.firstVisibleItemIndex)
        ui.entriesFiltered(listOf("taxi", nov))
        assertEquals(0, ui.entriesList.firstVisibleItemIndex)
    }

    @Test
    fun historyMonthSurvivesUntilThePhoneMovesToANewMonth() {
        val ui = BudgetUiState()
        assertEquals(nov, ui.historyMonth(nov))
        ui.selectHistoryMonth(nov, YearMonth.of(2026, 9))
        assertEquals(YearMonth.of(2026, 9), ui.historyMonth(nov))
        assertEquals(dec, ui.historyMonth(dec))
    }
}
