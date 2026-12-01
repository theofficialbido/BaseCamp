package com.bido.basecamp.budget

import java.time.LocalDate
import java.time.YearMonth

/** A month in the History chart. */
data class MonthPoint(val month: YearMonth, val spent: Double, val income: Double, val planned: Double)

/** Entries of one description in a category, as the phone's category page groups them ("Where it went"). */
data class EntryGroup(val label: String, val entries: List<PhoneEntry>) {
    val total: Double get() = entries.sumOf { it.amount }
}

/**
 * What the Budget pages show, worked out once per snapshot and day. The current month is always the phone's own
 * summary, quoted as given. Earlier months (History) are added up from the entries with the phone's rules: transfers
 * left out, an unknown category counted under Other, statuses at 80 % and 100 % of plan, months bounded the way the
 * phone bounds them (the current month may start early; earlier months start on the 1st, since the snapshot does not
 * carry their start days).
 */
class BudgetView(val budget: PhoneBudget, val today: LocalDate) {
    val summary: PhoneSummary? = budget.summary

    val bounds: MonthBounds = summary?.let { s ->
        MonthBounds(mapOf(s.month to s.monthStart, s.month.plusMonths(1) to s.monthEnd.plusDays(1)))
    } ?: MonthBounds.CALENDAR

    /** The phone's current month. */
    val month: YearMonth = summary?.month ?: bounds.monthOf(budget.today ?: today)

    /** Left to spend: the total of the four account balances, exactly as the phone sent it (null before any summary). */
    val leftToSpend: Double? = summary?.leftToSpend

    /** This month's categories in the phone's order, with the phone's figures. */
    val lines: List<CategoryLine> = lines(month)

    private val dated = budget.entries.filter { it.day != null }

    fun monthOf(e: PhoneEntry): YearMonth? = e.day?.let { bounds.monthOf(it) }

    fun entriesIn(m: YearMonth): List<PhoneEntry> = newestFirst(dated.filter { bounds.monthOf(it.day!!) == m })

    /** The month's category lines: the phone's for the current month, worked out from the entries for any other. */
    fun lines(m: YearMonth): List<CategoryLine> {
        summary?.takeIf { it.month == m }?.let { return it.categories }
        val spending = dated.filter { it.isSpending && bounds.monthOf(it.day!!) == m }
        val known = budget.categories.map { it.name.trim().lowercase() }.toSet()
        val orphans = spending.filter { it.category.trim().lowercase() !in known }.sumOf { it.amount }
        val lines = budget.categories.map { c ->
            var actual = spending.filter { it.category.equals(c.name, true) }.sumOf { it.amount }
            if (c.name.equals(OTHER, true)) actual += orphans
            CategoryLine(c.name, c.planned, actual, BudgetRules.status(c.planned, actual))
        }
        return if (orphans > 0 && budget.categories.none { it.name.equals(OTHER, true) }) {
            lines + CategoryLine(OTHER, 0.0, orphans, BudgetRules.status(0.0, orphans))
        } else lines
    }

    fun spent(m: YearMonth): Double = summary?.takeIf { it.month == m }?.spent ?: lines(m).sumOf { it.actual }

    fun received(m: YearMonth): Double = summary?.takeIf { it.month == m }?.received
        ?: dated.filter { it.isIncome && bounds.monthOf(it.day!!) == m }.sumOf { it.amount }

    fun planned(m: YearMonth): Double = summary?.takeIf { it.month == m }?.planned ?: budget.categories.sumOf { it.planned }

    /** The [count] months ending with the current one, oldest first. */
    fun history(count: Int = 6): List<MonthPoint> = (count - 1 downTo 0).map { back ->
        val m = month.minusMonths(back.toLong())
        MonthPoint(m, spent(m), received(m), planned(m))
    }

    /** The entries of [category] in [m], newest first. */
    fun categoryEntries(category: String, m: YearMonth): List<PhoneEntry> {
        val isOther = category.equals(OTHER, true)
        val names = budget.categories.map { it.name.trim().lowercase() }.toSet()
        return entriesIn(m).filter {
            it.category.equals(category, true) ||
                // Other also collects spending whose category no longer exists, as on the phone.
                (isOther && it.isSpending && it.category.trim().lowercase() !in names)
        }
    }

    /** Entries paid from or into [account], and transfers arriving in it, newest first (the phone's account page). */
    fun accountEntries(account: String): List<PhoneEntry> = newestFirst(
        budget.entries.filter { it.account.equals(account, true) || (it.isTransfer && it.toAccount.equals(account, true)) },
    )

    /** Newest first, as the phone lists them: by day, then by when they were saved. */
    fun newestFirst(list: List<PhoneEntry>): List<PhoneEntry> =
        list.sortedWith(compareByDescending<PhoneEntry> { it.day ?: LocalDate.MIN }.thenByDescending { it.createdAt })

    /** Spending per day from [from] to [to] inclusive, zero-filled (transfers and income left out). */
    fun spendBetween(from: LocalDate, to: LocalDate): List<Double> {
        val byDay = dated.filter { it.isSpending && !it.day!!.isBefore(from) && !it.day.isAfter(to) }
            .groupBy { it.day!! }.mapValues { (_, v) -> v.sumOf { it.amount } }
        return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { byDay[it] ?: 0.0 }.toList()
    }

    /** Spending per day of the current month so far. */
    fun dailySpendThisMonth(): List<Double> {
        val start = bounds.start(month)
        val end = minOf(bounds.end(month), today)
        return if (end.isBefore(start)) emptyList() else spendBetween(start, end)
    }

    companion object {
        /** Entries grouped under their day, keeping the order given. */
        fun byDay(list: List<PhoneEntry>): List<Pair<LocalDate?, List<PhoneEntry>>> {
            val out = ArrayList<Pair<LocalDate?, MutableList<PhoneEntry>>>()
            list.forEach { e -> if (out.isEmpty() || out.last().first != e.day) out += e.day to mutableListOf(e) else out.last().second += e }
            return out
        }

        /** Entries grouped by description (case-insensitive), biggest total first. */
        fun groups(list: List<PhoneEntry>): List<EntryGroup> =
            list.groupBy { it.title.trim().lowercase() }
                .map { (_, l) -> EntryGroup(l.first().title.ifBlank { "(no description)" }, l) }
                .sortedByDescending { it.total }
    }
}
