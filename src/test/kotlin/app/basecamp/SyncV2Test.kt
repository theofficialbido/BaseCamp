package app.basecamp

import app.budgetsync.helper.BriefWriterV2
import com.fasterxml.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Sync version 2: stored as received, never touches the workbook (none exists in these tests). */
class SyncV2Test {
    private val dir = Files.createTempDirectory("sync-v2-test")
    private val token = "ABCD2345"
    private val http = HttpClient.newHttpClient()
    private var server: SyncServer? = null
    private val phoneCalls = mutableListOf<Pair<Long, String>>()

    private fun start(): String {
        val svc = BudgetService(dir.resolve("missing").resolve("Budget.xlsx"), dir)
        val s = SyncServer(0, { token }, { svc }, {}, { app, code, name -> if (app == PhoneApp.BUDGET) phoneCalls += code to name; null }) { }
        s.start()
        server = s
        return "http://127.0.0.1:" + s.boundPort
    }

    @AfterTest fun stop() { server?.stop() }

    private fun sample(version: Int = 2): String {
        val today = LocalDate.now().toString()
        return """
        {"version":$version,"device":"phone","appVersion":"1.16","appVersionCode":123456,"generatedAt":1796030869000,"today":"$today","futureField":1,
         "accounts":[{"name":"Checking","hub":true,"openingBalance":10000,"openingDay":"2026-11-01","balance":7450.5},
                     {"name":"Savings","hub":false,"openingBalance":0,"openingDay":"2026-11-01","balance":1200},
                     {"name":"Card","hub":false,"openingBalance":0,"openingDay":"2026-11-01","balance":300},
                     {"name":"Cash","hub":false,"openingBalance":0,"openingDay":"2026-11-01","balance":850}],
         "entries":[
           {"id":"1","day":"$today","kind":"EXPENSE","category":"Going out","description":"Dinner","place":"Talabat","amount":320,"account":"Card","toAccount":null,"source":"TELDA","createdAt":3},
           {"id":"2","day":"$today","kind":"TRANSFER","category":"Transfer","description":"","place":"","amount":500,"account":"Checking","toAccount":"Savings","source":"MANUAL","createdAt":2},
           {"id":"3","day":"$today","kind":"INCOME","category":"Income","description":"Salary","place":"Acme","amount":15000,"account":"Checking","toAccount":null,"source":"MANUAL","createdAt":1},
           {"id":"4","day":"2020-01-01","kind":"EXPENSE","category":"Old","description":"ancient","place":"","amount":1,"account":"Cash","toAccount":null,"source":"LEGACY","createdAt":1}],
         "categories":[{"name":"Going out","planned":2000,"emoji":"x"}],"closings":[],
         "summary":{"month":"2026-11","monthStart":"2026-11-01","monthEnd":"2026-11-30","leftToSpend":2450,"carriedIn":300,"received":15000,
           "spent":12850,"planned":14000,"spentToday":320,"safePerDay":2450,"daysLeft":1,"projectedSpend":13100,
           "categories":[{"name":"Going out","planned":2000,"actual":1850,"status":"WATCH"},{"name":"Food","planned":3000,"actual":100,"status":"OK"}],
           "atRisk":[{"name":"Going out","projected":2300,"planned":2000}]}}
        """.trimIndent()
    }

    @Test
    fun thePhonesPingAnswersWithoutAWorkbook() {
        val base = start()
        val b = HttpRequest.newBuilder(URI("$base/api/budget/state")).GET()
        RequestSigner.headers(token, "GET", "/api/budget/state", null).forEach { (k, v) -> b.header(k, v) }
        val r = http.send(b.build(), HttpResponse.BodyHandlers.ofString())
        assertEquals(200, r.statusCode())
        assertFalse(r.body().contains("\"log\""), r.body())
        assertEquals(200, post(base, sample()).statusCode())
    }

    private fun post(base: String, body: String, code: String = token): HttpResponse<String> {
        val h = RequestSigner.headers(code, "POST", "/api/budget/sync", body.toByteArray())
        val b = HttpRequest.newBuilder(URI("$base/api/budget/sync")).POST(HttpRequest.BodyPublishers.ofString(body))
        h.forEach { (k, v) -> b.header(k, v) }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }

    @Test
    fun v2RoundTripStoresSnapshotStatusAndBriefs() {
        val base = start()
        val body = sample()
        val r = post(base, body)
        assertEquals(200, r.statusCode())
        val reply = ObjectMapper().readTree(r.body())
        assertTrue(reply["ok"].asBoolean())
        assertEquals(2, reply["version"].asInt())
        assertTrue(reply["receivedAt"].asLong() > 0)
        assertEquals(body, Files.readString(dir.resolve("snapshot.json")))
        val status = ObjectMapper().readTree(Files.readString(dir.resolve("sync-status.json")))
        assertEquals(1796030869000L, status["generatedAt"].asLong())
        assertEquals("1.16", status["appVersion"].asText())
        assertEquals(2, status["version"].asInt())
        assertEquals(reply["receivedAt"].asLong(), status["receivedAt"].asLong())
        assertTrue(Files.exists(dir.resolve("briefs").resolve("budget.md")))
        assertTrue(Files.exists(dir.resolve("briefs").resolve("budget.json")))
        assertEquals(listOf(123456L to "1.16"), phoneCalls)
    }

    @Test
    fun badSignatureStoresNothing() {
        val base = start()
        assertEquals(401, post(base, sample(), code = "WRONG123").statusCode())
        assertFalse(Files.exists(dir.resolve("snapshot.json")))
        assertFalse(Files.exists(dir.resolve("sync-status.json")))
    }

    @Test
    fun futureVersionAndMalformedJsonAreRefused() {
        val base = start()
        val r = post(base, sample(3))
        assertEquals(400, r.statusCode())
        assertTrue(r.body().contains("Unsupported sync version"))
        val bad = post(base, "{not json")
        assertEquals(400, bad.statusCode())
        assertTrue(bad.body().contains("error"))
        assertFalse(Files.exists(dir.resolve("snapshot.json")))
    }

    @Test
    fun aBodyWithoutItsListsDoesNotReplaceTheLastSnapshot() {
        val base = start()
        assertEquals(200, post(base, sample()).statusCode())
        assertEquals(400, post(base, """{"version":2}""").statusCode())
        assertEquals(400, post(base, """{"version":2,"accounts":[null],"entries":[]}""").statusCode())
        assertEquals(sample(), Files.readString(dir.resolve("snapshot.json")))
    }

    @Test
    fun briefHasBalancesTodayAndWatchList() {
        val out = Files.createTempDirectory("brief-v2")
        BriefWriterV2.write(out, ObjectMapper().readTree(sample()), 1796030869000L)
        val md = Files.readString(out.resolve("budget.md"))
        assertTrue(md.contains("from phone app 1.16"))
        assertTrue(md.contains("Checking (hub) | 7,451") || md.contains("Checking (hub) | 7,450"), md)
        assertTrue(md.contains("| Savings | 1,200 |"))
        assertTrue(md.contains("Spent today"))
        assertTrue(md.contains("320 EGP  Going out, Dinner, Talabat, Card"))
        assertTrue(md.contains("Watch your spending: Going out (WATCH)"))
        assertTrue(md.contains("Checking → Savings"))
        assertTrue(md.contains("+15,000 EGP"))
        assertFalse(md.contains("ancient"))
        val json = ObjectMapper().readTree(Files.readString(out.resolve("budget.json")))
        assertEquals(4, json["accounts"].size())
        assertEquals(1, json["todaysExpenses"].size())
        assertEquals("Going out", json["watch"][0]["name"].asText())
    }

    @Test
    fun briefSaysNothingToWatchWhenClean() {
        val out = Files.createTempDirectory("brief-v2b")
        val clean = sample().replace("\"WATCH\"", "\"OK\"").replace(Regex("\"atRisk\":\\[.*?\\]"), "\"atRisk\":[]")
        BriefWriterV2.write(out, ObjectMapper().readTree(clean), 1796030869000L)
        assertTrue(Files.readString(out.resolve("budget.md")).contains("Nothing to watch right now"))
    }

    @Test
    fun briefWithoutSummaryAddsUpTodaysExpenses() {
        val out = Files.createTempDirectory("brief-v2c")
        val root = ObjectMapper().readTree(sample()) as com.fasterxml.jackson.databind.node.ObjectNode
        root.remove("summary")
        BriefWriterV2.write(out, root, 1796030869000L)
        assertTrue(Files.readString(out.resolve("budget.md")).contains("Total: 320 EGP"))
        assertEquals(320.0, ObjectMapper().readTree(Files.readString(out.resolve("budget.json")))["spentToday"].asDouble(), 0.0)
    }
}
