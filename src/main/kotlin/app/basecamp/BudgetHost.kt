package app.basecamp

import app.budgetsync.helper.BackupManager
import app.budgetsync.helper.BudgetWorkbook
import app.budgetsync.helper.SnapshotService
import app.budgetsync.helper.SyncLedger
import app.budgetsync.sync.ReceiptJson
import app.budgetsync.sync.SnapshotJson
import app.budgetsync.sync.UpdateOffer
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

    fun stopBackups() {
        backups?.stop()
        backups = null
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
        /** Gets the phone's versionCode and versionName on each sync; returns the build to offer it, if any. */
        phoneSync: (Long, String) -> AppBuild? = { _, _ -> null },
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
                // The version decides the path: 2 is stored for Claude and never touches the workbook; 1 (or none) is the old way.
                val root = try { svc().mapper.readTree(text) } catch (e: Exception) { null }
                val version = root?.takeIf { it.isObject }?.path("version")?.asInt(1) ?: 1
                if (version > 1) {
                    if (version > 2) { json(ex, 400, mapOf("ok" to false, "error" to "Unsupported sync version")); return@guard }
                    val receivedAt = app.budgetsync.helper.SnapshotStoreV2.receive(svc().dataDir, text, root!!)
                    phoneSync(root.path("appVersionCode").asLong(0), root.path("appVersion").asText(""))
                    onChanged()
                    json(ex, 200, linkedMapOf("ok" to true, "version" to 2, "receivedAt" to receivedAt))
                    return@guard
                }
                if (root == null || !root.isObject) {
                    json(ex, 400, mapOf("ok" to false, "error" to "Malformed JSON: body must be a JSON object"))
                    return@guard
                }
                val snapshot = try { SnapshotJson.decode(text) } catch (e: Exception) {
                    json(ex, 400, mapOf("ok" to false, "error" to "bad snapshot", "detail" to (e.message ?: "")))
                    return@guard
                }
                val receipt = svc().snapshots.receive(snapshot, text)
                onChanged()
                val offer = phoneSync(snapshot.appVersionCode, snapshot.appVersion)?.let { UpdateOffer(it.versionCode, it.versionName) }
                rawReply(ex, 200, ReceiptJson.encode(receipt.copy(update = offer)))
            }
        }
        s.createContext("$prefix/state") { ex ->
            guard(ex) {
                if (ex.requestMethod != "GET") { json(ex, 405, mapOf("error" to "GET only")); return@guard }
                // The phone asks this before every sync to find BaseCamp, so it must answer without a usable workbook too.
                // None of the state's fields are sent then: an old phone would read an empty log as "everything was deleted".
                val state = try { svc().book.readState() } catch (e: Exception) { null }
                json(ex, 200, state ?: linkedMapOf("ok" to true, "app" to "BaseCamp", "workbook" to false))
            }
        }
        s.createContext("$prefix/app") { ex -> guard(ex) { serveUpdateFile(ex, svc().updateDir, prefix) } }
        registerWrites(s, prefix, svc, guard, onChanged, ::json, ::array)
    }
}
