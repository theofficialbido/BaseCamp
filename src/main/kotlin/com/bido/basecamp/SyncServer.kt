package com.bido.basecamp

import com.bido.budgetsync.helper.BusyException
import com.bido.budgetsync.helper.ConflictException
import com.bido.budgetsync.helper.FullException
import com.bido.todo.sync.SyncJson
import com.bido.todo.sync.SyncReply
import com.bido.todo.sync.SyncReplyJson
import com.bido.todo.sync.SyncSnapshot
import com.bido.todo.sync.UpdateOffer
import com.fasterxml.jackson.core.JsonProcessingException
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.json.JSONException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.nio.file.Path
import java.security.MessageDigest
import java.time.format.DateTimeParseException
import java.util.concurrent.Executors

/**
 * The single helper both phone apps talk to, on one port with one pairing code.
 *
 * - POST /api/todo/sync: the ToDo app's snapshot. The answer carries an update offer after "Update phone".
 * - GET /api/todo/app/version, /api/todo/app/apk: the ToDo app's published build.
 * - /api/budget/...: everything the Budget app uses (snapshot sync, state, entries, plans, updates).
 * - Every request needs the code as `Authorization: Bearer <code>` or `X-Token: <code>`.
 * - Only private, loopback, link-local and Tailscale addresses are served; bodies are limited to 16 MB.
 */
class SyncServer(
    private val port: Int,
    private val token: () -> String,
    private val budget: (() -> BudgetService)? = null,
    private val onBudgetChanged: () -> Unit = {},
    /** Records the version a phone app reported and returns the build to offer it, if "Update phone" was pressed. */
    private val phoneSync: (PhoneApp, Long, String) -> AppBuild? = { _, _, _ -> null },
    /** Where the ToDo app's published APK lives (served at /api/todo/app/...). */
    private val todoUpdateDir: Path? = null,
    private val onSnapshot: (SyncSnapshot) -> Unit,
) {
    private var server: HttpServer? = null
    private var pool: java.util.concurrent.ExecutorService? = null

    val boundPort: Int get() = server?.address?.port ?: port
    val running: Boolean get() = server != null

    fun start() {
        if (server != null) return
        val s = HttpServer.create(InetSocketAddress(port), 0)
        s.createContext("/api/ping") { ex -> handle(ex) { reply(ex, 200, """{"ok":true,"app":"BaseCamp"}""") } }
        s.createContext("/api/todo/sync") { ex ->
            handle(ex) {
                if (ex.requestMethod != "POST") {
                    reply(ex, 405, """{"ok":false,"error":"POST only"}""")
                    return@handle
                }
                val body = readLimited(ex) ?: run {
                    reply(ex, 413, """{"ok":false,"error":"too large"}""")
                    return@handle
                }
                val snapshot = try {
                    SyncJson.decode(String(body, Charsets.UTF_8))
                } catch (e: Exception) {
                    reply(ex, 400, """{"ok":false,"error":"bad snapshot"}""")
                    return@handle
                }
                onSnapshot(snapshot)
                val offer = phoneSync(PhoneApp.TODO, snapshot.appVersionCode, snapshot.appVersionName)
                reply(ex, 200, SyncReplyJson.encode(SyncReply(snapshot.tasks.size, offer?.let { UpdateOffer(it.versionCode, it.versionName) })))
            }
        }
        s.createContext("/api/todo/app") { ex -> handle(ex) { serveUpdateFile(ex, todoUpdateDir, "/api/todo") } }
        budget?.let { svc -> BudgetRoutes.register(s, "/api/budget", svc, ::handle, onBudgetChanged) { code, name -> phoneSync(PhoneApp.BUDGET, code, name) } }
        val p = Executors.newFixedThreadPool(4) { r -> Thread(r, "sync-http").apply { isDaemon = true } }
        pool = p
        s.executor = p
        s.start()
        server = s
    }

    fun stop() {
        server?.stop(0)
        server = null
        pool?.shutdownNow()
        pool = null
    }

    private fun handle(ex: HttpExchange, block: () -> Unit) {
        try {
            if (!isLocal(ex.remoteAddress.address)) {
                reply(ex, 403, """{"ok":false,"error":"local network only"}""")
                return
            }
            val sent = ex.requestHeaders.getFirst("Authorization").orEmpty().removePrefix("Bearer ").trim()
                .ifBlank { ex.requestHeaders.getFirst("X-Token").orEmpty() }
            if (!MessageDigest.isEqual(normalize(sent).toByteArray(), normalize(token()).toByteArray())) {
                Thread.sleep(300) // slows down guessing
                reply(ex, 401, """{"ok":false,"error":"bad code"}""")
                return
            }
            block()
        } catch (e: BusyException) {
            err(ex, 503, "busy", e.message)
        } catch (e: ConflictException) {
            err(ex, 409, "conflict", e.message)
        } catch (e: FullException) {
            err(ex, 507, "full", e.message)
        } catch (e: IllegalArgumentException) {
            err(ex, 400, "bad request", e.message)
        } catch (e: DateTimeParseException) {
            err(ex, 400, "bad request", "date must be yyyy-MM-dd")
        } catch (e: JsonProcessingException) {
            err(ex, 400, "bad request", "invalid JSON")
        } catch (e: JSONException) {
            err(ex, 400, "bad request", "invalid JSON")
        } catch (e: Exception) {
            System.err.println("Unexpected error: $e")
            err(ex, 500, "server error", e.message)
        } finally {
            ex.close()
        }
    }

    private fun err(ex: HttpExchange, code: Int, error: String, detail: String?) {
        val body = org.json.JSONObject().put("ok", false).put("error", error).put("detail", detail ?: "")
        runCatching { reply(ex, code, body.toString()) }
    }

    private fun reply(ex: HttpExchange, status: Int, json: String) = rawReply(ex, status, json)

    companion object {
        fun normalize(code: String) = code.uppercase().filter { it.isLetterOrDigit() }

        /** Loopback, private, link-local, IPv6 unique-local, and 100.64/10 (Tailscale). */
        fun isLocal(a: InetAddress): Boolean {
            if (a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress) return true
            if (a is Inet4Address) {
                val b = a.address
                return (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 64
            }
            if (a is Inet6Address) return (a.address[0].toInt() and 0xFE) == 0xFC
            return false
        }

        /** Private IPv4 addresses of this PC, the ones the phone can type in. */
        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .map { it.hostAddress }
                .distinct()
        }.getOrDefault(emptyList())
    }
}
