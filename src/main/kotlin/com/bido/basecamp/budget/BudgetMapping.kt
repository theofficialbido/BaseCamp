package com.bido.basecamp.budget

import com.bido.basecamp.theme.PhoneTheme
import com.bido.basecamp.theme.ThemeSource
import com.fasterxml.jackson.databind.JsonNode
import java.time.LocalDate
import java.time.YearMonth

/**
 * Reads the phone's version 2 snapshot (BudgetSync/docs/sync-contract-v2.md) into [PhoneBudget]. Tolerant by design:
 * unknown fields are ignored, and every field added for mirroring (accounts[].look, categories[].order / colorIndex /
 * emoji, theme) may be missing, as it is from phones older than 1.20.
 */
object BudgetMapping {
    private fun JsonNode.str(name: String): String = path(name).let { if (it.isNull || it.isMissingNode || it.isContainerNode) "" else it.asText("") }
    private fun JsonNode.strOrNull(name: String): String? = str(name).ifBlank { null }
    private fun JsonNode.dbl(name: String): Double = path(name).let { if (it.isNumber || it.isTextual) it.asDouble(0.0) else 0.0 }
    private fun JsonNode.dblOrNull(name: String): Double? = path(name).let { if (it.isNumber) it.asDouble() else null }
    private fun JsonNode.intOrNull(name: String): Int? = path(name).let { if (it.isIntegralNumber || (it.isNumber && it.canConvertToInt())) it.asInt() else null }
    private fun JsonNode.objects(name: String): List<JsonNode> = path(name).let { a -> if (a.isArray) a.filter { it.isObject } else emptyList() }
    private fun day(text: String?): LocalDate? = text?.let { runCatching { LocalDate.parse(it.trim().take(10)) }.getOrNull() }

    fun fromSnapshot(root: JsonNode): PhoneBudget {
        val accounts = root.objects("accounts").map { a ->
            val name = a.str("name")
            val look = a.path("look")
            PhoneAccount(
                name = name,
                hub = a.path("hub").asBoolean(false),
                openingBalance = a.dbl("openingBalance"),
                openingDay = day(a.str("openingDay")),
                balance = a.dbl("balance"),
                look = if (look.isObject) {
                    AccountLooks.resolve(name, look.strOrNull("kind"), look.strOrNull("icon"), look.strOrNull("color"), look.strOrNull("emoji"), look.strOrNull("image"))
                } else AccountLooks.default(name),
            )
        }.filter { it.name.isNotBlank() }

        val entries = root.objects("entries").mapIndexed { i, e ->
            val category = e.str("category")
            val kind = EntryKind.of(e.strOrNull("kind"), category)
            PhoneEntry(
                id = e.str("id").ifBlank { "entry-$i" },
                day = day(e.str("day")),
                kind = kind,
                category = category.ifBlank { if (kind == EntryKind.INCOME) INCOME else if (kind == EntryKind.TRANSFER) TRANSFER else OTHER },
                description = e.str("description"),
                place = e.str("place"),
                amount = e.dbl("amount"),
                account = e.strOrNull("account"),
                toAccount = if (kind == EntryKind.TRANSFER) e.strOrNull("toAccount") else null,
                source = e.str("source").ifBlank { "MANUAL" },
                createdAt = e.path("createdAt").asLong(0L),
            )
        }

        // The array is sent in the user's order; `order` (1.20+) wins when present, and anything without one keeps its place after.
        val categories = root.objects("categories").withIndex()
            .map { (i, c) -> Triple(i, c, c.intOrNull("order")) }
            .filter { it.second.str("name").isNotBlank() }
            .sortedWith(compareBy<Triple<Int, JsonNode, Int?>> { it.third ?: Int.MAX_VALUE }.thenBy { it.first })
            .map { (_, c, order) ->
                val name = c.str("name")
                PhoneCategory(name, c.dbl("planned"), CategoryEmoji.clean(c.str("emoji")), order, CategoryColors.index(name, c.intOrNull("colorIndex")))
            }

        val closings = root.objects("closings").map { Closing(it.str("month"), it.path("reset").asBoolean(false), it.dbl("invested"), it.dbl("splurged")) }

        val today = day(root.str("today"))
        return PhoneBudget(
            appVersion = root.str("appVersion"),
            generatedAt = root.path("generatedAt").asLong(0L),
            today = today,
            accounts = accounts,
            entries = entries,
            categories = categories,
            closings = closings,
            summary = summary(root.path("summary"), categories),
            theme = theme(root.path("theme")),
        )
    }

    private fun summary(s: JsonNode, categories: List<PhoneCategory>): PhoneSummary? {
        if (!s.isObject) return null
        val month = runCatching { YearMonth.parse(s.str("month")) }.getOrNull() ?: return null
        val lines = s.objects("categories").filter { it.str("name").isNotBlank() }.map {
            val planned = it.dbl("planned")
            val actual = it.dbl("actual")
            CategoryLine(it.str("name"), planned, actual, it.strOrNull("status") ?: BudgetRules.status(planned, actual))
        }
        return PhoneSummary(
            month = month,
            monthStart = day(s.str("monthStart")) ?: month.atDay(1),
            monthEnd = day(s.str("monthEnd")) ?: month.atEndOfMonth(),
            leftToSpend = s.dbl("leftToSpend"),
            received = s.dbl("received"),
            spent = s.dblOrNull("spent") ?: lines.sumOf { it.actual },
            planned = s.dblOrNull("planned") ?: lines.sumOf { it.planned },
            spentToday = s.dbl("spentToday"),
            safePerDay = s.dbl("safePerDay"),
            daysLeft = s.intOrNull("daysLeft") ?: 0,
            projectedSpend = s.dblOrNull("projectedSpend"),
            categories = ordered(lines, categories),
            atRisk = s.objects("atRisk").map { AtRisk(it.str("name"), it.dbl("projected"), it.dbl("planned")) },
        )
    }

    /** The summary's lines in the categories' order; lines the category list does not name keep their place after. */
    fun ordered(lines: List<CategoryLine>, categories: List<PhoneCategory>): List<CategoryLine> {
        val rank = categories.withIndex().associate { (i, c) -> c.name.trim().lowercase() to i }
        return lines.withIndex()
            .sortedWith(compareBy<IndexedValue<CategoryLine>> { rank[it.value.name.trim().lowercase()] ?: Int.MAX_VALUE }.thenBy { it.index })
            .map { it.value }
    }

    private fun theme(t: JsonNode): PhoneTheme? {
        if (!t.isObject) return null
        val theme = PhoneTheme(
            mode = ThemeSource.parseMode(t.strOrNull("mode")),
            preset = t.strOrNull("preset")?.lowercase(),
            accent = ThemeSource.parseHex(t.strOrNull("accent")),
            bannerStart = ThemeSource.parseHex(t.strOrNull("bannerStart")),
            bannerEnd = ThemeSource.parseHex(t.strOrNull("bannerEnd")),
            dynamicColor = t.path("dynamicColor").asBoolean(false),
        )
        return theme.takeIf { it != PhoneTheme() }
    }
}
