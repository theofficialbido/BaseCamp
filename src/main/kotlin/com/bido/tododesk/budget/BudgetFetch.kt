package com.bido.tododesk.budget

/** What one read of the budget workbook produced. */
sealed class BudgetFetch {
    data class Ok(val state: BudgetState) : BudgetFetch()
    /** The workbook is open in Excel, so it cannot be read right now. */
    object Busy : BudgetFetch()
    data class Error(val message: String) : BudgetFetch()
}
