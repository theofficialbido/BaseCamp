package com.bido.tododesk

import com.bido.todo.sync.SyncJson
import com.bido.todo.sync.SyncSnapshot
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Receives snapshots from the phone over the local network.
 *
 * - Every request needs the pairing code as a bearer token.
 * - Only private/loopback addresses are served; the app is never meant to be reachable from the internet.
 * - Bodies are limited to 16 MB.
 */
class SyncServer(
    private val port: Int,
    private val token: () -> String,
    private val onSnapshot: (SyncSnapshot) -> Unit,
) {
    private var server: HttpServer? = null

    val boundPort: Int get() = server?.address?.port ?: port
    val running: Boolean get() = server != null

    fun start() {
        if (server != null) return
        val s = HttpServer.create(InetSocketAddress(port), 0)
        s.createContext("/api/ping") { ex -> handle(ex) { reply(ex, 200, """{"ok":true,"app":"ToDoDesk"}""") } }
        s.createContext("/api/sync") { ex ->
            handle(ex) {
                if (ex.requestMethod != "POST") {
                    reply(ex, 405, """{"ok":false,"error":"POST only"}""")
                    return@handle
                }
                val body = readBody(ex) ?: run {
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
                reply(ex, 200, """{"ok":true,"tasks":${snapshot.tasks.size}}""")
            }
        }
        s.executor = Executors.newFixedThreadPool(4) { r -> Thread(r, "sync-http").apply { isDaemon = true } }
        s.start()
        server = s
    }

    fun stop() {
        server?.stop(0)
        server = null
    }

    private fun handle(ex: HttpExchange, block: () -> Unit) {
        try {
            if (!isLocal(ex.remoteAddress.address)) {
                reply(ex, 403, """{"ok":false,"error":"local network only"}""")
                return
            }
            val sent = ex.requestHeaders.getFirst("Authorization").orEmpty().removePrefix("Bearer ").trim()
            if (!MessageDigest.isEqual(sent.toByteArray(), token().toByteArray())) {
                Thread.sleep(300) // slows down guessing
                reply(ex, 401, """{"ok":false,"error":"bad code"}""")
                return
            }
            block()
        } catch (e: Exception) {
            runCatching { reply(ex, 500, """{"ok":false,"error":"server error"}""") }
        } finally {
            ex.close()
        }
    }

    private fun readBody(ex: HttpExchange): ByteArray? {
        val limit = 16 * 1024 * 1024
        val declared = ex.requestHeaders.getFirst("Content-Length")?.toLongOrNull()
        if (declared != null && declared > limit) return null
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        ex.requestBody.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > limit) return null
            }
        }
        return out.toByteArray()
    }

    private fun reply(ex: HttpExchange, status: Int, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    companion object {
        fun isLocal(a: InetAddress): Boolean = a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress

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
