package com.bido.basecamp

import com.bido.basecamp.budget.BudgetCalc
import com.bido.basecamp.budget.BudgetFetch
import com.bido.basecamp.budget.BudgetState
import com.bido.basecamp.budget.PhoneSnapshot
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.YearMonth

/** The Budget pages show the phone's version 2 snapshot, and "Live" means the phone really synced recently. */
class BudgetPhoneTest {
    @get:Rule val tmp = TemporaryFolder()

    private val hour = 60L * 60 * 1000
    private val now = 1_800_000_000_000L
    private fun ok(receivedAt: Long) = BudgetFetch.Ok(BudgetState.fromSnapshotV2(ObjectMapper().readTree(sample(2)))!!, receivedAt)

    private fun sample(version: Int?) = """
        {${if (version != null) "\"version\":$version," else ""}"device":"phone","appVersion":"1.16","generatedAt":1796030869000,"today":"2026-11-30","futureField":1,
         "accounts":[{"name":"QNB","hub":true,"openingBalance":10000,"openingDay":"2026-11-01","balance":7450.5},
                     {"name":"Cash","hub":false,"openingBalance":0,"openingDay":"2026-11-01","balance":850}],
         "entries":[
           {"id":"1","day":"2026-11-29","kind":"EXPENSE","category":"Going out","description":"Dinner","place":"Talabat","amount":320,"account":"Telda"},
           {"id":"2","day":"2026-11-29","kind":"TRANSFER","category":"Transfer","description":"","place":"","amount":500,"account":"QNB","toAccount":"Cash"},
           {"id":"3","day":"2026-11-01","kind":"INCOME","category":"Income","description":"Salary","place":"Acme","amount":15000,"account":"QNB"},
           {"id":"4","day":"2026-11-02","kind":"EXPENSE","category":"Groceries","description":"","place":"Spinneys","amount":1000,"account":"Cash"}],
         "categories":[{"name":"Going out","planned":2000,"emoji":"x"},{"name":"Groceries","planned":1000,"emoji":"y"}],
         "closings":[{"month":"2026-10","reset":true,"invested":5,"splurged":6}],
         "summary":{"month":"2026-11","leftToSpend":2450,"carriedIn":300,"received":15000,"spent":1320,"planned":3000,
           "categories":[{"name":"Going out","planned":2000,"actual":320,"status":"OK"},{"name":"Groceries","planned":1000,"actual":1000,"status":"OVER"}]}}
    """.trimIndent()

    private fun write(name: String, text: String) = tmp.root.toPath().resolve(name).also { java.nio.file.Files.writeString(it, text) }
    private fun status(receivedAt: Long) = write("sync-status.json", """{"receivedAt":$receivedAt,"generatedAt":1,"appVersion":"1.16","version":2}""")

    // ---- freshness ----

    @Test fun nothingOrNoFetchIsWaiting() {
        assertEquals(Freshness.WAITING, budgetFreshness(null, now))
        assertEquals(Freshness.WAITING, budgetFreshness(BudgetFetch.Waiting, now))
    }

    @Test fun liveOnlyWhenTheLastSyncIsUnderTwoHoursOld() {
        assertEquals(Freshness.LIVE, budgetFreshness(ok(now), now))
        assertEquals(Freshness.LIVE, budgetFreshness(ok(now - 2 * hour + 1), now))
        assertEquals(Freshness.STALE, budgetFreshness(ok(now - 2 * hour), now))
        assertEquals(Freshness.STALE, budgetFreshness(ok(now - 3 * 24 * hour), now))
    }

    @Test fun unreadableIsOffline() {
        assertEquals(Freshness.OFFLINE, budgetFreshness(BudgetFetch.Error("bad"), now))
    }

    @Test fun messagesShowTheAgeAndNeverMentionExcel() {
        val stale = budgetFetchMessage(ok(now - 3 * 24 * hour), now)
        assertTrue(stale, stale.contains("Last synced") && stale.contains("3 days ago"))
        listOf(null, BudgetFetch.Waiting, BudgetFetch.Error("x"), ok(now), ok(now - 5 * hour)).forEach {
            val m = budgetFetchMessage(it, now)
            assertTrue(m, !m.contains("Excel", true) && !m.contains("workbook", true))
        }
    }

    // ---- reading the stored files ----

    @Test fun noFilesAndVersionOneAreWaiting() {
        assertEquals(BudgetFetch.Waiting, PhoneSnapshot.read(tmp.root.toPath()))
        write("snapshot.json", sample(null))
        status(now)
        assertEquals(BudgetFetch.Waiting, PhoneSnapshot.read(tmp.root.toPath()))
        write("snapshot.json", sample(1))
        assertEquals(BudgetFetch.Waiting, PhoneSnapshot.read(tmp.root.toPath()))
    }

    @Test fun versionTwoReadsAndUsesReceivedAt() {
        write("snapshot.json", sample(2))
        status(now - hour)
        val r = PhoneSnapshot.read(tmp.root.toPath()) as BudgetFetch.Ok
        assertEquals(now - hour, r.receivedAt)
        assertEquals(Freshness.LIVE, budgetFreshness(r, now))
    }

    @Test fun unparsableOrMissingStatusIsAnError() {
        write("snapshot.json", "{ not json")
        assertTrue(PhoneSnapshot.read(tmp.root.toPath()) is BudgetFetch.Error)
        write("snapshot.json", sample(2))
        assertTrue(PhoneSnapshot.read(tmp.root.toPath()) is BudgetFetch.Error)   // no sync-status.json
        write("sync-status.json", "garbage")
        assertTrue(PhoneSnapshot.read(tmp.root.toPath()) is BudgetFetch.Error)
    }

    // ---- version 2 -> BudgetState ----

    @Test fun mapsSnapshotToBudgetState() {
        val s = BudgetState.fromSnapshotV2(ObjectMapper().readTree(sample(2)))
        assertEquals("2026-11", s.month)
        // Transfers are neither spending nor income; income is kept apart from the spending log.
        assertEquals(listOf(320.0, 1000.0), s.log.map { it.amount })
        assertEquals("Dinner", s.log[0].description)
        assertEquals("Spinneys", s.log[1].description)   // blank description falls back to the place
        assertEquals(listOf(15000.0), s.incomeLog.map { it.amount })
        assertEquals("Salary", s.incomeLog.single().source)
        // Totals are the phone's own.
        assertEquals(3000.0, s.total.planned, 0.0)
        assertEquals(1320.0, s.total.actual, 0.0)
        assertEquals(15000.0, s.incomeReceived, 0.0)
        assertEquals(2450.0, s.leftAfterActual, 0.0)
        assertEquals(listOf("OK", "OVER"), s.tracker.map { it.status })
        assertEquals(0.8, s.watchAt, 0.0)
        assertEquals(listOf("QNB", "Cash"), s.accounts.map { it.name })
        assertEquals(7450.5, s.accounts.first().balance, 0.0)
        assertTrue(s.closings.single().reset)
    }

    @Test fun analysisQuotesThePhonesLeftToSpendAndMatchesItsTotals() {
        val s = BudgetState.fromSnapshotV2(ObjectMapper().readTree(sample(2)))
        val a = BudgetCalc.analyze(s, LocalDate.of(2026, 11, 30))
        assertEquals(YearMonth.of(2026, 11), a.month)
        assertEquals(2450.0, a.forecast.leftToSpend, 0.0)
        assertEquals(2450.0, a.summary.left, 0.0)
        assertEquals(300.0, a.summary.carriedIn, 0.0)
        assertEquals(1320.0, a.summary.total.actual, 0.0)    // from the entries, equal to summary.spent
        assertEquals(15000.0, a.summary.incomeReceived, 0.0)
        assertEquals(3000.0, a.summary.total.planned, 0.0)
    }
}
