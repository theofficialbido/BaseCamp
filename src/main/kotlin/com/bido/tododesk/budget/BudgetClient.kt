package com.bido.tododesk.budget

import org.json.JSONObject
import java.io.File
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/** What one poll of the BudgetSync helper produced. */
sealed class BudgetFetch {
    data class Ok(val state: BudgetState) : BudgetFetch()
    /** Nothing is listening: the helper is not running. */
    /** No pairing token is known yet: the helper has never been started and none was typed in Settings. */
    object NotConfigured : BudgetFetch()
    object Offline : BudgetFetch()
    object BadToken : BudgetFetch()
    /** The workbook is open in Excel, so the helper refuses to read it right now. */
    object Busy : BudgetFetch()
    data class Error(val message: String) : BudgetFetch()
}

/** Where the helper keeps its pairing token and port (helper Config.kt): %LOCALAPPDATA%\BudgetSync\config.json. */
data class HelperConfig(val port: Int, val token: String) {
    companion object {
        const val DEFAULT_PORT = 8765

        fun configFile(): File {
            val base = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() } ?: System.getProperty("user.home")
            return File(File(base, "BudgetSync"), "config.json")
        }

        /** Reads the helper's config, or null if it has not been created yet. */
        fun detect(file: File = configFile()): HelperConfig? {
            val o = runCatching { JSONObject(file.readText().trimStart('﻿')) }.getOrNull() ?: return null
            val token = o.optString("token").ifBlank { return null }
            val port = o.optString("port").toIntOrNull() ?: DEFAULT_PORT
            return HelperConfig(port, token)
        }
    }
}

object BudgetClient {
    /** Token comparison in the helper ignores case and punctuation, so a typed code with dashes works too. */
    fun fetch(host: String, port: Int, token: String, timeoutMs: Int = 4000): BudgetFetch {
        return try {
            val c = URL("http://$host:$port/state").openConnection() as HttpURLConnection
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.setRequestProperty("X-Token", token)
            when (val code = c.responseCode) {
                200 -> BudgetFetch.Ok(BudgetState.parse(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }))
                401 -> BudgetFetch.BadToken
                503 -> BudgetFetch.Busy
                else -> BudgetFetch.Error("The helper answered HTTP $code")
            }
        } catch (e: ConnectException) {
            BudgetFetch.Offline
        } catch (e: SocketTimeoutException) {
            BudgetFetch.Offline
        } catch (e: Exception) {
            BudgetFetch.Error(e.message ?: e.javaClass.simpleName)
        }
    }
}
