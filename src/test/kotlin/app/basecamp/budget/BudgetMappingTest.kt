package app.basecamp.budget

import app.basecamp.theme.ThemeMode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** The phone's version 2 snapshot read into BaseCamp's mirror of the phone's data, with and without the 1.20 additions. */
class BudgetMappingTest {
    /** A real 1x1 PNG. */
    private val png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="

    /** As sent by phones before 1.20: no look, no order or colorIndex, no theme. */
    private val old = """
        {"version":2,"appVersion":"1.19","generatedAt":1,"today":"2026-11-30","futureField":{"x":1},
         "accounts":[{"name":"Checking","hub":true,"openingBalance":4850,"openingDay":"2026-11-30","balance":4800.5},
                     {"name":"Savings","hub":false,"openingBalance":0,"openingDay":"2026-11-29","balance":0},
                     {"name":"Card","hub":false,"openingBalance":6,"openingDay":"2026-11-29","balance":6},
                     {"name":"Cash","hub":false,"openingBalance":4500,"openingDay":"2026-11-29","balance":4500}],
         "entries":[
           {"id":"a","day":"2026-10-03","kind":"EXPENSE","category":"Coffee","description":"foul","place":"","amount":50,"account":null,"toAccount":null,"source":"LEGACY","createdAt":1},
           {"id":"b","day":"2026-10-04","kind":"EXPENSE","category":"Gone","description":"Mystery","place":"","amount":30,"account":"Cash","source":"MANUAL","createdAt":2},
           {"id":"c","day":"2026-10-05","kind":"TRANSFER","category":"Transfer","description":"","place":"","amount":900,"account":"Checking","toAccount":"Cash","source":"MANUAL","createdAt":3},
           {"id":"d","day":"2026-10-06","kind":"INCOME","category":"Income","description":"Salary","place":"Acme","amount":5000,"account":"Checking","source":"SMS","createdAt":4},
           {"id":"e","day":"2026-11-29","kind":"EXPENSE","category":"Going out","description":"GEIDEA*SAMPLE CAFE","place":"","amount":120,"account":"Card","toAccount":"Savings","source":"TELDA","createdAt":5},
           {"id":"f","day":"2026-11-30","kind":"TRANSFER","category":"Transfer","description":"","place":"","amount":200,"account":"Checking","toAccount":"Savings","source":"MANUAL","createdAt":6}],
         "categories":[{"name":"Subscriptions","planned":1200,"emoji":""},{"name":"Coffee","planned":3200,"emoji":""},
                       {"name":"Going out","planned":1200,"emoji":""},{"name":"Other","planned":0,"emoji":""},{"name":"Net","planned":0,"emoji":"📶"}],
         "closings":[],
         "summary":{"month":"2026-12","monthStart":"2026-11-29","monthEnd":"2026-12-31","leftToSpend":9361.1,"carriedIn":0,"received":0,
           "spent":120,"planned":5600,"spentToday":0,"safePerDay":292.53,"daysLeft":32,"projectedSpend":null,
           "categories":[{"name":"Subscriptions","planned":1200,"actual":0,"status":"OK"},{"name":"Coffee","planned":3200,"actual":0,"status":"OK"},
                         {"name":"Going out","planned":1200,"actual":120,"status":"OK"},{"name":"Other","planned":0,"actual":0,"status":"OK"},
                         {"name":"Net","planned":0,"actual":0,"status":"OK"}],
           "atRisk":[]}}
    """.trimIndent()

    /** The same with phone 1.20's additions: looks, order, colorIndex, theme. */
    private val new = old
        .replace(""""balance":4800.5}""", """"balance":4800.5,"look":{"kind":"app","icon":"account_balance","color":"purple","emoji":"","image":"$png"}}""")
        .replace(""""balance":0}""", """"balance":0,"look":{"kind":"photo","icon":"nope","color":"crimson","image":"%%%not base64%%%"}}""")
        .replace(""""balance":6}""", """"balance":6,"look":{"kind":"app","icon":"credit_card","color":"cyan","image":"aGVsbG8gd29ybGQ="}}""")
        .replace(""""balance":4500}""", """"balance":4500,"look":{"kind":"emoji","icon":"account_balance_wallet","color":"blue","emoji":"💸"}}""")
        .replace(
            """"categories":[{"name":"Subscriptions","planned":1200,"emoji":""},{"name":"Coffee","planned":3200,"emoji":""},""",
            """"categories":[{"name":"Subscriptions","planned":1200,"emoji":"","order":4,"colorIndex":7},{"name":"Coffee","planned":3200,"emoji":"","order":0,"colorIndex":3},""",
        )
        .replace(
            """{"name":"Going out","planned":1200,"emoji":""},{"name":"Other","planned":0,"emoji":""},{"name":"Net","planned":0,"emoji":"📶"}],""",
            """{"name":"Going out","planned":1200,"emoji":"","order":1,"colorIndex":0},{"name":"Other","planned":0,"emoji":"","order":3,"colorIndex":0},{"name":"Net","planned":0,"emoji":"📶","order":5,"colorIndex":13}],""",
        )
        .replace(""""closings":[],""", """"closings":[],"theme":{"mode":"DARK","preset":"midnight","accent":"#4F5BD5","bannerStart":"#24306E","bannerEnd":"#0B1026","dynamicColor":false},""")

    private fun read(text: String) = BudgetMapping.fromSnapshot(ObjectMapper().readTree(text))

    @Test fun oldSnapshotsStillMap() {
        val b = read(old)
        assertNull(b.theme)
        assertEquals(listOf("Checking", "Savings", "Card", "Cash"), b.accounts.map { it.name })
        // No look sent: the phone's defaults.
        assertEquals(AccountLooks.default("Card"), b.account("Card")!!.look)
        assertEquals("credit_card", b.account("card")!!.look.icon)
        // No order sent: the array's order, and colours picked from the name the way the phone did before 1.20.
        assertEquals(listOf("Subscriptions", "Coffee", "Going out", "Other", "Net"), b.categories.map { it.name })
        assertEquals(Math.floorMod("coffee".hashCode(), 8), b.category("Coffee")!!.colorIndex)
        assertEquals("📶", b.category("Net")!!.emoji)
    }

    @Test fun thePhonesNumbersAreQuotedAsGiven() {
        val s = read(old).summary!!
        assertEquals(YearMonth.of(2026, 12), s.month)
        assertEquals(LocalDate.of(2026, 11, 29), s.monthStart)
        assertEquals(9361.1, s.leftToSpend, 0.0)   // not the sum of anything here
        assertEquals(292.53, s.safePerDay, 0.0)
        assertEquals(32, s.daysLeft)
        assertNull(s.projectedSpend)                // "not available yet", never 0
        assertEquals(4800.5, read(old).account("Checking")!!.balance, 0.0)
        assertEquals(9361.1, BudgetView(read(old), LocalDate.of(2026, 11, 30)).leftToSpend!!, 0.0)
    }

    @Test fun entriesKeepThePhonesShape() {
        val b = read(old)
        val t = b.entries.first { it.id == "f" }
        assertEquals(EntryKind.TRANSFER, t.kind)
        assertEquals("Checking", t.account)
        assertEquals("Savings", t.toAccount)
        // toAccount only means something on a transfer.
        assertNull(b.entries.first { it.id == "e" }.toAccount)
        assertEquals("TELDA", b.entries.first { it.id == "e" }.source)
        // Merchant names are tidied for display only.
        assertEquals("Sample Cafe", b.entries.first { it.id == "e" }.title)
        assertEquals("GEIDEA*SAMPLE CAFE", b.entries.first { it.id == "e" }.description)
        assertEquals("Salary", b.entries.first { it.id == "d" }.title)
        assertNull(b.entries.first { it.id == "a" }.account)
    }

    @Test fun transfersAreNeverSpendingOrIncome() {
        val v = BudgetView(read(old), LocalDate.of(2026, 11, 30))
        val oct = YearMonth.of(2026, 10)
        assertEquals(80.0, v.spent(oct), 0.0)            // 50 + 30, not the 900 transfer
        assertEquals(5000.0, v.received(oct), 0.0)
        assertEquals(listOf(50.0, 30.0, 0.0, 0.0), v.spendBetween(LocalDate.of(2026, 10, 3), LocalDate.of(2026, 10, 6)))
        // An unknown category counts under Other, as on the phone.
        assertEquals(30.0, v.lines(oct).first { it.name == "Other" }.actual, 0.0)
        assertEquals("UNPLANNED", v.lines(oct).first { it.name == "Other" }.status)
        assertEquals(listOf("b"), v.categoryEntries("Other", oct).map { it.id })
        // The current month is the phone's own summary.
        assertEquals(120.0, v.spent(YearMonth.of(2026, 12)), 0.0)
        // A transfer shows on both accounts' pages.
        assertTrue(v.accountEntries("Savings").any { it.id == "f" })
        assertTrue(v.accountEntries("Checking").any { it.id == "f" })
    }

    @Test fun theCurrentMonthStartsWhereThePhoneSays() {
        val v = BudgetView(read(old), LocalDate.of(2026, 11, 30))
        // 29 and 30 November belong to December on this phone.
        assertEquals(listOf("f", "e"), v.entriesIn(YearMonth.of(2026, 12)).map { it.id })
        assertTrue(v.entriesIn(YearMonth.of(2026, 11)).isEmpty())
        assertEquals(listOf(YearMonth.of(2026, 7), YearMonth.of(2026, 12)), v.history(6).let { listOf(it.first().month, it.last().month) })
    }

    @Test fun newFieldsAreUsed() {
        val b = read(new)
        // The user's drag order on the phone, and the phone's colour slots (wrapped into the palette).
        assertEquals(listOf("Coffee", "Going out", "Other", "Subscriptions", "Net"), b.categories.map { it.name })
        assertEquals(3, b.category("Coffee")!!.colorIndex)
        assertEquals(13 % 8, b.category("Net")!!.colorIndex)
        // The summary's lines follow the same order.
        assertEquals(b.categories.map { it.name }, b.summary!!.categories.map { it.name })
        val checking = b.account("Checking")!!.look
        assertEquals(AccountLooks.KIND_APP, checking.kind)
        assertNotNull(checking.image)
        assertEquals(0x89, checking.image!!.bytes[0].toInt() and 0xFF)
        val cash = b.account("Cash")!!.look
        assertEquals(AccountLooks.KIND_EMOJI, cash.kind)
        assertEquals("💸", cash.emoji)
        assertEquals("blue", cash.color)
        val t = b.theme!!
        assertEquals(ThemeMode.DARK, t.mode)
        assertEquals("midnight", t.preset)
        assertEquals(0xFF4F5BD5.toInt(), t.accent)
        assertFalse(t.dynamicColor)
    }

    @Test fun badImagesFallBackToTheIcon() {
        val b = read(new)
        // Not base64 at all, and base64 of something that is not an image: both drawn as icon + colour.
        val savings = b.account("Savings")!!.look
        assertEquals(AccountLooks.KIND_ICON, savings.kind)
        assertNull(savings.image)
        assertEquals("account_balance", savings.icon)    // unknown icon id: the account's default
        assertEquals("crimson", savings.color)
        val card = b.account("Card")!!.look
        assertEquals(AccountLooks.KIND_ICON, card.kind)
        assertEquals("credit_card", card.icon)
        assertNull(AccountLooks.decodeImage(null))
        assertNull(AccountLooks.decodeImage(""))
        assertNull(AccountLooks.decodeImage("====="))
        assertNotNull(AccountLooks.decodeImage("data:image/png;base64,$png"))
        // An emoji look without an emoji is an icon look.
        assertEquals(AccountLooks.KIND_ICON, AccountLooks.resolve("Cash", "emoji", null, null, "", null).kind)
    }

    @Test fun malformedPartsAreIgnored() {
        val b = read("""{"version":2,"accounts":[{"name":""},"x"],"entries":[{"amount":"12","category":"Income"}],"categories":[{"name":"A","order":"z"}],"summary":{"month":"nope"},"theme":"dark"}""")
        assertTrue(b.accounts.isEmpty())
        assertEquals(EntryKind.INCOME, b.entries.single().kind)
        assertEquals(12.0, b.entries.single().amount, 0.0)
        assertEquals("A", b.categories.single().name)
        assertNull(b.summary)
        assertNull(b.theme)
    }
}
