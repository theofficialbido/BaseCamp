package com.bido.tododesk

import com.bido.budgetsync.helper.BackupManager
import com.bido.budgetsync.helper.BudgetWorkbook
import com.bido.budgetsync.helper.SnapshotService
import com.bido.budgetsync.helper.SyncLedger
import com.bido.budgetsync.sync.ReceiptJson
import com.bido.budgetsync.sync.SnapshotJson
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.nio.file.Files
import java.nio.file.Path

/**
 * The budget half of the single helper: the workbook, the ledger of already-written phone entries and the snapshot
 * service, all rooted in the old BudgetSync data folder so existing ledgers and backups keep working.
 */
class BudgetService(val workbook: Path, val dataDir: Path) {
    val mapper = ObjectMapper()
    val book = BudgetWorkbook(workbook, dataDir)
    val ledger = SyncLedger(dataDir.resolve("synced-ids.json"))
    val snapshots = SnapshotService(book, ledger, dataDir, mapper)
    val updateDir: Path = dataDir.resolve("update")
    private var backups: BackupManager? = null

    fun startBackups() {
        if (backups == null) {
            backups = BackupManager(workbook, dataDir.resolve("backups").resolve("daily")).also { it.startSchedule() }
        }
    }

    companion object {
        /** Where the budget helper has always kept its files: %LOCALAPPDATA%\BudgetSync. */
        fun defaultDataDir(): Path {
            val base = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() } ?: System.getProperty("user.home")
            return java.nio.file.Paths.get(base, "BudgetSync")
        }

        fun defaultWorkbook(): String =
            java.io.File(System.getProperty("user.home"), "OneDrive").resolve("Documents").resolve("Budget").resolve("Budget.xlsx").path
    }
}

/** Registers every budget route under a prefix (the unified server uses /api/budget). */
object BudgetRoutes {
    fun register(
        s: HttpServer, prefix: String, svc: () -> BudgetService,
        guard: (HttpExchange, () -> Unit) -> Unit, onChanged: () -> Unit,
    ) {
        fun json(ex: HttpExchange, code: Int, body: Any) = rawReply(ex, code, svc().mapper.writeValueAsString(body))
        fun array(ex: HttpExchange): JsonNode? {
            if (ex.requestMethod != "POST") { json(ex, 405, mapOf("error" to "POST only")); return null }
            val bytes = readLimited(ex) ?: run { json(ex, 413, mapOf("ok" to false, "error" to "too large")); return null }
            val root = svc().mapper.readTree(bytes)
            require(root != null && root.isArray) { "Body must be a JSON array" }
            return root
        }

        s.createContext("$prefix/sync") { ex ->
            guard(ex) {
                if (ex.requestMethod != "POST") { json(ex, 405, mapOf("ok" to false, "error" to "POST only")); return@guard }
                val body = readLimited(ex) ?: run { json(ex, 413, mapOf("ok" to false, "error" to "too large")); return@guard }
                val text = String(body, Charsets.UTF_8)
                val snapshot = try { SnapshotJson.decode(text) } catch (e: Exception) {
                    json(ex, 400, mapOf("ok" to false, "error" to "bad snapshot", "detail" to (e.message ?: "")))
                    return@guard
                }
                val receipt = svc().snapshots.receive(snapshot, text)
                onChanged()
                rawReply(ex, 200, ReceiptJson.encode(receipt))
            }
        }
        s.createContext("$prefix/state") { ex ->
            guard(ex) {
                if (ex.requestMethod != "GET") json(ex, 405, mapOf("error" to "GET only")) else json(ex, 200, svc().book.readState())
            }
        }
        s.createContext("$prefix/app") { ex ->
            guard(ex) {
                val name = when (ex.requestURI.path) { "$prefix/app/version" -> "version.json"; "$prefix/app/apk" -> "app.apk"; else -> null }
                val file = name?.let { svc().updateDir.resolve(it) }
                if (ex.requestMethod != "GET") json(ex, 405, mapOf("error" to "GET only"))
                else if (file == null || !Files.isRegularFile(file)) json(ex, 404, mapOf("error" to "no update published"))
                else {
                    val type = if (name == "app.apk") "application/vnd.android.package-archive" else "application/json; charset=utf-8"
                    ex.responseHeaders.add("Content-Type", type)
                    ex.sendResponseHeaders(200, Files.size(file))
                    ex.responseBody.use { out -> Files.newInputStream(file).use { it.copyTo(out) } }
                }
            }
        }
        registerWrites(s, prefix, svc, guard, onChanged, ::json, ::array)
    }
}
