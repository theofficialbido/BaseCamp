package com.bido.basecamp

import com.bido.basecamp.budget.BudgetState
import com.bido.basecamp.budget.ClosingRow
import com.bido.basecamp.budget.IncomeRow
import com.bido.basecamp.budget.LogRow
import com.bido.basecamp.budget.TrackerRow
import com.bido.budgetsync.helper.ClosingRow as HelperClosing
import com.bido.budgetsync.helper.State as HelperState
import com.bido.budgetsync.helper.TrackerRow as HelperTracker

/** Turns what the in-process workbook reader returns into the model the dashboard pages use. */
fun BudgetState.Companion.fromHelper(s: HelperState): BudgetState {
    fun t(r: HelperTracker) = TrackerRow(r.category, r.planned, r.actual, r.percent, r.status)
    fun c(r: HelperClosing) = ClosingRow(r.month, r.reset, r.invested, r.splurged)
    return BudgetState(
        month = s.month,
        categories = s.categories,
        log = s.log.map { LogRow(it.row, it.date, it.category, it.description, it.amount) },
        incomeLog = s.incomeLog.map { IncomeRow(it.row, it.date, it.source, it.amount) },
        tracker = s.tracker.map(::t),
        total = t(s.total),
        income = s.income,
        plannedIncome = s.plannedIncome,
        leftAfterActual = s.leftAfterActual,
        incomeReceived = s.incomeReceived,
        extras = s.extras.map(::t),
        watchAt = s.watchAt,
        overAt = s.overAt,
        closings = s.closings.map(::c),
    )
}
