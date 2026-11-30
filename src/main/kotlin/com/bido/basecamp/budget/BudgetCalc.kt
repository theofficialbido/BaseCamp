package com.bido.basecamp.budget

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

// Mirrors BudgetSync/app/.../data/Calc.kt so the desktop shows the same numbers as the phone.
// The phone-only inputs (unsynced Room entries, custom categories, plan overrides) are dropped:
// the desktop only sees what the phone sent in its snapshot. If the rules change in Calc.kt, change them here too.

const val INCOME_CATEGORY = "Income"

data class Entry(
    val date: LocalDate?,
    val category: String,
    val description: String,
    val amount: Double,
    val sheet: String,
    val row: Int,
) {
    val isIncome get() = sheet == "Income" || category.equals(INCOME_CATEGORY, ignoreCase = true)
}

data class CategorySummary(val name: String, val planned: Double, val actual: Double, val percent: Double, val status: String, val extra: Boolean = false)

data class MonthSummary(
    val month: YearMonth,
    val categories: List<CategorySummary>,
    val total: CategorySummary,
    val incomeReceived: Double,
    val carriedIn: Double,
    val left: Double,
)

data class Closing(val month: YearMonth, val reset: Boolean, val invested: Double, val splurged: Double)
data class PendingClose(val month: YearMonth, val balance: Double)
data class CategoryPace(val name: String, val planned: Double, val actual: Double, val projected: Double)

data class Forecast(
    val daysLeft: Int,
    val remainingPlan: Double,
    val leftToSpend: Double,
    val safePerDay: Double,
    val projectedTotal: Double?,
    val plannedTotal: Double,
    val atRisk: List<CategoryPace>,
)

data class MonthPoint(val month: YearMonth, val spent: Double, val income: Double, val planned: Double, val left: Double)
data class DayPoint(val date: LocalDate, val spent: Double)
data class TopItem(val label: String, val total: Double, val count: Int)

/** Everything the Budget pages and the Home card need, worked out once per state. */
data class BudgetAnalysis(
    val state: BudgetState,
    val entries: List<Entry>,
    val closings: List<Closing>,
    val month: YearMonth,
    val summary: MonthSummary,
    val forecast: Forecast,
    val history: List<MonthPoint>,
    val pending: PendingClose?,
    val today: LocalDate,
) {
    val spentToday: Double
        get() = entries.filter { !it.isIncome && it.date == today }.sumOf { it.amount }
}

object BudgetCalc {
    fun analyze(state: BudgetState, today: LocalDate = LocalDate.now()): BudgetAnalysis {
        val entries = entries(state)
        val closings = closings(state)
        val month = YearMonth.from(today)
        var summary = summarize(state, entries, month, closings)
        var forecast = forecast(state, entries, today, closings)
        var history = history(state, entries, month, 6, closings)
        // The phone's own "left to spend" for the current month is quoted as is, so BaseCamp never disagrees with the app.
        val phone = state.phone?.takeIf { it.month == month.toString() }
        if (phone != null) {
            summary = summary.copy(carriedIn = phone.carriedIn, left = phone.leftToSpend)
            forecast = forecast.copy(
                leftToSpend = phone.leftToSpend,
                safePerDay = phone.leftToSpend.coerceAtLeast(0.0) / forecast.daysLeft.coerceAtLeast(1),
            )
            history = history.map { if (it.month == month) it.copy(left = phone.leftToSpend) else it }
        }
        return BudgetAnalysis(
            state = state,
            entries = entries,
            closings = closings,
            month = month,
            summary = summary,
            forecast = forecast,
            history = history,
            pending = pendingClose(entries, closings, month),
            today = today,
        )
    }

    fun entries(state: BudgetState): List<Entry> =
        state.log.map { Entry(parse(it.date), it.category, it.description, it.amount ?: 0.0, "Log", it.row) } +
            state.incomeLog.map { Entry(parse(it.date), INCOME_CATEGORY, it.source, it.amount ?: 0.0, "Income", it.row) }

    fun closings(state: BudgetState): List<Closing> = state.closings.mapNotNull { c ->
        runCatching { Closing(YearMonth.parse(c.month), c.reset, c.invested, c.splurged) }.getOrNull()
    }

    fun status(planned: Double, actual: Double, watch: Double, over: Double): String = when {
        planned == 0.0 -> if (actual > 0) "UNPLANNED" else "OK"
        actual / planned >= over -> "OVER"
        actual / planned >= watch -> "WATCH"
        else -> "OK"
    }

    fun summarize(state: BudgetState, entries: List<Entry>, month: YearMonth, closings: List<Closing>): MonthSummary {
        val watch = state.watchAt
        val over = state.overAt
        val base = state.tracker.map { it.category to it.planned }
        val extras = state.extras.map { it.category to it.planned }
        val all = base + extras
        val extraNames = extras.map { it.first }.toSet()

        val inMonth = entries.filter { it.date != null && YearMonth.from(it.date) == month }
        val spending = inMonth.filter { !it.isIncome }
        // A category the plan does not list counts under Other.
        val orphans = spending.filter { s -> all.none { it.first.equals(s.category, true) } }.sumOf { it.amount }

        val lines = all.map { (name, planned) ->
            var actual = spending.filter { it.category.equals(name, true) }.sumOf { it.amount }
            if (name.equals("Other", true)) actual += orphans
            CategorySummary(name, planned, actual, ratio(actual, planned), status(planned, actual, watch, over), name in extraNames)
        }
        val totalPlanned = lines.sumOf { it.planned }
        val totalActual = lines.sumOf { it.actual }
        // Same rule as each category, so a total exactly on plan agrees with its lines (and 0 of 0 is OK, not WATCH).
        val totalStatus = status(totalPlanned, totalActual, watch, over)
        val total = CategorySummary("Total", totalPlanned, totalActual, ratio(totalActual, totalPlanned), totalStatus)
        val income = inMonth.filter { it.isIncome }.sumOf { it.amount }
        val carried = openingFor(entries, closings, month)
        return MonthSummary(month, lines, total, income, carried, carried + income - spending.sumOf { it.amount })
    }

    private fun received(entries: List<Entry>, m: YearMonth) =
        entries.filter { it.isIncome && it.date != null && YearMonth.from(it.date) == m }.sumOf { it.amount }

    private fun spent(entries: List<Entry>, m: YearMonth) =
        entries.filter { !it.isIncome && it.date != null && YearMonth.from(it.date) == m }.sumOf { it.amount }

    private fun firstMonth(entries: List<Entry>): YearMonth? = entries.mapNotNull { it.date }.minOrNull()?.let { YearMonth.from(it) }

    fun openingFor(entries: List<Entry>, closings: List<Closing>, month: YearMonth): Double {
        var m = firstMonth(entries) ?: return 0.0
        var opening = 0.0
        while (m < month) {
            val end = opening + received(entries, m) - spent(entries, m)
            opening = if (closings.any { it.month == m && it.reset }) 0.0 else end
            m = m.plusMonths(1)
        }
        return opening
    }

    fun pendingClose(entries: List<Entry>, closings: List<Closing>, current: YearMonth): PendingClose? {
        var m = firstMonth(entries) ?: return null
        var opening = 0.0
        while (m < current) {
            val end = opening + received(entries, m) - spent(entries, m)
            val closed = closings.any { it.month == m }
            val busy = entries.any { it.date != null && YearMonth.from(it.date) == m }
            if (!closed && busy && Math.abs(end) >= 0.5) return PendingClose(m, end)
            opening = if (closings.any { it.month == m && it.reset }) 0.0 else end
            m = m.plusMonths(1)
        }
        return null
    }

    /** Days of data needed before a month-end projection is shown. */
    const val MIN_DAYS_FOR_PROJECTION = 5

    fun forecast(state: BudgetState, entries: List<Entry>, today: LocalDate, closings: List<Closing>): Forecast {
        val month = YearMonth.from(today)
        val summary = summarize(state, entries, month, closings)
        val elapsed = today.dayOfMonth
        val daysAfterToday = month.lengthOfMonth() - elapsed
        val spending = entries.filter { !it.isIncome && it.date != null && YearMonth.from(it.date) == month && !it.date.isAfter(today) }

        val paces = summary.categories.map { c ->
            val mine = spending.filter { it.category.equals(c.name, true) }
            // One big entry (half the plan or more, like a subscription) is a one-off, not a daily habit.
            val regular = mine.filter { c.planned <= 0 || it.amount < 0.5 * c.planned }.sumOf { it.amount }
            CategoryPace(c.name, c.planned, c.actual, c.actual + regular / elapsed * daysAfterToday)
        }
        val remaining = (summary.total.planned - summary.total.actual).coerceAtLeast(0.0)
        val enough = elapsed >= MIN_DAYS_FOR_PROJECTION
        return Forecast(
            daysLeft = daysAfterToday + 1,
            remainingPlan = remaining,
            leftToSpend = summary.left,
            safePerDay = summary.left.coerceAtLeast(0.0) / (daysAfterToday + 1),
            projectedTotal = if (enough) paces.sumOf { it.projected } else null,
            plannedTotal = summary.total.planned,
            atRisk = if (!enough) emptyList() else paces
                .filter { it.planned > 0 && it.actual < it.planned && it.projected > it.planned }
                .sortedByDescending { it.projected - it.planned }
                .take(3),
        )
    }

    fun history(state: BudgetState, entries: List<Entry>, end: YearMonth, count: Int, closings: List<Closing>): List<MonthPoint> =
        (count - 1 downTo 0).map { back ->
            val m = end.minusMonths(back.toLong())
            val s = summarize(state, entries, m, closings)
            MonthPoint(m, s.total.actual, s.incomeReceived, s.total.planned, s.left)
        }

    // ---- chart helpers ----

    /** Spending per calendar day of the month (zero-filled), stopping at upTo when that falls in the month. */
    fun dailySpend(entries: List<Entry>, month: YearMonth, upTo: LocalDate? = null): List<DayPoint> {
        val byDay = entries.filter { !it.isIncome && it.date != null && YearMonth.from(it.date) == month }
            .groupBy { it.date!! }.mapValues { (_, v) -> v.sumOf { it.amount } }
        val last = if (upTo != null && YearMonth.from(upTo) == month) upTo.dayOfMonth else month.lengthOfMonth()
        return (1..last).map { d -> month.atDay(d).let { DayPoint(it, byDay[it] ?: 0.0) } }
    }

    fun cumulative(days: List<DayPoint>): List<Double> {
        var run = 0.0
        return days.map { run += it.spent; run }
    }

    /** Average spend per weekday over the last few weeks. */
    fun weekdayAverages(entries: List<Entry>, today: LocalDate, weeks: Int = 12): Map<DayOfWeek, Double> {
        val since = today.minusWeeks(weeks.toLong()).plusDays(1)
        val byDay = entries.filter { !it.isIncome && it.date != null && !it.date.isBefore(since) && !it.date.isAfter(today) }
            .groupBy { it.date!! }.mapValues { (_, v) -> v.sumOf { it.amount } }
        val days = generateSequence(since) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }.toList()
        return DayOfWeek.values().associateWith { dow ->
            val mine = days.filter { it.dayOfWeek == dow }
            if (mine.isEmpty()) 0.0 else mine.sumOf { byDay[it] ?: 0.0 } / mine.size
        }
    }

    /** Most spent-on descriptions in the month, grouped case-insensitively. */
    fun topItems(entries: List<Entry>, month: YearMonth, limit: Int = 5): List<TopItem> =
        entries.filter { !it.isIncome && it.date != null && YearMonth.from(it.date) == month }
            .groupBy { it.description.trim().lowercase().ifBlank { it.category.lowercase() } }
            .map { (_, list) ->
                val first = list.first()
                TopItem(first.description.trim().ifBlank { first.category }, list.sumOf { it.amount }, list.size)
            }
            .sortedByDescending { it.total }
            .take(limit)

    /** Spending per day between two dates inclusive, zero-filled. */
    fun spendBetween(entries: List<Entry>, from: LocalDate, to: LocalDate): List<DayPoint> {
        val byDay = entries.filter { !it.isIncome && it.date != null && !it.date.isBefore(from) && !it.date.isAfter(to) }
            .groupBy { it.date!! }.mapValues { (_, v) -> v.sumOf { it.amount } }
        return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { DayPoint(it, byDay[it] ?: 0.0) }.toList()
    }

    private fun ratio(actual: Double, planned: Double) = if (planned == 0.0) 0.0 else actual / planned
    private fun parse(date: String?): LocalDate? = date?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
}
