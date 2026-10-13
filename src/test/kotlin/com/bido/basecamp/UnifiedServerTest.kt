package com.bido.basecamp

import com.bido.budgetsync.helper.TestWorkbook
import com.bido.budgetsync.sync.BudgetSnapshot
import com.bido.budgetsync.sync.SnapshotCategoryLine
import com.bido.budgetsync.sync.SnapshotEntry
import com.bido.budgetsync.sync.SnapshotJson
import com.bido.budgetsync.sync.SnapshotSummary
import com.bido.todo.sync.SyncJson
import com.bido.todo.sync.SyncSnapshot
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

    private fun send(url: String, method: String = "GET", body: String? = null, headers: Map<String, String> = emptyMap()): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI(url))
        headers.forEach { (k, v) -> b.header(k, v) }
        b.method(method, if (body == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofString(body))
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }

    private val bearer get() = mapOf("Authorization" to "Bearer $token")

    private fun todoBody() = SyncJson.encode(SyncSnapshot("Pixel", 1_000, today.toEpochDay(), 0, emptyList(), null))

    private fun budgetBody(): String {
        val e = SnapshotEntry("id-1", today.toEpochDay(), "Breakfast", "Unified cafe", 120.0, false, false, 1L)
        val s = BudgetSnapshot(
            device = "test-phone", appVersion = "1.9", generatedAt = System.currentTimeMillis(), today = today.toEpochDay(),
            entries = listOf(e), categories = emptyList(), plans = emptyList(), closings = emptyList(),
            summary = SnapshotSummary(
                today.toString().substring(0, 7), 2400.0, 0.0, 3000.0, 600.0, 5600.0,
                listOf(SnapshotCategoryLine("Breakfast", 3200.0, 600.0, "OK")),
            ),
        )
        return SnapshotJson.encode(s)
    }

    @Test
    fun oneCodeOpensBothFamiliesOfRoutes() {
        val base = start()
        assertEquals(200, send("$base/api/ping", headers = bearer).statusCode())
        assertEquals(200, send("$base/api/todo/sync", "POST", todoBody(), bearer).statusCode())
        assertEquals(200, send("$base/api/budget/state", headers = bearer).statusCode())
        // the code is compared ignoring case and dashes, and X-Token works like Bearer
        assertEquals(200, send("$base/api/budget/state", headers = mapOf("X-Token" to "abcd-2345")).statusCode())
    }

    @Test
    fun wrongOrMissingCodeIsRefusedEverywhere() {
        val base = start()
        val wrong = mapOf("Authorization" to "Bearer WRONG123")
        assertEquals(401, send("$base/api/ping").statusCode())
        assertEquals(401, send("$base/api/todo/sync", "POST", todoBody(), wrong).statusCode())
        assertEquals(401, send("$base/api/budget/sync", "POST", budgetBody(), wrong).statusCode())
        assertEquals(401, send("$base/api/budget/state", headers = wrong).statusCode())
        assertTrue(todoSnapshots.isEmpty())
    }

    @Test
    fun todoSnapshotIsHandedToTheApp() {
        val base = start()
        assertEquals(200, send("$base/api/todo/sync", "POST", todoBody(), bearer).statusCode())
        assertEquals("Pixel", todoSnapshots.single().device)
        assertEquals(400, send("$base/api/todo/sync", "POST", "not json", bearer).statusCode())
    }

    @Test
    fun budgetSnapshotLandsInTheWorkbookOnce() {
        val base = start()
        val first = send("$base/api/budget/sync", "POST", budgetBody(), bearer)
        assertEquals(200, first.statusCode())
        assertEquals(1, budgetChanges)
        // sending the same snapshot again must not add the entry twice
        assertEquals(200, send("$base/api/budget/sync", "POST", budgetBody(), bearer).statusCode())
        val state = send("$base/api/budget/state", headers = bearer).body()
        assertEquals(1, Regex("Unified cafe").findAll(state).count())
    }

    @Test
    fun theOldRoutesAreGone() {
        val base = start()
        assertEquals(404, send("$base/api/sync", "POST", todoBody(), bearer).statusCode())
        assertEquals(404, send("$base/state", headers = bearer).statusCode())
    }
}
