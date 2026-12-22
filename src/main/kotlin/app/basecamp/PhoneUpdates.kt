package app.basecamp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sun.net.httpserver.HttpExchange
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors

/** The two phone apps this app can update. [key] names them in files and URLs. */
enum class PhoneApp(val label: String, val key: String, val folder: String) {
    TODO("ToDo", "todo", "ToDo"),
    BUDGET("Budget Tracker", "budget", "BudgetSync"),
}

/**
 * One build of a phone app. Both apps' gradle files set versionCode to the minutes since 2026-01-01 at build time, so
 * every build is newer than the last and the code also says when the build was made.
 */
data class AppBuild(val versionCode: Long, val versionName: String) {
    val builtAt: Long get() = BUILD_EPOCH + versionCode * 60_000L
    val label: String get() = versionName.ifBlank { "?" } + " (build " + versionCode + ")"

    companion object {
        const val BUILD_EPOCH = 1_767_225_600_000L

        /** Reads the version.json that each project's publishUpdate task writes next to app.apk. */
        fun read(file: File): AppBuild? = runCatching {
            val o = JSONObject(file.readText().trimStart('﻿'))
            AppBuild(o.getLong("versionCode"), o.optString("versionName", ""))
        }.getOrNull()
    }
}

/** What a phone last reported about itself. */
data class PhoneVersion(val build: AppBuild, val seenAt: Long)

enum class UpdateStatus { NEVER_REPORTED, UP_TO_DATE, OUT_OF_DATE, SENT }

/** Everything the Settings card shows for one app. */
data class PhoneAppInfo(
    val phone: PhoneVersion? = null,
    /** The build waiting in the publish folder. */
    val published: AppBuild? = null,
    /** The newest change to the app's sources, or null when the project folder is missing. */
    val sourceChangedAt: Long? = null,
    /** The version name in the project's source (app/build.gradle.kts), built or not. */
    val devVersion: String? = null,
    /** The versionCode offered to the phone after "Update phone", until the phone reports it has it. */
    val offered: Long? = null,
    /** What is happening right now ("Building the app"), or null when idle. */
    val working: String? = null,
    val log: List<String> = emptyList(),
    val message: String? = null,
    val failed: Boolean = false,
) {
    val status: UpdateStatus get() = UpdateRules.status(phone, published, sourceChangedAt, offered)
}

object UpdateRules {
    /** versionCode drops the seconds, so an edit in the same minute as the build is not "newer". */
    private const val SLACK_MS = 60_000L

    fun status(phone: PhoneVersion?, published: AppBuild?, sourceChangedAt: Long?, offered: Long?): UpdateStatus {
        val code = phone?.build?.versionCode ?: 0
        if (offered != null && offered > code) return UpdateStatus.SENT
        if (phone == null || code <= 0) return UpdateStatus.NEVER_REPORTED
        if (published != null && published.versionCode > code) return UpdateStatus.OUT_OF_DATE
        if (sourceChangedAt != null && sourceChangedAt > phone.build.builtAt + SLACK_MS) return UpdateStatus.OUT_OF_DATE
        return UpdateStatus.UP_TO_DATE
    }

    /** A new APK is needed when none is published, the sources changed since it was built, or the phone already has it. */
    fun needsBuild(info: PhoneAppInfo): Boolean {
        val pub = info.published ?: return true
        if (info.sourceChangedAt != null && info.sourceChangedAt > pub.builtAt + SLACK_MS) return true
        return pub.versionCode <= (info.phone?.build?.versionCode ?: 0)
    }

    private val VERSION_NAME = Regex("""(?m)^\s*val\s+appVersionName\s*=\s*"([^"]*)"""")
    private val PLAIN_VERSION_NAME = Regex("""(?m)^\s*versionName\s*=\s*"([^"]*)"""")

    /**
     * The version the project's source is at right now (appVersionName in [buildFile]), whether or not it has been built.
     * Null when the file is missing or names no version.
     */
    fun devVersion(buildFile: File): String? = runCatching {
        val text = buildFile.readText()
        (VERSION_NAME.find(text) ?: PLAIN_VERSION_NAME.find(text))?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** The newest change to anything that goes into the APK (tests excluded), or null when the folder has no app. */
    fun sourceChangedAt(project: File): Long? {
        val roots = listOf("app/src", "app/build.gradle.kts", "contract/src", "contract/build.gradle.kts", "gradle/libs.versions.toml")
            .map { File(project, it) }.filter { it.exists() }
        if (roots.none { it.path.replace('\\', '/').endsWith("app/src") }) return null
        return roots.maxOf { root ->
            root.walkTopDown()
                .onEnter { it.name != "test" && it.name != "androidTest" && it.name != "build" }
                .filter { it.isFile }
                .maxOfOrNull { it.lastModified() } ?: 0L
        }
    }
}

/** Builds a project's APK and publishes it. Returns the exit code; [onLine] gets the output as it comes. */
fun interface BuildRunner {
    fun run(project: File, onLine: (String) -> Unit): Int
}

/**
 * Runs a Gradle task with the project's own wrapper. For the phone apps that is `publishUpdate`, which builds the signed APK
 * and writes app.apk and version.json; for BaseCamp itself it is `createDistributable`.
 */
class GradleRunner(private val task: String = "publishUpdate") : BuildRunner {
    override fun run(project: File, onLine: (String) -> Unit): Int {
        val gradlew = File(project, "gradlew.bat")
        require(gradlew.isFile) { "No gradlew.bat in " + project.path + ". Choose the app's project folder." }
        // --no-daemon: a Gradle daemon left running by another program (for example one inside a sandboxed app, whose
        // %LOCALAPPDATA% is redirected) would do the build there, and the APK would land where this app cannot see it.
        val p = ProcessBuilder("cmd.exe", "/c", gradlew.path, task, "--console=plain", "--no-daemon")
            .directory(project).redirectErrorStream(true).start()
        p.outputStream.close()
        p.inputStream.bufferedReader().forEachLine(onLine)
        return p.waitFor()
    }
}

/**
 * Keeps the phone apps up to date. "Update phone" builds the APK if needed and offers it. ToDo learns about the offer in
 * the answer to its next sync; Budget Tracker finds the build when it checks for updates with BaseCamp as its source.
 * Either then downloads the APK from this app and installs it. The laptop can never call the phone, so this is the only way in.
 */
class PhoneUpdates(
    private val stateFile: File,
    private val publishDir: (PhoneApp) -> File,
    private val projectDir: (PhoneApp) -> File,
    private val runner: BuildRunner = GradleRunner(),
) {
    var info by mutableStateOf(PhoneApp.values().associateWith { PhoneAppInfo() })
        private set

    private val lock = Any()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "basecamp-update").apply { isDaemon = true } }

    init {
        load()
        PhoneApp.values().forEach { a -> edit(a) { it.copy(published = AppBuild.read(versionFile(a))) } }
    }

    fun versionFile(app: PhoneApp) = File(publishDir(app), "version.json")

    /** Re-reads the published builds and scans the sources. Walks a few hundred files, so call it off the UI thread. */
    fun refresh(app: PhoneApp) {
        val published = AppBuild.read(versionFile(app))
        val changed = runCatching { UpdateRules.sourceChangedAt(projectDir(app)) }.getOrNull()
        val dev = UpdateRules.devVersion(File(projectDir(app), "app/build.gradle.kts"))
        edit(app) { it.copy(published = published, sourceChangedAt = changed, devVersion = dev) }
    }

    fun refreshAll() = PhoneApp.values().forEach(::refresh)

    fun refreshAsync() = worker.execute { refreshAll() }

    /**
     * Called by the server on every sync from [app]. Records what the phone runs and returns the build to offer it, or
     * null. A phone that reports the offered build (or newer) has updated, and the offer ends.
     */
    fun onPhoneSync(app: PhoneApp, versionCode: Long, versionName: String): AppBuild? {
        var offered: Long? = null
        edit(app) { cur ->
            var i = cur
            if (versionCode > 0) i = i.copy(phone = PhoneVersion(AppBuild(versionCode, versionName), System.currentTimeMillis()))
            if (i.offered != null && versionCode >= i.offered!!) {
                i = i.copy(offered = null, message = "The phone is now on " + AppBuild(versionCode, versionName).label + ".", failed = false)
            }
            offered = i.offered
            i
        }
        save()
        val want = offered ?: return null
        return AppBuild.read(versionFile(app))?.takeIf { it.versionCode >= want && it.versionCode > versionCode }
    }

    /** The one button: build if the phone would otherwise get nothing new, then offer the build to the phone. */
    fun updatePhone(app: PhoneApp) {
        synchronized(lock) {
            if (info.getValue(app).working != null) return
            edit(app) { it.copy(working = "Checking for changes", log = emptyList(), message = null, failed = false) }
        }
        worker.execute {
            try {
                refresh(app)
                if (UpdateRules.needsBuild(info.getValue(app))) {
                    edit(app) { it.copy(working = "Building " + app.label + " (this takes a minute or two)") }
                    val code = runner.run(projectDir(app)) { line -> edit(app) { it.copy(log = (it.log + line).takeLast(LOG_LINES)) } }
                    refresh(app)
                    check(code == 0) { "The build failed (exit code " + code + "). See the log below." }
                }
                val i = info.getValue(app)
                val pub = i.published ?: error("The build did not publish an APK to " + publishDir(app).path + ".")
                check(pub.versionCode > (i.phone?.build?.versionCode ?: 0)) { "The phone already has " + pub.label + "." }
                edit(app) {
                    it.copy(
                        offered = pub.versionCode, working = null, failed = false,
                        // The Budget app does not look at sync answers; it asks for the build when it checks for updates.
                        message = if (app == PhoneApp.BUDGET) "Ready: " + pub.label + ". On the phone, open Settings, set Update source to BaseCamp and tap Check now."
                        else "Sent " + pub.label + ". The phone installs it on its next sync: open the app on the phone to sync now.",
                    )
                }
                save()
            } catch (e: Exception) {
                edit(app) { it.copy(working = null, failed = true, message = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    fun cancelOffer(app: PhoneApp) {
        edit(app) { it.copy(offered = null, message = "Update withdrawn.", failed = false) }
        save()
    }

    /** Waits until queued work has finished; for tests. */
    fun flush() {
        val latch = java.util.concurrent.CountDownLatch(1)
        worker.execute { latch.countDown() }
        latch.await(30, java.util.concurrent.TimeUnit.SECONDS)
    }

    private fun edit(app: PhoneApp, f: (PhoneAppInfo) -> PhoneAppInfo) = synchronized(lock) {
        info = info + (app to f(info.getValue(app)))
    }

    // ---- what is kept between runs: the phones' versions and open offers ------------------------------------

    private fun load() {
        val root = runCatching { JSONObject(stateFile.readText()) }.getOrNull() ?: return
        PhoneApp.values().forEach { a ->
            val o = root.optJSONObject(a.key) ?: return@forEach
            val code = o.optLong("phoneCode", 0)
            edit(a) {
                it.copy(
                    phone = if (code > 0) PhoneVersion(AppBuild(code, o.optString("phoneName", "")), o.optLong("seenAt", 0)) else null,
                    offered = o.optLong("offered", 0).takeIf { v -> v > 0 },
                )
            }
        }
    }

    private fun save() {
        val snapshot = synchronized(lock) { info }
        val root = JSONObject()
        snapshot.forEach { (a, i) ->
            val o = JSONObject()
            i.phone?.let { o.put("phoneCode", it.build.versionCode).put("phoneName", it.build.versionName).put("seenAt", it.seenAt) }
            i.offered?.let { o.put("offered", it) }
            root.put(a.key, o)
        }
        runCatching { writeAtomic(stateFile, root.toString(2)) }
    }

    private companion object {
        const val LOG_LINES = 300
    }
}

/** Serves `<prefix>/app/version` (version.json) and `<prefix>/app/apk` (app.apk) from a publish folder. */
internal fun serveUpdateFile(ex: HttpExchange, dir: Path?, prefix: String) {
    val name = when (ex.requestURI.path) { "$prefix/app/version" -> "version.json"; "$prefix/app/apk" -> "app.apk"; else -> null }
    val file = name?.let { dir?.resolve(it) }
    if (ex.requestMethod != "GET") rawReply(ex, 405, """{"error":"GET only"}""")
    else if (file == null || !Files.isRegularFile(file)) rawReply(ex, 404, """{"error":"no update published"}""")
    else {
        val type = if (name == "app.apk") "application/vnd.android.package-archive" else "application/json; charset=utf-8"
        ex.responseHeaders.add("Content-Type", type)
        ex.sendResponseHeaders(200, Files.size(file))
        ex.responseBody.use { out -> Files.newInputStream(file).use { it.copyTo(out) } }
    }
}
