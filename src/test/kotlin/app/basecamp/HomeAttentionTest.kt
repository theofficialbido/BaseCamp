package app.basecamp

import app.basecamp.budget.AtRisk
import app.basecamp.budget.CategoryLine
import app.basecamp.budget.PhoneSummary
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class HomeAttentionTest {
    private fun summary(categories: List<CategoryLine>, atRisk: List<AtRisk> = emptyList()) = PhoneSummary(
        YearMonth.of(2026, 11), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), 1000.0, 0.0, 0.0, 3000.0, 0.0, 50.0, 10, null, categories, atRisk,
    )

    @Test fun homeOnlyPromisesToFinishWithinPlanWhenTheForecastSaysSo() {
        val s = summary(emptyList())
        assertEquals(null, paceNote(s))   // too early in the month for a forecast
        assertEquals("On pace to finish within plan." to false, paceNote(s.copy(projectedSpend = 2900.0)))
        assertEquals("On pace to go over this month's plan" to true, paceNote(s.copy(projectedSpend = 3100.0)))
        assertEquals("Over this month's plan" to true, paceNote(s.copy(spent = 3050.0, projectedSpend = 3100.0)))
        assertEquals(null, paceNote(s.copy(planned = 0.0, projectedSpend = 500.0)))
        assertEquals("Food is on pace to go over plan" to true, paceNote(s.copy(projectedSpend = 2900.0, atRisk = listOf(AtRisk("Food", 2.0, 1.0)))))
    }

    @Test fun unplannedSpendingIsListedAndNoCategoryTwice() {
        val lines = budgetAttention(
            summary(
                listOf(
                    CategoryLine("Food", 1000.0, 850.0, "WATCH"), CategoryLine("Taxi", 1000.0, 900.0, "WATCH"),
                    CategoryLine("Gifts", 0.0, 400.0, "UNPLANNED"), CategoryLine("Rent", 1000.0, 100.0, "OK"),
                ),
                listOf(AtRisk("Food", 1200.0, 1000.0)),
            ),
        ).map { it.text }
        assertEquals(
            listOf("Taxi is close to its plan (90% of 1,000 EGP)", "Gifts has 400 EGP spent but no plan", "Food is on pace to go over plan this month"),
            lines,
        )
    }

    @Test fun aWarningFixedInSettingsStillBelongsToItsProject() {
        val stale = Attention("ToDo phone is stale", Warn, Page.SETTINGS, project = Page.TASKS)
        val over = Attention("Food is over plan", Bad, Page.BUDGET, 0)
        val own = Attention("BaseCamp has changed", Warn, Page.SETTINGS)
        val all = listOf(stale, over, own)
        assertEquals(listOf(stale), all.about(Page.TASKS))
        assertEquals(listOf(over), all.about(Page.BUDGET))
        assertEquals(all, all.about(null))
    }
}
