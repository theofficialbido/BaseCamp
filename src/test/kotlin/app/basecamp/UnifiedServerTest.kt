package app.basecamp

import app.budgetsync.helper.TestWorkbook
import app.budgetsync.sync.BudgetSnapshot
import app.budgetsync.sync.SnapshotCategoryLine
import app.budgetsync.sync.SnapshotEntry
import app.budgetsync.sync.SnapshotJson
import app.budgetsync.sync.SnapshotSummary
import app.todo.sync.SyncJson
import app.todo.sync.SyncSnapshot
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** One server, one code, both phone apps. */
class UnifiedServerTest {
    private val dir = Files.createTempDirectory("unified-server-test")
    private val xlsx = dir.resolve("Budget.xlsx")
    private val today = LocalDate.now()
    private val token = "ABCD2345"
    private val http = HttpClient.newHttpClient()
    private val todoSnapshots = mutableListOf<SyncSnapshot>()
    private var budgetChanges = 0
    private var server: SyncServer? = null

    private fun start(): String {
        TestWorkbook.create(xlsx, today)
        val svc = BudgetService(xlsx, dir)
        val s = SyncServer(0, { token }, { svc }, { budgetChanges++ }) { todoSnapshots += it }
        s.start()
        server = s
        return "http://127.0.0.1:" + s.boundPort
    }

    @AfterTest fun stop() { server?.stop() }

    /** Sends a request signed with [code] (unsigned when null), as the phone apps do. */
    private fun send(
        url: String, method: String = "GET", body: String? = null, code: String? = null,
        headers: Map<String, String> = code?.let { RequestSigner.headers(it, method, URI(url).rawPath, body?.toByteArray()) }.orEmpty(),
    ): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI(url))
        headers.forEach { (k, v) -> b.header(k, v) }
        b.method(method, if (body == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofString(body))
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun todoBody() = SyncJson.encode(SyncSnapshot("Pixel", 1_000, today.toEpochDay(), 0, emptyList(), null))

    private fun budgetBody(): String {
        val e = SnapshotEntry("id-1", today.toEpochDay(), "Coffee", "Unified cafe", 120.0, false, false, 1L)
        val s = BudgetSnapshot(
            device = "test-phone", appVersion = "1.9", generatedAt = System.currentTimeMillis(), today = today.toEpochDay(),
            entries = listOf(e), categories = emptyList(), plans = emptyList(), closings = emptyList(),
            summary = SnapshotSummary(
                today.toString().substring(0, 7), 2400.0, 0.0, 3000.0, 600.0, 5600.0,
                listOf(SnapshotCategoryLine("Coffee", 3200.0, 600.0, "OK")),
            ),
        )
        return SnapshotJson.encode(s)
    }

    @Test
    fun oneCodeOpensBothFamiliesOfRoutes() {
        val base = start()
        assertEquals(200, send("$base/api/ping", code = token).statusCode())
        assertEquals(200, send("$base/api/todo/sync", "POST", todoBody(), code = token).statusCode())
        assertEquals(200, send("$base/api/budget/state", code = token).statusCode())
        // the code is signed ignoring case and dashes, as typed on the phone
        assertEquals(200, send("$base/api/budget/state", code = "abcd-2345").statusCode())
    }

    @Test
    fun wrongOrMissingCodeIsRefusedEverywhere() {
        val base = start()
        assertEquals(401, send("$base/api/ping").statusCode())
        assertEquals(401, send("$base/api/todo/sync", "POST", todoBody(), code = "WRONG123").statusCode())
        assertEquals(401, send("$base/api/budget/sync", "POST", budgetBody(), code = "WRONG123").statusCode())
        assertEquals(401, send("$base/api/budget/state", code = "WRONG123").statusCode())
        // the plain code in a header, as before signed requests, is no longer enough
        assertEquals(401, send("$base/api/budget/state", headers = mapOf("Authorization" to "Bearer $token", "X-Token" to token)).statusCode())
        assertTrue(todoSnapshots.isEmpty())
    }

    @Test
    fun unsignedRequestsAreRefusedBeforeTheBodyAndSlowRequestsTimeOut() {
        start()
        // announces a 1 MB body and never sends it: a server that read the body first would wait here forever
        java.net.Socket("127.0.0.1", server!!.boundPort).use { s ->
            s.soTimeout = 5_000
            s.getOutputStream().write("POST /api/todo/sync HTTP/1.1\r\nHost: x\r\nContent-Length: 1000000\r\n\r\n".toByteArray())
            s.getOutputStream().flush()
            val status = s.getInputStream().bufferedReader().readLine()
            assertTrue(status.contains(" 401 "), status)
        }
        // the JDK server's request timeout is on, so slow clients cannot hold every worker
        assertTrue((System.getProperty("sun.net.httpserver.maxReqTime")?.toLongOrNull() ?: -1) > 0)
    }

    @Test
    fun signedRepliesProveTheCodeAndCannotBeReplayed() {
        val base = start()
        val nonce = RequestSigner.newNonce()
        val h = RequestSigner.headers(token, "GET", "/api/ping", null, nonce)
        val first = send("$base/api/ping", headers = h)
        assertEquals(200, first.statusCode())
        assertTrue(RequestSigner.provesCode(first.headers().firstValue(RequestSigner.PROOF).orElse(null), token, nonce))
        assertTrue(!RequestSigner.provesCode(first.headers().firstValue(RequestSigner.PROOF).orElse(null), "OTHERCODE", nonce))
        // the same request again (a captured one, replayed) is refused
        assertEquals(401, send("$base/api/ping", headers = h).statusCode())
        // a body changed after signing is refused
        val signedFor = RequestSigner.headers(token, "POST", "/api/todo/sync", todoBody().toByteArray())
        assertEquals(401, send("$base/api/todo/sync", "POST", todoBody().replace("Pixel", "Other"), headers = signedFor).statusCode())
        assertTrue(todoSnapshots.isEmpty())
    }

    @Test
    fun aPhoneClockFarOffIsToldSo() {
        val base = start()
        val old = System.currentTimeMillis() - RequestSigner.MAX_SKEW_MS - 60_000
        val r = send("$base/api/ping", headers = RequestSigner.headers(token, "GET", "/api/ping", null, time = old))
        assertEquals(401, r.statusCode())
        assertTrue(r.body().contains("\"clock\""))
    }

    @Test
    fun todoSnapshotIsHandedToTheApp() {
        val base = start()
        assertEquals(200, send("$base/api/todo/sync", "POST", todoBody(), code = token).statusCode())
        assertEquals("Pixel", todoSnapshots.single().device)
        assertEquals(400, send("$base/api/todo/sync", "POST", "not json", code = token).statusCode())
    }

    @Test
    fun aSnapshotFromAPhoneSetToAnOldDateIsAccepted() {
        val base = start()
        val old = SyncJson.encode(SyncSnapshot("Pixel", 1_000, LocalDate.of(1960, 1, 1).toEpochDay(), 0, emptyList(), null))
        assertEquals(200, send("$base/api/todo/sync", "POST", old, code = token).statusCode())
    }

    @Test
    fun aSnapshotWithImpossibleDaysIsRefused() {
        val base = start()
        val wild = SyncJson.encode(SyncSnapshot("Pixel", 1_000, Long.MAX_VALUE, 0, emptyList(), null))
        assertEquals(400, send("$base/api/todo/sync", "POST", wild, code = token).statusCode())
        assertTrue(todoSnapshots.isEmpty())
        val farOff = budgetBody().replace("\"day\":${today.toEpochDay()}", "\"day\":${Long.MAX_VALUE}")
        assertEquals(200, send("$base/api/budget/sync", "POST", farOff, code = token).statusCode())
        assertEquals(400, send("$base/api/budget/expenses", "POST", """[{"id":"x","date":"+99999-01-01","amount":5}]""", code = token).statusCode())
        assertTrue(!send("$base/api/budget/state", code = token).body().contains("Unified cafe"))
    }

    @Test
    fun budgetSnapshotLandsInTheWorkbookOnce() {
        val base = start()
        val first = send("$base/api/budget/sync", "POST", budgetBody(), code = token)
        assertEquals(200, first.statusCode())
        assertEquals(1, budgetChanges)
        // sending the same snapshot again must not add the entry twice
        assertEquals(200, send("$base/api/budget/sync", "POST", budgetBody(), code = token).statusCode())
        val state = send("$base/api/budget/state", code = token).body()
        assertEquals(1, Regex("Unified cafe").findAll(state).count())
    }

    @Test
    fun theOldRoutesAreGone() {
        val base = start()
        assertEquals(404, send("$base/api/sync", "POST", todoBody(), code = token).statusCode())
        assertEquals(404, send("$base/state", code = token).statusCode())
    }
}
