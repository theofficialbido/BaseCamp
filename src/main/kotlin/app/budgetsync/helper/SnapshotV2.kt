package app.budgetsync.helper

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Sync version 2 (see BudgetSync/docs/sync-contract-v2.md): the phone pushes its whole state, BaseCamp keeps it as
 * snapshot.json and writes briefs. Never touches the workbook.
 */
object SnapshotStoreV2 {
    /** Stores [rawJson] atomically, writes sync-status.json and the briefs. Returns receivedAt (epoch ms). One sync at a time. */
    @Synchronized
    fun receive(dataDir: Path, rawJson: String, root: JsonNode, receivedAt: Long = System.currentTimeMillis()): Long {
        // Checked before anything is written: a body without them would replace the last good snapshot with nothing.
        for (name in listOf("accounts", "entries")) {
            val list = root.path(name)
            require(list.isArray && list.all { it.isObject }) { "$name must be a list of objects" }
        }
        writeAtomic(dataDir.resolve("snapshot.json"), rawJson)
        val status = ObjectMapper().createObjectNode().apply {
            put("receivedAt", receivedAt)
            put("generatedAt", root.path("generatedAt").asLong(0))
            put("appVersion", root.path("appVersion").asText(""))
            put("version", 2)
        }
        writeAtomic(dataDir.resolve("sync-status.json"), status.toString())
        runCatching { BriefWriterV2.write(dataDir.resolve("briefs"), root, receivedAt) }
            .onFailure { System.err.println("Could not write v2 briefs: $it") }
        return receivedAt
    }
}

/** budget.md (for Claude to read) and budget.json (same facts, structured), rewritten on every v2 sync. */
object BriefWriterV2 {
    private fun money(v: Double) = String.format(Locale.US, "%,.0f", v)
    private fun JsonNode.money() = money(asDouble(0.0))
    private fun JsonNode.text(name: String) = path(name).let { if (it.isNull || it.isMissingNode) "" else it.asText("") }

    private fun entryLine(e: JsonNode): String {
        val kind = e.text("kind")
        val amount = e.path("amount").money()
        val from = e.text("account")
        return when (kind) {
            "TRANSFER" -> "$amount EGP  ${from.ifBlank { "?" }} → ${e.text("toAccount").ifBlank { "?" }}" +
                e.text("description").let { if (it.isBlank()) "" else " ($it)" }
            else -> {
                val bits = listOf(e.text("category"), e.text("description"), e.text("place"), from).filter { it.isNotBlank() }
                (if (kind == "INCOME") "+" else "") + "$amount EGP  " + bits.joinToString(", ")
            }
        }
    }

    fun write(dir: Path, root: JsonNode, receivedAt: Long) {
        val zone = ZoneId.systemDefault()
        val syncedAt = Instant.ofEpochMilli(receivedAt).atZone(zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        val appVersion = root.text("appVersion")
        val sum = root.path("summary")
        val hasSummary = sum.isObject
        val today = root.text("today")
        val entries = root.path("entries").toList()

        val watchStatuses = setOf("WATCH", "OVER", "UNPLANNED")
        val watch = sum.path("categories").filter { it.text("status") in watchStatuses }
        val atRisk = sum.path("atRisk").toList()
        val todays = entries.filter { it.text("day") == today && it.text("kind") == "EXPENSE" }
            .sortedByDescending { it.path("createdAt").asLong(0) }
        // Without a summary the phone sent no total, so add up today's expenses instead of printing 0.
        val spentToday = if (hasSummary) sum.path("spentToday").asDouble(0.0) else todays.sumOf { it.path("amount").asDouble(0.0) }
        val weekStart = runCatching { LocalDate.parse(today).minusDays(6).toString() }.getOrDefault("")
        val recent = entries.filter { it.text("day") >= weekStart && it.text("day") <= today.ifBlank { "9999" } }
            .sortedWith(compareByDescending<JsonNode> { it.text("day") }.thenByDescending { it.path("createdAt").asLong(0) })

        val md = StringBuilder()
        md.appendLine("# Budget")
        md.appendLine()
        md.appendLine("Synced $syncedAt from phone app ${appVersion.ifBlank { "(unknown version)" }}.")
        md.appendLine()
        if (hasSummary) {
            val projected = sum.path("projectedSpend").asDouble(0.0)
            val planned = sum.path("planned").asDouble(0.0)
            md.appendLine("**Left to spend: ${sum.path("leftToSpend").money()} EGP**" +
                if (sum.path("carriedIn").asDouble(0.0) != 0.0) " (includes ${sum.path("carriedIn").money()} carried over)" else "")
            md.appendLine("- Safe to spend per day: ${sum.path("safePerDay").money()} EGP, ${sum.path("daysLeft").asInt()} day(s) left in ${sum.text("month")}")
            if (sum.path("projectedSpend").isNumber) {
                val diff = projected - planned
                md.appendLine("- Projected month spend: ${money(projected)} EGP against a plan of ${money(planned)} EGP (" +
                    (if (diff > 0) "${money(diff)} over plan" else "${money(-diff)} under plan") + ")")
            } else {
                // The phone only projects from day 5 of the month (projectedSpend is null before that).
                md.appendLine("- Projected month spend: not available yet (the phone starts forecasting on day 5); plan ${money(planned)} EGP")
            }
            md.appendLine("- Received ${sum.path("received").money()}, spent ${sum.path("spent").money()} so far this month.")
        } else {
            md.appendLine("The phone sent no summary this time.")
        }
        md.appendLine()
        md.appendLine("## Accounts")
        md.appendLine("| Account | Balance (EGP) |")
        md.appendLine("|---|---:|")
        root.path("accounts").forEach {
            md.appendLine("| ${it.text("name")}${if (it.path("hub").asBoolean(false)) " (hub)" else ""} | ${it.path("balance").money()} |")
        }
        md.appendLine()
        md.appendLine("## Spent today")
        md.appendLine("Total: ${money(spentToday)} EGP")
        todays.forEach { md.appendLine("- " + entryLine(it)) }
        if (todays.isEmpty()) md.appendLine("- Nothing yet.")
        if (hasSummary) {
            md.appendLine()
            md.appendLine("## This month (${sum.text("month")})")
            md.appendLine("| Category | Spent | Plan | Status |")
            md.appendLine("|---|---:|---:|---|")
            sum.path("categories").forEach {
                md.appendLine("| ${it.text("name")} | ${it.path("actual").money()} | ${it.path("planned").money()} | ${it.text("status")} |")
            }
            md.appendLine()
            val parts = watch.map { "${it.text("name")} (${it.text("status")})" } +
                atRisk.map { "${it.text("name")} (at risk: projected ${it.path("projected").money()} of ${it.path("planned").money()})" }
            md.appendLine(if (parts.isEmpty()) "Watch your spending: Nothing to watch right now." else "Watch your spending: " + parts.joinToString(", ") + ".")
        }
        md.appendLine()
        md.appendLine("## Last 7 days")
        recent.forEach { md.appendLine("- ${it.text("day")}  " + entryLine(it)) }
        if (recent.isEmpty()) md.appendLine("- No entries.")
        writeAtomic(dir.resolve("budget.md"), md.toString())

        val out: ObjectNode = ObjectMapper().createObjectNode()
        out.put("version", 2)
        out.put("syncedAt", syncedAt)
        out.put("receivedAt", receivedAt)
        out.put("generatedAt", root.path("generatedAt").asLong(0))
        out.put("appVersion", appVersion)
        out.put("today", today)
        out.set<JsonNode>("accounts", root.path("accounts").deepCopy<JsonNode>())
        out.put("spentToday", spentToday)
        out.putArray("todaysExpenses").also { a -> todays.forEach { a.add(it.deepCopy<JsonNode>()) } }
        if (hasSummary) out.set<JsonNode>("summary", sum.deepCopy<JsonNode>())
        out.putArray("watch").also { a -> watch.forEach { a.add(it.deepCopy<JsonNode>()) } }
        out.putArray("atRisk").also { a -> atRisk.forEach { a.add(it.deepCopy<JsonNode>()) } }
        out.putArray("last7Days").also { a -> recent.forEach { a.add(it.deepCopy<JsonNode>()) } }
        writeAtomic(dir.resolve("budget.json"), out.toPrettyString())
    }
}
