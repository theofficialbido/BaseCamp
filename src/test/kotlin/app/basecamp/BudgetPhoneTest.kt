package app.basecamp

import app.basecamp.budget.BudgetFetch
import app.basecamp.budget.BudgetMapping
import app.basecamp.budget.BudgetView
import app.basecamp.budget.PhoneSnapshot
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

/** The Budget pages show the phone's version 2 snapshot, and "Live" means the phone really synced recently. */
class BudgetPhoneTest {
    @get:Rule val tmp = TemporaryFolder()

    private val hour = 60L * 60 * 1000
    private val now = 1_800_000_000_000L
    private fun ok(receivedAt: Long) = BudgetFetch.Ok(BudgetMapping.fromSnapshot(ObjectMapper().readTree(sample(2))), receivedAt)

    private fun sample(version: Int?) = """
        {${if (version != null) "\"version\":$version," else ""}"device":"phone","appVersion":"1.16","generatedAt":1796030869000,"today":"2026-11-30","futureField":1,
         "accounts":[{"name":"Checking","hub":true,"openingBalance":10000,"openingDay":"2026-11-01","balance":7450.5},
                     {"name":"Cash","hub":false,"openingBalance":0,"openingDay":"2026-11-01","balance":850}],
         "entries":[
           {"id":"1","day":"2026-11-29","kind":"EXPENSE","category":"Going out","description":"Dinner","place":"Talabat","amount":320,"account":"Card"},
           {"id":"2","day":"2026-11-29","kind":"TRANSFER","category":"Transfer","description":"","place":"","amount":500,"account":"Checking","toAccount":"Cash"},
           {"id":"3","day":"2026-11-01","kind":"INCOME","category":"Income","description":"Salary","place":"Acme","amount":15000,"account":"Checking"},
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

    @Test fun anOldDaysSpendingIsNotCalledToday() {
        val phone = ok(now).budget   // the phone's day is 2026-11-30
        fun view(day: Int, month: Int = 12) = BudgetView(phone, LocalDate.of(2026, month, day))
        assertEquals("Spent today", spentTodayLabel(view(30, 11)))
        assertEquals("", atLastSync(view(30, 11)))
        assertEquals("Spent yesterday", spentTodayLabel(view(1)))
        assertEquals("Spent Mon 30 Nov", spentTodayLabel(view(4)))
        assertEquals(" at last sync", atLastSync(view(4)))
        assertEquals("Spent today", spentTodayLabel(null))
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

    // The mapping itself is covered by budget/BudgetMappingTest.

    @Test fun versionTwoMapsToThePhonesModel() {
        write("snapshot.json", sample(2))
        status(now)
        val b = (PhoneSnapshot.read(tmp.root.toPath()) as BudgetFetch.Ok).budget
        assertEquals(2450.0, b.summary!!.leftToSpend, 0.0)
        assertEquals(4, b.entries.size)
        assertEquals(listOf("Checking", "Cash"), b.accounts.map { it.name })
    }
}
