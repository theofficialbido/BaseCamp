package com.bido.basecamp.budget

import org.json.JSONArray
import org.json.JSONObject

/** The budget numbers as the dashboard pages use them; filled from the phone's version 2 snapshot (see BudgetMapping.kt). */
data class LogRow(val row: Int, val date: String?, val category: String, val description: String, val amount: Double?)
data class IncomeRow(val row: Int, val date: String?, val source: String, val amount: Double?)
data class TrackerRow(val category: String, val planned: Double, val actual: Double, val percent: Double, val status: String)
data class ClosingRow(val month: String, val reset: Boolean, val invested: Double, val splurged: Double)
/** One of the phone's accounts, with the balance exactly as the phone reports it (never recomputed here). */
data class AccountRow(val name: String, val hub: Boolean, val balance: Double)
/** The phone's own month figures, which win over the ones worked out from the entries (the phone knows its carry-over choices). */
data class PhoneFigures(val month: String, val leftToSpend: Double, val carriedIn: Double)

data class BudgetState(
    val month: String,
    val categories: List<String>,
    val log: List<LogRow>,
    val incomeLog: List<IncomeRow>,
    val tracker: List<TrackerRow>,
    val total: TrackerRow,
    val income: Double,
    val plannedIncome: Double,
    val leftAfterActual: Double,
    val incomeReceived: Double,
    val extras: List<TrackerRow>,
    val watchAt: Double,
    val overAt: Double,
    val closings: List<ClosingRow>,
    val accounts: List<AccountRow> = emptyList(),
    val phone: PhoneFigures? = null,
) {
    fun toJson(): JSONObject {
        fun tr(t: TrackerRow) = JSONObject().put("category", t.category).put("planned", t.planned)
            .put("actual", t.actual).put("percent", t.percent).put("status", t.status)
        return JSONObject()
            .put("month", month).put("categories", JSONArray(categories))
            .put("log", JSONArray(log.map {
                JSONObject().put("row", it.row).put("date", it.date ?: JSONObject.NULL).put("category", it.category)
                    .put("description", it.description).put("amount", it.amount ?: JSONObject.NULL)
            }))
            .put("incomeLog", JSONArray(incomeLog.map {
                JSONObject().put("row", it.row).put("date", it.date ?: JSONObject.NULL).put("source", it.source)
                    .put("amount", it.amount ?: JSONObject.NULL)
            }))
            .put("tracker", JSONArray(tracker.map(::tr))).put("total", tr(total))
            .put("income", income).put("plannedIncome", plannedIncome).put("leftAfterActual", leftAfterActual)
            .put("incomeReceived", incomeReceived).put("extras", JSONArray(extras.map(::tr)))
            .put("watchAt", watchAt).put("overAt", overAt)
            .put("closings", JSONArray(closings.map {
                JSONObject().put("month", it.month).put("reset", it.reset).put("invested", it.invested).put("splurged", it.splurged)
            }))
    }

    companion object {
        private fun <T> JSONArray?.mapObjects(f: (JSONObject) -> T): List<T> =
            if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it)?.let(f) }

        private fun JSONObject.nullableString(k: String): String? = if (isNull(k)) null else optString(k).ifBlank { null }
        private fun JSONObject.nullableDouble(k: String): Double? = if (isNull(k) || !has(k)) null else optDouble(k)

        private fun tracker(o: JSONObject) = TrackerRow(
            o.optString("category"), o.optDouble("planned", 0.0), o.optDouble("actual", 0.0),
            o.optDouble("percent", 0.0), o.optString("status"),
        )

        fun parse(text: String): BudgetState {
            val o = JSONObject(text.trimStart('﻿'))
            return BudgetState(
                month = o.optString("month"),
                categories = o.optJSONArray("categories").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) } },
                log = o.optJSONArray("log").mapObjects {
                    LogRow(it.optInt("row"), it.nullableString("date"), it.optString("category"), it.optString("description"), it.nullableDouble("amount"))
                },
                incomeLog = o.optJSONArray("incomeLog").mapObjects {
                    IncomeRow(it.optInt("row"), it.nullableString("date"), it.optString("source"), it.nullableDouble("amount"))
                },
                tracker = o.optJSONArray("tracker").mapObjects(::tracker),
                total = o.optJSONObject("total")?.let(::tracker) ?: TrackerRow("Total", 0.0, 0.0, 0.0, "OK"),
                income = o.optDouble("income", 0.0),
                plannedIncome = o.optDouble("plannedIncome", 0.0),
                leftAfterActual = o.optDouble("leftAfterActual", 0.0),
                incomeReceived = o.optDouble("incomeReceived", 0.0),
                extras = o.optJSONArray("extras").mapObjects(::tracker),
                watchAt = o.optDouble("watchAt", 0.8),
                overAt = o.optDouble("overAt", 1.0),
                closings = o.optJSONArray("closings").mapObjects {
                    ClosingRow(it.optString("month"), it.optBoolean("reset"), it.optDouble("invested", 0.0), it.optDouble("splurged", 0.0))
                },
            )
        }
    }
}
