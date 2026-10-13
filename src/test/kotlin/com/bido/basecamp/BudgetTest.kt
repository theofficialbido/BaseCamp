package com.bido.basecamp

import com.bido.basecamp.budget.BudgetCalc
import com.bido.basecamp.budget.BudgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.YearMonth

class BudgetTest {
    @get:Rule val tmp = TemporaryFolder()

    private val sample = """
        {"month":"2026-10","categories":["Breakfast","Going out"],
         "log":[
           {"row":2,"date":"2026-09-10","category":"Breakfast","description":"Cafe","amount":100.0},
           {"row":3,"date":"2026-10-02","category":"Breakfast","description":"Cafe","amount":150.0},
           {"row":4,"date":"2026-10-03","category":"Going out","description":"Cinema","amount":400.0},
           {"row":5,"date":"2026-10-04","category":"Gone","description":"Mystery","amount":50.0}],
         "incomeLog":[
           {"row":2,"date":"2026-09-01","source":"Job","amount":1000.0},
           {"row":3,"date":"2026-10-01","source":"Job","amount":2000.0}],
         "tracker":[
           {"category":"Breakfast","planned":300.0,"actual":150.0,"percent":0.5,"status":"OK"},
           {"category":"Going out","planned":500.0,"actual":400.0,"percent":0.8,"status":"WATCH"},
           {"category":"Other","planned":100.0,"actual":0.0,"percent":0.0,"status":"OK"}],
         "total":{"category":"Total","planned":900.0,"actual":550.0,"percent":0.61,"status":"OK"},
         "income":2000.0,"plannedIncome":2000.0,"leftAfterActual":1450.0,"incomeReceived":2000.0,
         "extras":[],"watchAt":0.8,"overAt":1.0,
         "closings":[{"month":"2026-09","reset":true,"invested":300.0,"splurged":100.0}]}
    """.trimIndent()

    @Test
    fun parsesHelperState() {
        val s = BudgetState.parse(sample)
        assertEquals(4, s.log.size)
        assertEquals(2, s.incomeLog.size)
        assertEquals(500.0, s.tracker[1].planned, 0.0)
        assertTrue(s.closings.single().reset)
        // it survives the on-disk cache round trip
        assertEquals(s, BudgetState.parse(s.toJson().toString()))
    }

    @Test
    fun summarizesMonthWithOrphansUnderOther() {
        val s = BudgetState.parse(sample)
        val e = BudgetCalc.entries(s)
        val sum = BudgetCalc.summarize(s, e, YearMonth.of(2026, 10), BudgetCalc.closings(s))
        assertEquals(150.0, sum.categories.first { it.name == "Breakfast" }.actual, 0.0)
        assertEquals("WATCH", sum.categories.first { it.name == "Going out" }.status)
        assertEquals(50.0, sum.categories.first { it.name == "Other" }.actual, 0.0)
        assertEquals(600.0, sum.total.actual, 0.0)
        assertEquals(2000.0, sum.incomeReceived, 0.0)
    }

    @Test
    fun monthEndResetStartsFromZero() {
        val s = BudgetState.parse(sample)
        val e = BudgetCalc.entries(s)
        val oct = YearMonth.of(2026, 10)
        assertEquals(0.0, BudgetCalc.openingFor(e, BudgetCalc.closings(s), oct), 0.0)
        // without the decision, September's 900 left carries into October
        assertEquals(900.0, BudgetCalc.openingFor(e, emptyList(), oct), 0.0)
    }

    @Test
    fun projectionNeedsFiveDays() {
        val s = BudgetState.parse(sample)
        val e = BudgetCalc.entries(s)
        val c = BudgetCalc.closings(s)
        assertNull(BudgetCalc.forecast(s, e, LocalDate.of(2026, 10, 4), c).projectedTotal)
        assertNotNull(BudgetCalc.forecast(s, e, LocalDate.of(2026, 10, 10), c).projectedTotal)
    }

    @Test
    fun mapsHelperStateForTheDashboard() {
        val parsed = BudgetState.parse(sample)
        val helper = com.bido.budgetsync.helper.State(
            month = "2026-10", categories = listOf("Breakfast"),
            log = listOf(com.bido.budgetsync.helper.LogRow(2, "2026-10-02", "Breakfast", "Cafe", 150.0)),
            incomeLog = listOf(com.bido.budgetsync.helper.IncomeRow(2, "2026-10-01", "Job", 2000.0)),
            tracker = listOf(com.bido.budgetsync.helper.TrackerRow("Breakfast", 300.0, 150.0, 0.5, "OK")),
            total = com.bido.budgetsync.helper.TrackerRow("Total", 300.0, 150.0, 0.5, "OK"),
            income = 2000.0, plannedIncome = 2000.0, leftAfterActual = 1850.0, incomeReceived = 2000.0,
            extras = emptyList(), watchAt = 0.8, overAt = 1.0,
            closings = listOf(com.bido.budgetsync.helper.ClosingRow("2026-09", true, 300.0, 100.0)),
        )
        val s = BudgetState.fromHelper(helper)
        assertEquals("Cafe", s.log.single().description)
        assertEquals(2000.0, s.incomeLog.single().amount ?: 0.0, 0.0)
        assertEquals(1850.0, s.leftAfterActual, 0.0)
        assertTrue(s.closings.single().reset)
        assertEquals(parsed.tracker.first().category, s.tracker.single().category)
    }
}
