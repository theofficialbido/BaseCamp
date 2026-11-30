package com.bido.basecamp

import com.bido.basecamp.budget.AccountRow
import com.bido.basecamp.budget.BudgetCalc
import com.bido.basecamp.budget.BudgetState
import com.bido.basecamp.budget.ClosingRow
import com.bido.basecamp.budget.IncomeRow
import com.bido.basecamp.budget.LogRow
import com.bido.basecamp.budget.PhoneFigures
import com.bido.basecamp.budget.TrackerRow
import com.fasterxml.jackson.databind.JsonNode

/**
 * Turns the phone's version 2 snapshot (BudgetSync/docs/sync-contract-v2.md) into the model the dashboard pages use.
 * Transfers are dropped (they are neither spending nor income). Fields with no version 2 equivalent get a neutral value.
 */
fun BudgetState.Companion.fromSnapshotV2(root: JsonNode): BudgetState {
    fun JsonNode.str(name: String) = path(name).let { if (it.isNull || it.isMissingNode) "" else it.asText("") }
    fun JsonNode.dbl(name: String) = path(name).asDouble(0.0)
    fun ratio(actual: Double, planned: Double) = if (planned == 0.0) 0.0 else actual / planned

    val sum = root.path("summary")
    val entries = root.path("entries").filter { it.isObject && it.str("kind") != "TRANSFER" }
    // The row is only an ordering key here (there is no workbook row any more): the entry's position in the snapshot.
    val log = entries.withIndex().filter { it.value.str("kind") != "INCOME" }.map { (i, e) ->
        LogRow(i + 1, e.str("day").ifBlank { null }, e.str("category"), e.str("description").ifBlank { e.str("place") }, e.dbl("amount"))
    }
    val incomeLog = entries.withIndex().filter { it.value.str("kind") == "INCOME" }.map { (i, e) ->
        IncomeRow(i + 1, e.str("day").ifBlank { null }, e.str("description").ifBlank { e.str("place") }.ifBlank { "Income" }, e.dbl("amount"))
    }

    val phoneCategories = sum.path("categories")
    val rows = if (phoneCategories.isArray && phoneCategories.size() > 0) {
        phoneCategories.map {
            TrackerRow(it.str("name"), it.dbl("planned"), it.dbl("actual"), ratio(it.dbl("actual"), it.dbl("planned")), it.str("status").ifBlank { "OK" })
        }
    } else {
        // No summary: plans only; the pages work out the actuals from the entries.
        root.path("categories").map { TrackerRow(it.str("name"), it.dbl("planned"), 0.0, 0.0, "OK") }
    }
    val planned = if (sum.has("planned")) sum.dbl("planned") else rows.sumOf { it.planned }
    val spent = if (sum.has("spent")) sum.dbl("spent") else rows.sumOf { it.actual }
    val received = sum.dbl("received")

    return BudgetState(
        month = sum.str("month"),
        categories = rows.map { it.category },
        log = log,
        incomeLog = incomeLog,
        tracker = rows,
        total = TrackerRow("Total", planned, spent, ratio(spent, planned), BudgetCalc.status(planned, spent, 0.8, 1.0)),
        income = received,
        // The phone has no income plan, so there is nothing honest to put here.
        plannedIncome = 0.0,
        leftAfterActual = sum.dbl("leftToSpend"),
        incomeReceived = received,
        // The phone keeps one list of categories, so there is no separate "extras" sheet.
        extras = emptyList(),
        // The phone's own WATCH / OVER thresholds (80 % and 100 % of plan).
        watchAt = 0.8,
        overAt = 1.0,
        closings = root.path("closings").map { ClosingRow(it.str("month"), it.path("reset").asBoolean(false), it.dbl("invested"), it.dbl("splurged")) },
        accounts = root.path("accounts").map { AccountRow(it.str("name"), it.path("hub").asBoolean(false), it.dbl("balance")) },
        phone = if (sum.isObject && sum.has("leftToSpend") && sum.str("month").isNotBlank()) {
            PhoneFigures(sum.str("month"), sum.dbl("leftToSpend"), sum.dbl("carriedIn"))
        } else null,
    )
}
