package app.basecamp

import app.budgetsync.helper.BOOK_DATES
import app.budgetsync.helper.ClosingRow
import app.budgetsync.helper.EntryChange
import app.budgetsync.helper.EntryRef
import app.budgetsync.helper.NewCategory
import app.budgetsync.helper.NewExpense
import app.budgetsync.helper.PlanChange
import com.fasterxml.jackson.databind.JsonNode
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.time.LocalDate

private const val LIMIT = 16 * 1024 * 1024

/** The whole request body, or null when it is over 16 MB (a declared length is checked first, then what arrives). */
internal fun readLimited(ex: HttpExchange): ByteArray? {
    val declared = ex.requestHeaders.getFirst("Content-Length")?.toLongOrNull()
    if (declared != null && declared > LIMIT) return null
    val bytes = ex.requestBody.readNBytes(LIMIT + 1)
    return if (bytes.size > LIMIT) null else bytes
}

internal fun rawReply(ex: HttpExchange, code: Int, json: String) {
    val bytes = json.toByteArray(Charsets.UTF_8)
    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
    ex.sendResponseHeaders(code, bytes.size.toLong())
    ex.responseBody.use { it.write(bytes) }
}

private fun bookDate(text: String): LocalDate =
    LocalDate.parse(text).also { require(it in BOOK_DATES) { "date is out of range" } }

/** The routes that change the workbook: expenses, entry edits, plans, categories and month-end decisions. */
internal fun registerWrites(
    s: HttpServer, prefix: String, svc: () -> BudgetService,
    guard: (HttpExchange, () -> Unit) -> Unit, onChanged: () -> Unit,
    json: (HttpExchange, Int, Any) -> Unit, array: (HttpExchange) -> JsonNode?,
) {
    s.createContext("$prefix/entries") { ex ->
        guard(ex) {
            if (ex.requestMethod != "POST") { json(ex, 405, mapOf("error" to "POST only")); return@guard }
            val bytes = readLimited(ex) ?: run { json(ex, 413, mapOf("ok" to false, "error" to "too large")); return@guard }
            val n = svc().mapper.readTree(bytes)
            val ref = EntryRef(
                n.path("sheet").asText(""), n.path("row").asInt(-1),
                n.path("expectDate").takeIf { !it.isMissingNode && !it.isNull }?.asText(),
                n.path("expectAmount").takeIf { !it.isMissingNode && !it.isNull }?.asDouble(),
            )
            when (ex.requestURI.path) {
                "$prefix/entries/delete" -> json(ex, 200, mapOf("status" to svc().book.deleteEntry(ref, svc().ledger)))
                "$prefix/entries/update" -> {
                    val amount = n.path("amount").asDouble(Double.NaN)
                    require(amount.isFinite() && amount > 0) { "amount must be positive" }
                    val change = EntryChange(
                        ref, bookDate(n.path("date").asText()), n.path("category").asText("").trim(),
                        n.path("description").asText("").trim(), amount,
                    )
                    json(ex, 200, mapOf("status" to svc().book.updateEntry(change)))
                }
                else -> json(ex, 404, mapOf("error" to "unknown"))
            }
            onChanged()
        }
    }
    s.createContext("$prefix/closings") { ex ->
        guard(ex) {
            val root = array(ex) ?: return@guard
            val items = root.map { n ->
                ClosingRow(n.path("month").asText(""), n.path("reset").asBoolean(false), n.path("invested").asDouble(0.0), n.path("splurged").asDouble(0.0))
            }
            json(ex, 200, mapOf("results" to svc().book.setClosings(items)))
            onChanged()
        }
    }
    s.createContext("$prefix/plans") { ex ->
        guard(ex) {
            val root = array(ex) ?: return@guard
            val items = root.map { n -> PlanChange(n.path("name").asText(""), n.path("planned").asDouble(Double.NaN)) }
            json(ex, 200, mapOf("results" to svc().book.setPlans(items)))
            onChanged()
        }
    }
    s.createContext("$prefix/categories") { ex ->
        guard(ex) {
            val root = array(ex) ?: return@guard
            val items = root.map { n -> NewCategory(n.path("name").asText(""), n.path("planned").asDouble(0.0)) }
            json(ex, 200, mapOf("results" to svc().book.addCategories(items)))
            onChanged()
        }
    }
    s.createContext("$prefix/expenses") { ex ->
        guard(ex) {
            val root = array(ex) ?: return@guard
            val items = root.map { n ->
                val id = n.path("id").asText("").also { require(it.isNotBlank()) { "id required" } }
                val amount = n.path("amount").asDouble(Double.NaN)
                require(amount.isFinite() && amount > 0) { "amount must be positive" }
                NewExpense(
                    id, bookDate(n.path("date").asText()), n.path("category").asText("").trim(),
                    n.path("description").asText("").trim(), amount,
                )
            }
            json(ex, 200, mapOf("results" to svc().book.append(items, svc().ledger)))
            onChanged()
        }
    }
}
